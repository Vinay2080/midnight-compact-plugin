package dev.verloren.midnight.parser;

import com.intellij.lang.PsiBuilder;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static dev.verloren.midnight.parser.CompactParserUtil.at;
import static dev.verloren.midnight.parser.CompactParserUtil.expect;

/**
 * Parser delegate responsible for Compact expressions, operator precedence, postfix chaining,
 * and call/struct argument lists.
 *
 * <p><b>Subsystem Role &amp; Calling Pipeline:</b><br>
 * Package-private delegate wired inside {@link CompactParserContext#expression} and invoked by
 * {@link CompactStatementParser} (for {@code if}/{@code for} headers, {@code const} initializers,
 * {@code return} values, and expression statements). Root parsing is initiated by IntelliJ's
 * {@link com.intellij.lang.PsiParser} entry point ({@link CompactParser#parse}) registered in
 * {@link CompactParserDefinition}.</p>
 *
 * <p><b>Threading, Cancellation &amp; Lifecycle Contract:</b><br>
 * Runs during IntelliJ PSI tree construction (daemon syntax analysis, indexing, completion, or
 * test parsing) on a background thread or under a {@code ReadAction}. {@link PsiBuilder} is
 * strictly single-threaded per parse pass; no PSI objects are retained after {@code parse()} returns.
 * Platform cancellation ({@code ProgressManager.checkCanceled()}) is handled internally by
 * {@link PsiBuilder#advanceLexer()} and {@link PsiBuilder#eof()}.</p>
 *
 * <p><b>Grammar Precedence Hierarchy (Lowest to Highest):</b></p>
 * <pre>{@code
 *   parseExpressionSequenceUntil  ──► e1, e2, ...              (EXPRESSION_SEQUENCE)
 *   parseAssignmentExpression     ──► lhs (= | += | -=) rhs  (ASSIGN_EXPR, right-assoc)
 *   parseTernaryExpression        ──► cond ? thenSeq : else  (TERNARY_EXPR)
 *   parseBinaryExpression         ──► Pratt climbing [0..6]  (BINARY_EXPR / CAST_EXPR)
 *   parseUnaryExpression          ──► (! | -) operand        (UNARY_EXPR, right-assoc)
 *   parsePostfixExpression        ──► [i] | .m | (args)      (INDEX / MEMBER / CALL_EXPR)
 *   CompactPrimaryExpressionParser──► id | lit | (...) | []  (atoms, lambdas, keywords)
 * }</pre>
 *
 * <p><b>IntelliJ SDK {@link PsiBuilder} &amp; {@link PsiBuilder.Marker} Primer:</b>
 * <ul>
 *   <li><b>Trivia Skipping:</b> {@code builder.getTokenType()} and {@code advanceLexer()} skip
 *       whitespace and comments declared in {@link CompactParserDefinition#getCommentTokens()},
 *       attaching them automatically to neighboring AST nodes.</li>
 *   <li><b>Retroactive Wrapping with {@code marker.precede()}:</b> To parse left-associative chains
 *       like {@code a + b + c} or {@code obj.m(x)[0]} without left-recursion stack overflow, we first
 *       parse the left child to completion ({@code left.done(...)}), then call {@code left.precede()}
 *       to insert a new parent marker <em>before</em> {@code left}'s start offset.</li>
 *   <li><b>{@link TokenSet} &amp; {@link IElementType}:</b> {@code TokenSet} is an immutable bitset
 *       of flyweight {@code IElementType} tokens enabling zero-allocation O(1) terminator checks.</li>
 * </ul></p>
 *
 * @see CompactPrimaryExpressionParser
 * @see CompactParserUtil
 * @see CompactStatementParser
 * @see CompactElementTypes
 */
final class CompactExpressionParser {
  /** Stops comma-separated sequences before a closing {@code ')'} (calls, {@code if}/{@code for}, parens). */
  static final TokenSet RPAREN_TERMINATOR = TokenSet.create(CompactTokenTypes.RPAREN);

