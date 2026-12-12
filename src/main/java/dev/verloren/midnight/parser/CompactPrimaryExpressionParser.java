package dev.verloren.midnight.parser;

import com.intellij.lang.PsiBuilder;
import com.intellij.psi.tree.IElementType;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static dev.verloren.midnight.parser.CompactParserUtil.at;
import static dev.verloren.midnight.parser.CompactParserUtil.expect;

/**
 * Parser delegate for primary (atomic) Compact expressions, keyword-led built-in forms,
 * and ambiguous prefix constructs requiring speculative lookahead or backtracking.
 *
 * <p><b>Subsystem &amp; Pipeline:</b> Package-private leaf delegate owned by
 * {@link CompactExpressionParser} inside
 * {@code CompactParserDefinition -> CompactParser -> CompactStatementParser -> CompactExpressionParser -> CompactPrimaryExpressionParser}.
 * While {@link CompactExpressionParser} climbs operator precedence and postfix chains, this class
 * parses the base operands ("atoms").</p>
 *
 * <p><b>Threading &amp; Progress:</b> {@link PsiBuilder} is single-threaded per parse pass (invoked
 * on background daemon/indexing/completion threads or under {@code ReadAction}). Token advances and
 * {@code lookAhead} respect platform cancellation; {@link #looksLikeLambdaExpression} caps scans at
 * {@value #MAX_LAMBDA_LOOKAHEAD_TOKENS} tokens to avoid quadratic scans on unclosed parens.</p>
 *
 * <pre>{@code
 *   '('   ──► looksLikeLambdaExpression? ──(yes)──► tryParseLambdaExpression()
 *                                                      ├─ '=>' found ──► LAMBDA_EXPR
 *                                                      └─ missing    ──► rollbackTo() ──► PAREN_EXPR
 *   IDENT ──► '<' follows?               ──(yes)──► parseGenericArgumentList()
 *                                                      ├─ '(' or '{' ──► keep generics
 *                                                      └─ otherwise  ──► rollbackTo() (relational '<')
 * }</pre>
 *
 * <p><b>IntelliJ SDK {@link PsiBuilder.Marker} Rules:</b> Every {@code builder.mark()} must end with
 * exactly one of {@code done(type)}, {@code drop()}, or {@code rollbackTo()}. {@code rollbackTo()}
 * rewinds both the lexer cursor and any errors/nested markers created after the mark; {@code drop()}
 * discards the bookmark without rewinding, committing already-consumed tokens.</p>
 *
 * @see CompactExpressionParser
 * @see CompactTypePatternParser
 * @see CompactElementTypes
 */
final class CompactPrimaryExpressionParser {
  /** Caps lookahead when guessing if {@code (...)} is a lambda so malformed input stays O(1). */
  private static final int MAX_LAMBDA_LOOKAHEAD_TOKENS = 200;

  /** Shared delegate registry used to reach {@link CompactTypePatternParser} and {@link CompactStatementParser}. */
  private final CompactParserContext context;

  /** Owning expression coordinator used for nested expressions, argument lists, and struct fields. */
  private final CompactExpressionParser expressionParser;

  /**
   * @param context          shared delegate registry for types, patterns, and blocks.
   * @param expressionParser parent expression parser for recursive sub-expressions and arg lists.
   */
  CompactPrimaryExpressionParser(
          @NotNull CompactParserContext context,
          @NotNull CompactExpressionParser expressionParser) {
    this.context = context;
    this.expressionParser = expressionParser;
  }

