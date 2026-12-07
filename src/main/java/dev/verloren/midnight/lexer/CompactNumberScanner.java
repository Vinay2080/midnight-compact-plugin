package dev.verloren.midnight.lexer;

import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;

/**
 * Package-private numeric and semantic-version scanner delegate for {@link CompactLexer}.
 *
 * <p>Handles all tokens beginning with a decimal digit, including prefixed integer literals
 * ({@code 0x...}, {@code 0b...}, {@code 0o...}), plain decimal literals, semantic version literals
 * ({@code 1.2}, {@code 1.2.3}) used in {@code pragma} directives, and malformed version recovery
 * ({@link CompactTokenTypes#INVALID_VERSION}).</p>
 *
 * <h3>Range Operator Lookahead Guard</h3>
 * <p>Stops decimal/version scanning immediately before {@code ..} so range expressions such as
 * {@code 0..10} or {@code 1..N} emit {@code DECIMAL_LITERAL} followed by {@link CompactTokenTypes#RANGE}
 * instead of consuming the leading dot into an invalid version token.</p>
 *
 * <p><b>Threading:</b> Stateless utility; operates strictly on the {@link CompactLexer} cursor passed
 * by the active highlighting, parsing, or word-indexing thread.</p>
 *
 * @see CompactLexer
 * @see CompactCharClassifier
 */
final class CompactNumberScanner {

  private CompactNumberScanner() {
  }

  /**
   * Scans a numeric literal or semantic version token starting at {@code lexer.position}.
   *
   * @param lexer the active lexer cursor positioned on a leading digit
   */
  static void scan(@NotNull CompactLexer lexer) {
    int pos = lexer.position;
    int end = lexer.endOffset;
    if (lexer.charAt(pos) == '0' && pos + 1 < end) {
      char prefix = lexer.charAt(pos + 1);
      if (prefix == 'x' || prefix == 'X') {
        scanHex(lexer, pos + 2, end);
        return;
      }
      if (prefix == 'b' || prefix == 'B') {
        scanBinary(lexer, pos + 2, end);
        return;
      }
      if (prefix == 'o' || prefix == 'O') {
        scanOctal(lexer, pos + 2, end);
        return;
      }
    }
    scanDecimalOrVersion(lexer);
  }

  private static void scanHex(@NotNull CompactLexer lexer, int pos, int end) {
    while (pos < end && CompactCharClassifier.isHexDigit(lexer.charAt(pos))) {
      pos++;
    }
    lexer.finishToken(pos, CompactTokenTypes.HEX_LITERAL);
  }

  private static void scanBinary(@NotNull CompactLexer lexer, int pos, int end) {
    while (pos < end) {
      char ch = lexer.charAt(pos);
      if (ch != '0' && ch != '1') {
        break;
      }
      pos++;
    }
    lexer.finishToken(pos, CompactTokenTypes.BINARY_LITERAL);
  }

  private static void scanOctal(@NotNull CompactLexer lexer, int pos, int end) {
    while (pos < end) {
      char ch = lexer.charAt(pos);
      if (ch < '0' || ch > '7') {
        break;
      }
      pos++;
    }
    lexer.finishToken(pos, CompactTokenTypes.OCTAL_LITERAL);
  }

  private static void scanDecimalOrVersion(@NotNull CompactLexer lexer) {
    int end = lexer.endOffset;
    int pos = consumeDigits(lexer, lexer.position, end);
    int dots = 0;

    while (dots < 2 && pos < end && lexer.charAt(pos) == '.') {
      if (pos + 1 < end && lexer.charAt(pos + 1) == '.') {
        // Range operator '..' follows; stop so '0..10' yields DECIMAL_LITERAL + RANGE.
        break;
      }
      dots++;
      pos++;
      if (pos >= end || !CompactCharClassifier.isDigit(lexer.charAt(pos))) {
        pos = consumeMalformedVersionTail(lexer, pos, end);
        lexer.finishToken(pos, CompactTokenTypes.INVALID_VERSION);
        return;
      }
      pos = consumeDigits(lexer, pos, end);
    }

    if (pos < end && CompactCharClassifier.isIdentifierStart(lexer.codePointAt(pos))) {
      pos = consumeMalformedVersionTail(lexer, pos, end);
      lexer.finishToken(pos, CompactTokenTypes.INVALID_VERSION);
      return;
    }

    IElementType type = dots > 0 ? CompactTokenTypes.VERSION_LITERAL : CompactTokenTypes.DECIMAL_LITERAL;
    lexer.finishToken(pos, type);
  }

  private static int consumeDigits(@NotNull CompactLexer lexer, int pos, int end) {
    while (pos < end && CompactCharClassifier.isDigit(lexer.charAt(pos))) {
      pos++;
    }
    return pos;
  }

  private static int consumeMalformedVersionTail(@NotNull CompactLexer lexer, int pos, int end) {
    while (pos < end) {
      char ch = lexer.charAt(pos);
      if (ch < CompactCharClassifier.ASCII_LIMIT) {
        if (!CompactCharClassifier.isIdentifierPart(ch) && ch != '.') {
          break;
        }
        pos++;
      } else {
        int cp = lexer.codePointAt(pos);
        if (!CompactCharClassifier.isIdentifierPart(cp)) {
          break;
        }
        pos += Character.charCount(cp);
      }
    }
    return pos;
  }
}