  /** Stops comma-separated sequences before {@code ':'} in ternary true-branches ({@code cond ? a : b}). */
  static final TokenSet COLON_TERMINATOR = TokenSet.create(CompactTokenTypes.COLON);

  /** Stops comma-separated sequences before {@code ']'} in index ({@code arr[i]}) and {@code Bytes[...]} forms. */
  static final TokenSet RBRACKET_TERMINATOR = TokenSet.create(CompactTokenTypes.RBRACKET);

  /** Shared delegate registry used by {@link #parseBinaryExpression} for {@code as Type} casts and passed to {@link CompactPrimaryExpressionParser}. */
  private final CompactParserContext context;

  /** Leaf delegate handling primary atoms, speculative lambdas, generics, tuples, and keyword calls. */
  private final CompactPrimaryExpressionParser primary;

  /**
   * Constructs the expression parser coordinator and wires its {@link CompactPrimaryExpressionParser} delegate.
   *
   * @param context shared parser context providing type/pattern and statement delegates.
   */
  CompactExpressionParser(@NotNull CompactParserContext context) {
    this.context = context;
    this.primary = new CompactPrimaryExpressionParser(context, this);
  }

  /**
   * Parses zero or more comma-separated expressions until EOF or a token in {@code terminators}.
   *
   * <p><b>Why this exists:</b> Compact reuses comma-separated sequences across argument lists,
   * parenthesized expressions, index subscripts, ternary true-branches, and statement bodies.
   * Passing a caller-specific {@link TokenSet} lets each context stop cleanly before its own
   * closing delimiter without consuming that delimiter. Trailing commas before a terminator
   * (e.g. {@code foo(a, )}) are tolerated without emitting an error.</p>
   *
   * <p><b>SDK Note:</b> Always creates an {@link CompactElementTypes#EXPRESSION_SEQUENCE} node
   * (even when empty, e.g. {@code foo()}) so downstream PSI wrappers have a uniform container.</p>
   *
   * @param terminators token types that end the sequence (not consumed by this method).
   * @param builder     IntelliJ token stream and AST builder.
   */
  void parseExpressionSequenceUntil(@NotNull TokenSet terminators, @NotNull PsiBuilder builder) {
    PsiBuilder.Marker sequence = builder.mark();
    if (!builder.eof() && !terminators.contains(builder.getTokenType())) {
      parseExpression(builder);
      // Only consume ',' if it is not itself acting as a caller terminator (e.g. const bindings).
      while (at(builder, CompactTokenTypes.COMMA) && !terminators.contains(CompactTokenTypes.COMMA)) {
        builder.advanceLexer();
        if (builder.eof() || terminators.contains(builder.getTokenType())) {
          break; // Allow trailing comma right before terminator or EOF.
        }
        parseExpression(builder);
      }
    }
    sequence.done(CompactElementTypes.EXPRESSION_SEQUENCE);
  }

  /**
   * Entry point for parsing a single expression starting at the lowest precedence level (assignment).
   *
   * @param builder IntelliJ token stream and AST builder.
   */
  void parseExpression(@NotNull PsiBuilder builder) {
    parseAssignmentExpression(builder);
  }