  /**
   * Parses a single primary operand and returns its closed {@link PsiBuilder.Marker}.
   *
   * <p><b>Why return the {@code Marker}?</b> {@link CompactExpressionParser}'s postfix parser
   * ({@code parsePostfixExpression}) calls {@code marker.precede()} to retroactively wrap this atom
   * as the left child of trailing {@code [index]}, {@code .member}, or {@code (args)} nodes.
   * <b>SDK {@code lookAhead(1)}:</b> peeks one non-whitespace/non-comment token ahead without moving
   * the cursor ({@code lookAhead(0)} equals {@code builder.getTokenType()}).</p>
   *
   * @param builder IntelliJ token stream and AST builder positioned at an operand start.
   * @return closed {@link PsiBuilder.Marker} for the parsed primary AST node.
   */
  @NotNull PsiBuilder.Marker parsePrimaryExpression(@NotNull PsiBuilder builder) {
    if (at(builder, CompactTokenTypes.IDENTIFIER)) {
      return parseReferenceLikeExpression(builder);
    }
    if (isLiteral(builder.getTokenType())) {
      PsiBuilder.Marker literal = builder.mark();
      builder.advanceLexer(); // Consume single literal token (bool, string, or nat).
      literal.done(CompactElementTypes.LITERAL_EXPR);
      return literal;
    }
    if (at(builder, CompactTokenTypes.LPAREN)) {
      return parseParenOrLambda(builder);
    }
    if (at(builder, CompactTokenTypes.LBRACKET)) {
      return parseTupleExpression(builder);
    }
    // Disambiguate `Bytes[1, 2]` value literals from `Bytes<N>` types via 1-token lookahead.
    if (at(builder, CompactTokenTypes.BYTES_TYPE) && builder.lookAhead(1) == CompactTokenTypes.LBRACKET) {
      return parseBytesExpression(builder);
    }
    return parseKeywordOrError(builder);
  }

  /**
   * Disambiguates parenthesized sequences {@code (a + b)} from arrow lambdas {@code (x: Field) => ...}.
   * Uses {@link #looksLikeLambdaExpression} to skip speculative markers on ordinary parens; if the
   * heuristic matches but {@code =>} is missing, {@link #tryParseLambdaExpression} rolls back cleanly.
   *
   * @param builder token stream positioned on {@link CompactTokenTypes#LPAREN}.
   * @return closed {@link CompactElementTypes#LAMBDA_EXPR} or {@link CompactElementTypes#PAREN_EXPR}.
   */
  private @NotNull PsiBuilder.Marker parseParenOrLambda(@NotNull PsiBuilder builder) {
    if (looksLikeLambdaExpression(builder)) {
      PsiBuilder.Marker lambda = tryParseLambdaExpression(builder);
      if (lambda != null) {
        return lambda;
      }
    }
    PsiBuilder.Marker paren = builder.mark();
    builder.advanceLexer(); // Consume opening '('.
    expressionParser.parseExpressionSequenceUntil(CompactExpressionParser.RPAREN_TERMINATOR, builder);
    expect(builder, CompactTokenTypes.RPAREN, "Expected ')'");
    paren.done(CompactElementTypes.PAREN_EXPR);
    return paren;
  }

  /**
   * Parses Compact built-in keyword expressions or emits an error and advances to prevent hangs.
   *
   * <p><b>Error Recovery Invariant:</b> On unexpected tokens, {@link CompactParserUtil#errorAndAdvance}
   * emits a {@code PsiErrorElement} and consumes one token (unless at EOF) so outer loops always
   * progress. Wrapping in {@link CompactElementTypes#LITERAL_EXPR} guarantees a valid closed marker.</p>
   *
   * @param builder token stream positioned on a keyword or unexpected token.
   * @return closed marker for the keyword expression or fallback {@link CompactElementTypes#LITERAL_EXPR}.
   */
  private @NotNull PsiBuilder.Marker parseKeywordOrError(@NotNull PsiBuilder builder) {
    if (at(builder, CompactTokenTypes.PAD)) {
      return parseKeywordCallExpression(builder, CompactElementTypes.PAD_EXPR);
    }
    if (at(builder, CompactTokenTypes.DEFAULT)) {
      return parseDefaultExpression(builder);
    }
    if (at(builder, CompactTokenTypes.MAP)) {
      return parseKeywordCallExpression(builder, CompactElementTypes.MAP_EXPR);
    }
    if (at(builder, CompactTokenTypes.FOLD)) {
      return parseKeywordCallExpression(builder, CompactElementTypes.FOLD_EXPR);
    }
    if (at(builder, CompactTokenTypes.SLICE)) {
      return parseSliceExpression(builder);
    }
    if (at(builder, CompactTokenTypes.ASSERT)) {
      return parseKeywordCallExpression(builder, CompactElementTypes.ASSERT_EXPR);
    }
    if (at(builder, CompactTokenTypes.EMIT)) {
      return parseKeywordCallExpression(builder, CompactElementTypes.EMIT_EXPR);
    }
    if (at(builder, CompactTokenTypes.DISCLOSE)) {
      return parseKeywordCallExpression(builder, CompactElementTypes.DISCLOSE_EXPR);
    }

    PsiBuilder.Marker error = builder.mark();
    CompactParserUtil.errorAndAdvance(builder, "Expected expression");
    error.done(CompactElementTypes.LITERAL_EXPR);
    return error;
  }

