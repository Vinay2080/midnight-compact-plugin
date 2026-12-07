package dev.verloren.midnight.lexer;

import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;

/**
 * Package-private multi-character operator and dot-sequence scanner for {@link CompactLexer}.
 *
 * <p>Disambiguates 1-, 2-, and 3-character operator tokens such as relational pairs
 * ({@code >=}, {@code <=}, {@code !=}), logical pairs ({@code &&}, {@code ||}),
 * assignments/arrows ({@code =}, {@code ==}, {@code =>}, {@code +=}, {@code -=}),
 * and dot operators ({@code .}, {@code ..}, {@code ...}).</p>
 *
 * <p><b>Threading:</b> Stateless utility; operates strictly on the passed {@link CompactLexer} cursor.</p>
 *
 * @see CompactLexer
 */
final class CompactOperatorScanner {

  private CompactOperatorScanner() {
  }

  /**
   * Scans an operator starting with {@code ch} at {@code lexer.position}.
   *
   * @param lexer the active lexer cursor
   * @param ch    the character at {@code lexer.position}
   */
  static void scan(@NotNull CompactLexer lexer, char ch) {
    switch (ch) {
      case '>' -> scanTwoChar(lexer, '=', CompactTokenTypes.GTE, CompactTokenTypes.GT);
      case '<' -> scanTwoChar(lexer, '=', CompactTokenTypes.LTE, CompactTokenTypes.LT);
      case '!' -> scanTwoChar(lexer, '=', CompactTokenTypes.NEQ, CompactTokenTypes.NOT);
      case '&' -> scanTwoChar(lexer, '&', CompactTokenTypes.ANDAND, TokenType.BAD_CHARACTER);
      case '|' -> scanTwoChar(lexer, '|', CompactTokenTypes.OROR, TokenType.BAD_CHARACTER);
      case '+' -> scanTwoChar(lexer, '=', CompactTokenTypes.PLUS_ASSIGN, CompactTokenTypes.PLUS);
      case '-' -> scanTwoChar(lexer, '=', CompactTokenTypes.MINUS_ASSIGN, CompactTokenTypes.MINUS);
      case '=' -> scanEquals(lexer);
      case '.' -> scanDot(lexer);
      default -> lexer.finishToken(lexer.position + 1, TokenType.BAD_CHARACTER);
    }
  }

  private static void scanTwoChar(
      @NotNull CompactLexer lexer,
      char expectedSecond,
      @NotNull IElementType twoCharType,
      @NotNull IElementType singleCharType
  ) {
    int pos = lexer.position + 1;
    if (pos < lexer.endOffset && lexer.charAt(pos) == expectedSecond) {
      lexer.finishToken(pos + 1, twoCharType);
    } else {
      lexer.finishToken(pos, singleCharType);
    }
  }

  private static void scanEquals(@NotNull CompactLexer lexer) {
    int pos = lexer.position + 1;
    if (pos < lexer.endOffset) {
      char next = lexer.charAt(pos);
      if (next == '=') {
        lexer.finishToken(pos + 1, CompactTokenTypes.EQEQ);
        return;
      }
      if (next == '>') {
        lexer.finishToken(pos + 1, CompactTokenTypes.ARROW);
        return;
      }
    }
    lexer.finishToken(pos, CompactTokenTypes.ASSIGN);
  }

  private static void scanDot(@NotNull CompactLexer lexer) {
    int pos = lexer.position + 1;
    int end = lexer.endOffset;
    if (pos < end && lexer.charAt(pos) == '.') {
      if (pos + 1 < end && lexer.charAt(pos + 1) == '.') {
        lexer.finishToken(pos + 2, CompactTokenTypes.SPREAD);
      } else {
        lexer.finishToken(pos + 1, CompactTokenTypes.RANGE);
      }
      return;
    }
    lexer.finishToken(pos, CompactTokenTypes.DOT);
  }
}