  /**
   * Parses right-associative assignment expressions: {@code lhs = rhs}, {@code lhs += rhs}, {@code lhs -= rhs}.
   *
   * <p>Parses {@code left} at the next higher precedence ({@link #parseTernaryExpression}), then if an
   * assignment operator follows, uses {@code left.precede()} to wrap {@code left}, the operator, and a
   * recursive {@code parseAssignmentExpression(builder)} RHS into {@link CompactElementTypes#ASSIGN_EXPR}.
   * Recursing into itself makes chained assignments right-associative ({@code a = b = c} -> {@code a = (b = c)}).</p>
   *
   * @param builder IntelliJ token stream and AST builder.
   */
  private void parseAssignmentExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker left = parseTernaryExpression(builder);
    if (at(builder, CompactTokenTypes.ASSIGN)
            || at(builder, CompactTokenTypes.PLUS_ASSIGN)
            || at(builder, CompactTokenTypes.MINUS_ASSIGN)) {
      PsiBuilder.Marker assignment = left.precede();
      builder.advanceLexer();
      parseAssignmentExpression(builder);
      assignment.done(CompactElementTypes.ASSIGN_EXPR);
    }
  }

  /**
   * Parses conditional ternary expressions {@code condition ? thenSequence : elseExpression}.
   *
   * <p>The {@code then} branch is parsed via {@link #parseExpressionSequenceUntil} stopped at
   * {@link #COLON_TERMINATOR} so any expression sequence between {@code ?} and {@code :} is captured,
   * while {@link CompactParserUtil#expect} attaches a {@code PsiErrorElement} if {@code ':'} is missing.</p>
   *
   * @param builder IntelliJ token stream and AST builder.
   * @return closed marker for either {@link CompactElementTypes#TERNARY_EXPR} or the inner condition node.
   */
  private @NotNull PsiBuilder.Marker parseTernaryExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker condition = parseBinaryExpression(builder, 0);
    if (at(builder, CompactTokenTypes.QUESTION)) {
      PsiBuilder.Marker ternary = condition.precede();
      builder.advanceLexer(); // Consume '?'.
      parseExpressionSequenceUntil(COLON_TERMINATOR, builder);
      expect(builder, CompactTokenTypes.COLON, "Expected ':'");
      parseExpression(builder);
      ternary.done(CompactElementTypes.TERNARY_EXPR);
      return ternary;
    }
    return condition;
  }

  /**
   * Parses binary operator expressions and {@code as} type casts using Pratt precedence climbing.
   *
   * <p><b>Algorithm Walkthrough (Why {@code precedence + 1} and {@code left.precede()}):</b>
   * <ol>
   *   <li>Parse the initial left operand via {@link #parseUnaryExpression(PsiBuilder)}.</li>
   *   <li>Inspect the next token's precedence via {@link CompactParserUtil#binaryPrecedence(IElementType)}
   *       (returns {@code -1} for non-operators, {@code 0..6} from {@code ||} up to {@code * / %}).</li>
   *   <li>Stop if {@code precedence < minPrecedence}; tighter operators stay inside recursive calls while
   *       equal-or-looser operators unwind back to outer loops.</li>
   *   <li>Wrap {@code left} retroactively with {@code left.precede()}, advance past the operator:
   *       <ul>
   *         <li>For {@code as} ({@link CompactTokenTypes#AS}), parse a type via
   *             {@code context.typePattern.parseType(builder)} and emit {@link CompactElementTypes#CAST_EXPR}.</li>
   *         <li>Otherwise recurse with {@code precedence + 1} (the {@code + 1} enforces <b>left-associativity</b>,
   *             so {@code a - b - c} groups as {@code (a - b) - c}) and emit {@link CompactElementTypes#BINARY_EXPR}.</li>
   *       </ul>
   *   </li>
   *   <li>Reassign {@code left = expression} so the newly closed node becomes the left child for the next
   *       operator in the chain.</li>
   * </ol></p>
   *
   * @param builder       IntelliJ token stream and AST builder.
   * @param minPrecedence minimum operator precedence this call is allowed to consume (0 at top level).
   * @return closed marker representing the root of the parsed binary/cast subtree.
   */
  private @NotNull PsiBuilder.Marker parseBinaryExpression(@NotNull PsiBuilder builder, int minPrecedence) {
    PsiBuilder.Marker left = parseUnaryExpression(builder);
    while (!builder.eof()) {
      IElementType operator = builder.getTokenType();
      int precedence = CompactParserUtil.binaryPrecedence(operator);
      if (precedence < minPrecedence) {
        break;
      }

      PsiBuilder.Marker expression = left.precede();
      builder.advanceLexer();
      if (operator == CompactTokenTypes.AS) {
        context.typePattern.parseType(builder);
        expression.done(CompactElementTypes.CAST_EXPR);
      } else {
        parseBinaryExpression(builder, precedence + 1); // +1 enforces left-associativity.
        expression.done(CompactElementTypes.BINARY_EXPR);
      }
      left = expression;
    }
    return left;
  }

  /**
   * Parses right-associative prefix unary expressions ({@code !expr}, {@code -expr}).
   *
   * <p>Recurses into itself rather than {@link #parsePostfixExpression} so stacked prefixes like
   * {@code !!flag} or {@code - -x} parse cleanly right-to-left.</p>
   *
   * @param builder IntelliJ token stream and AST builder.
   * @return closed marker for {@link CompactElementTypes#UNARY_EXPR} or the underlying postfix node.
   */
  private @NotNull PsiBuilder.Marker parseUnaryExpression(@NotNull PsiBuilder builder) {
    if (at(builder, CompactTokenTypes.NOT) || at(builder, CompactTokenTypes.MINUS)) {
      PsiBuilder.Marker unary = builder.mark();
      builder.advanceLexer(); // Consume '!' or '-'.
      parseUnaryExpression(builder);
      unary.done(CompactElementTypes.UNARY_EXPR);
      return unary;
    }
    return parsePostfixExpression(builder);
  }

  /**
   * Parses left-associative postfix chains ({@code expr[i]}, {@code expr.member}, {@code expr.m(args)},
   * {@code expr(args)}) wrapping the primary base operand via {@code marker.precede()}.
   *
   * <p>Every iteration consumes at least one token ({@code [}, {@code .}, or {@code (}) and updates
   * {@code expression} to the new outer marker, building left-nested AST nodes for chains like
   * {@code f(a).field[0](b)}.</p>
   *
   * @param builder IntelliJ token stream and AST builder.
   * @return closed marker for the outermost postfix expression (or the primary expression if no postfix follows).
   */
  private @NotNull PsiBuilder.Marker parsePostfixExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker expression = primary.parsePrimaryExpression(builder);
    while (!builder.eof()) {
      if (at(builder, CompactTokenTypes.LBRACKET)) {
        expression = parseIndexExpression(expression, builder);
      } else if (at(builder, CompactTokenTypes.DOT)) {
        expression = parseDotExpression(expression, builder);
      } else if (at(builder, CompactTokenTypes.LPAREN)) {
        PsiBuilder.Marker call = expression.precede();
        parseArgumentList(builder);
        call.done(CompactElementTypes.CALL_EXPR);
        expression = call;
      } else {
        break;
      }
    }
    return expression;
  }

  /**
   * Wraps an already-parsed receiver expression and {@code [indexExpr]} into {@link CompactElementTypes#INDEX_EXPR}.
   *
   * @param expression closed marker of the target expression being indexed.
   * @param builder    token stream positioned on {@link CompactTokenTypes#LBRACKET}.
   * @return closed {@link CompactElementTypes#INDEX_EXPR} marker.
   */
  private @NotNull PsiBuilder.Marker parseIndexExpression(
          @NotNull PsiBuilder.Marker expression,
          @NotNull PsiBuilder builder) {
    PsiBuilder.Marker index = expression.precede();
    builder.advanceLexer(); // Consume '['.
    parseExpressionSequenceUntil(RBRACKET_TERMINATOR, builder);
    expect(builder, CompactTokenTypes.RBRACKET, "Expected ']'");
    index.done(CompactElementTypes.INDEX_EXPR);
    return index;
  }

  /**
   * Parses member access ({@code receiver.field}) or method invocation ({@code receiver.method(args)}).
   *
   * <p>Uses {@code expression.precede()} to wrap the receiver and checks for {@code '('} immediately after
   * the member identifier: if present, parses an argument list and emits {@link CompactElementTypes#CALL_EXPR};
   * otherwise emits {@link CompactElementTypes#MEMBER_EXPR}.</p>
   *
   * @param expression closed marker of the receiver expression before {@code '.'}.
   * @param builder    token stream positioned on {@link CompactTokenTypes#DOT}.
   * @return closed {@link CompactElementTypes#CALL_EXPR} or {@link CompactElementTypes#MEMBER_EXPR} marker.
   */
  private @NotNull PsiBuilder.Marker parseDotExpression(
          @NotNull PsiBuilder.Marker expression,
          @NotNull PsiBuilder builder) {
    PsiBuilder.Marker member = expression.precede();
    builder.advanceLexer(); // Consume '.'.
    expect(builder, CompactTokenTypes.IDENTIFIER, "Expected member name");
    if (at(builder, CompactTokenTypes.LPAREN)) {
      parseArgumentList(builder);
      member.done(CompactElementTypes.CALL_EXPR);
    } else {
      member.done(CompactElementTypes.MEMBER_EXPR);
    }
    return member;
  }

  /**
   * Parses a parenthesized call argument list {@code (arg1, arg2, ...)}.
   *
   * <p><b>SDK Note:</b> {@link CompactParserUtil#expect} advances only when {@code '('} or {@code ')'}
   * matches; on mismatch it calls {@code builder.error(...)} without advancing so callers keep control.</p>
   *
   * @param builder token stream positioned at {@link CompactTokenTypes#LPAREN}.
   */
  void parseArgumentList(@NotNull PsiBuilder builder) {
    expect(builder, CompactTokenTypes.LPAREN, "Expected '('");
    parseExpressionSequenceUntil(RPAREN_TERMINATOR, builder);
    expect(builder, CompactTokenTypes.RPAREN, "Expected ')'");
  }

  /**
   * Parses a braced struct literal body {@code { field: expr, ...spread, shorthand }} with error recovery.
   *
   * <p><b>Anti-Freeze Guard:</b> Any unexpected token inside braces that is neither {@code ','} nor
   * {@code '}'} triggers {@code builder.error(...)} followed by {@code builder.advanceLexer()} so the
   * loop is guaranteed to terminate even on severely malformed struct literals.</p>
   *
   * @param builder token stream positioned at {@link CompactTokenTypes#LBRACE}.
   */
  void parseStructArgumentList(@NotNull PsiBuilder builder) {
    expect(builder, CompactTokenTypes.LBRACE, "Expected '{'");
    while (!builder.eof() && !at(builder, CompactTokenTypes.RBRACE)) {
      parseStructArgument(builder);
      if (at(builder, CompactTokenTypes.COMMA)) {
        builder.advanceLexer();
      } else if (!at(builder, CompactTokenTypes.RBRACE)) {
        builder.error("Expected ',' or '}'");
        builder.advanceLexer(); // Guarantee forward progress on unexpected tokens.
      }
    }
    expect(builder, CompactTokenTypes.RBRACE, "Expected '}'");
  }

  /**
   * Parses a single entry inside a struct literal ({@link CompactElementTypes#STRUCT_ARG}):
   * either a spread ({@code ...baseStruct}), a keyed field ({@code name: expr}), or shorthand ({@code name}).
   *
   * @param builder token stream positioned at {@code ...} or field {@link CompactTokenTypes#IDENTIFIER}.
   */
  private void parseStructArgument(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker argument = builder.mark();
    if (at(builder, CompactTokenTypes.SPREAD)) {
      builder.advanceLexer(); // Consume '...'.
      parseExpression(builder);
    } else {
      expect(builder, CompactTokenTypes.IDENTIFIER, "Expected field name");
      if (at(builder, CompactTokenTypes.COLON)) {
        builder.advanceLexer(); // Consume ':'; shorthand fields omit ': expr'.
        parseExpression(builder);
      }
    }
    argument.done(CompactElementTypes.STRUCT_ARG);
  }

  /**
   * Checks whether {@code token} is an expression literal ({@code true}, {@code false}, string, or nat literal).
   *
   * @param token current token type (may be {@code null} at EOF).
   * @return {@code true} if {@code token} represents a literal value.
   */
  static boolean isLiteral(@Nullable IElementType token) {
    return CompactPrimaryExpressionParser.isLiteral(token);
  }
}