  /**
   * Bounded lookahead checking whether a balanced {@code (...)} group precedes {@code =>} or {@code :}.
   * Tracks parenthesis nesting from {@code i = 0} ({@code '('}) up to {@value #MAX_LAMBDA_LOOKAHEAD_TOKENS}
   * non-trivia tokens; when {@code depth == 0}, checks {@code lookAhead(i + 1)} for {@code ARROW} or
   * {@code COLON} (explicit return type). Returns {@code false} on EOF ({@code null}) or budget exhaustion.
   *
   * @param builder token stream positioned on {@link CompactTokenTypes#LPAREN}.
   * @return {@code true} if the balanced group immediately precedes {@code =>} or {@code :}.
   */
  private boolean looksLikeLambdaExpression(@NotNull PsiBuilder builder) {
    int depth = 0;
    for (int i = 0; i < MAX_LAMBDA_LOOKAHEAD_TOKENS; i++) {
      IElementType token = builder.lookAhead(i);
      if (token == null) { // Reached EOF before finding matching ')'.
        return false;
      }
      if (token == CompactTokenTypes.LPAREN) {
        depth++;
      } else if (token == CompactTokenTypes.RPAREN) {
        depth--;
        if (depth == 0) {
          IElementType next = builder.lookAhead(i + 1);
          return next == CompactTokenTypes.ARROW || next == CompactTokenTypes.COLON;
        }
      }
    }
    return false;
  }

  /**
   * Speculatively parses an arrow lambda {@code (params)[: ReturnType] => (block | expr)}.
   *
   * <p><b>Two-Marker Rollback Pattern:</b> Places {@code rollback} outside {@code lambda}, delegates
   * params/return type to {@link CompactTypePatternParser}, and checks for {@code =>}. If absent,
   * drops {@code lambda} and calls {@code rollback.rollbackTo()} to erase all consumed tokens, child
   * nodes, and errors. On match, parses block or expression body, closes {@code lambda}, and calls
   * {@code rollback.drop()} to commit.</p>
   *
   * @param builder token stream positioned on {@link CompactTokenTypes#LPAREN}.
   * @return closed {@link CompactElementTypes#LAMBDA_EXPR} marker, or {@code null} if rolled back.
   */
  private @Nullable PsiBuilder.Marker tryParseLambdaExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker rollback = builder.mark();
    PsiBuilder.Marker lambda = builder.mark();
    context.typePattern.parseArrowParameterList(builder);
    if (at(builder, CompactTokenTypes.COLON)) {
      context.typePattern.parseReturnType(builder);
    }
    if (!at(builder, CompactTokenTypes.ARROW)) {
      lambda.drop();
      rollback.rollbackTo();
      return null;
    }

    builder.advanceLexer(); // Consume '=>'.
    if (at(builder, CompactTokenTypes.LBRACE)) {
      context.statement.parseBlock(builder);
    } else {
      expressionParser.parseExpression(builder);
    }
    lambda.done(CompactElementTypes.LAMBDA_EXPR);
    rollback.drop(); // Commit lambda AST without rewinding cursor.
    return lambda;
  }

  /**
   * Parses an identifier-led reference, call, or struct literal with optional generic arguments {@code <...>}.
   *
   * <p><b>Ambiguity ({@code f<T>(x)} vs {@code a < b > c}):</b> When {@code <} follows the identifier,
   * speculatively parses {@code <...>} under {@code genericAttempt}. Since Compact generic value syntax
   * only applies to calls ({@code '('}) and struct literals ({@code '{'}), anything else triggers
   * {@code genericAttempt.rollbackTo()} so {@code <} is parsed as a binary relational operator.</p>
   *
   * @param builder token stream positioned on {@link CompactTokenTypes#IDENTIFIER}.
   * @return closed {@code CALL_EXPR}, {@code STRUCT_LITERAL_EXPR}, or {@code REFERENCE_EXPR} marker.
   */
  private @NotNull PsiBuilder.Marker parseReferenceLikeExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker expression = builder.mark();
    builder.advanceLexer(); // Consume leading identifier.
    boolean hasCommittedGenericArguments = false;
    if (at(builder, CompactTokenTypes.LT)) {
      PsiBuilder.Marker genericAttempt = builder.mark();
      context.typePattern.parseGenericArgumentList(builder);
      if (at(builder, CompactTokenTypes.LPAREN) || at(builder, CompactTokenTypes.LBRACE)) {
        genericAttempt.drop(); // Keep generic argument list as child of call/struct literal.
        hasCommittedGenericArguments = true;
      } else {
        genericAttempt.rollbackTo(); // Not a generic call/struct; let '<' be binary comparison.
      }
    }

    if (at(builder, CompactTokenTypes.LPAREN)) {
      expressionParser.parseArgumentList(builder);
      expression.done(CompactElementTypes.CALL_EXPR);
    } else if (at(builder, CompactTokenTypes.LBRACE)) {
      expressionParser.parseStructArgumentList(builder);
      expression.done(CompactElementTypes.STRUCT_LITERAL_EXPR);
    } else {
      if (hasCommittedGenericArguments) {
        builder.error("Expected '(' or '{' after generic arguments");
      }
      expression.done(CompactElementTypes.REFERENCE_EXPR);
    }
    return expression;
  }

  /**
   * Parses a tuple/vector literal {@code [expr, ...spread]} with trailing-comma tolerance and
   * anti-freeze advancement on unexpected tokens.
   *
   * @param builder token stream positioned on {@link CompactTokenTypes#LBRACKET}.
   * @return closed {@link CompactElementTypes#TUPLE_EXPR} marker.
   */
  private @NotNull PsiBuilder.Marker parseTupleExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker tuple = builder.mark();
    expect(builder, CompactTokenTypes.LBRACKET, "Expected '['");
    while (!builder.eof() && !at(builder, CompactTokenTypes.RBRACKET)) {
      parseTupleArgument(builder);
      if (at(builder, CompactTokenTypes.COMMA)) {
        builder.advanceLexer();
      } else if (!at(builder, CompactTokenTypes.RBRACKET)) {
        builder.error("Expected ',' or ']'");
        builder.advanceLexer(); // Guarantee forward progress on unexpected tokens.
      }
    }
    expect(builder, CompactTokenTypes.RBRACKET, "Expected ']'");
    tuple.done(CompactElementTypes.TUPLE_EXPR);
    return tuple;
  }

  /**
   * Parses a single tuple element with optional {@code ...} spread prefix ({@link CompactElementTypes#TUPLE_ARG}).
   *
   * @param builder token stream positioned at an element expression or {@code ...}.
   */
  private void parseTupleArgument(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker argument = builder.mark();
    if (at(builder, CompactTokenTypes.SPREAD)) {
      builder.advanceLexer(); // Consume '...'.
    }
    expressionParser.parseExpression(builder);
    argument.done(CompactElementTypes.TUPLE_ARG);
  }

  /**
   * Parses a Compact byte-array literal expression {@code Bytes[b0, b1, ...]}.
   *
   * @param builder token stream positioned on {@link CompactTokenTypes#BYTES_TYPE} followed by {@code '['}.
   * @return closed {@link CompactElementTypes#BYTES_EXPR} marker.
   */
  private @NotNull PsiBuilder.Marker parseBytesExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker bytes = builder.mark();
    expect(builder, CompactTokenTypes.BYTES_TYPE, "Expected 'Bytes'");
    expect(builder, CompactTokenTypes.LBRACKET, "Expected '['");
    expressionParser.parseExpressionSequenceUntil(CompactExpressionParser.RBRACKET_TERMINATOR, builder);
    expect(builder, CompactTokenTypes.RBRACKET, "Expected ']'");
    bytes.done(CompactElementTypes.BYTES_EXPR);
    return bytes;
  }

  /**
   * Parses keyword-led calls sharing {@code keyword(args...)} syntax ({@code pad}, {@code map},
   * {@code fold}, {@code assert}, {@code emit}, {@code disclose}).
   *
   * @param builder        token stream positioned on the keyword token.
   * @param expressionType target {@link CompactElementTypes} composite type.
   * @return closed marker of {@code expressionType}.
   */
  private @NotNull PsiBuilder.Marker parseKeywordCallExpression(
          @NotNull PsiBuilder builder,
          @NotNull IElementType expressionType) {
    PsiBuilder.Marker expression = builder.mark();
    builder.advanceLexer(); // Consume built-in expression keyword.
    expressionParser.parseArgumentList(builder);
    expression.done(expressionType);
    return expression;
  }

  /**
   * Parses a Compact default-value expression {@code default<Type>}.
   *
   * @param builder token stream positioned on {@link CompactTokenTypes#DEFAULT}.
   * @return closed {@link CompactElementTypes#DEFAULT_EXPR} marker.
   */
  private @NotNull PsiBuilder.Marker parseDefaultExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker expression = builder.mark();
    expect(builder, CompactTokenTypes.DEFAULT, "Expected 'default'");
    expect(builder, CompactTokenTypes.LT, "Expected '<'");
    context.typePattern.parseType(builder);
    expect(builder, CompactTokenTypes.GT, "Expected '>'");
    expression.done(CompactElementTypes.DEFAULT_EXPR);
    return expression;
  }

  /**
   * Parses a Compact slice expression {@code slice<Length>(target, startIndex)}.
   *
   * @param builder token stream positioned on {@link CompactTokenTypes#SLICE}.
   * @return closed {@link CompactElementTypes#SLICE_EXPR} marker.
   */
  private @NotNull PsiBuilder.Marker parseSliceExpression(@NotNull PsiBuilder builder) {
    PsiBuilder.Marker expression = builder.mark();
    expect(builder, CompactTokenTypes.SLICE, "Expected 'slice'");
    expect(builder, CompactTokenTypes.LT, "Expected '<'");
    context.typePattern.parseTypeSize(builder);
    expect(builder, CompactTokenTypes.GT, "Expected '>'");
    expressionParser.parseArgumentList(builder);
    expression.done(CompactElementTypes.SLICE_EXPR);
    return expression;
  }

  /**
   * Returns {@code true} if {@code token} is a boolean, string, or natural-number literal.
   *
   * @param token current token type (may be {@code null} at EOF).
   * @return {@code true} when {@code token} is an expression literal.
   */
  private static boolean isLiteral(@Nullable IElementType token) {
    return token == CompactTokenTypes.TRUE
            || token == CompactTokenTypes.FALSE
            || token == CompactTokenTypes.STRING_LITERAL
            || CompactTypePatternParser.isNatLiteral(token);
  }
}
