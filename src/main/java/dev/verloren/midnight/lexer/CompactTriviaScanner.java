package dev.verloren.midnight.lexer;

import com.intellij.psi.TokenType;
import org.jetbrains.annotations.NotNull;

/**
 * Package-private scanner delegate for whitespace, string literals, and comments in {@link CompactLexer}.
 *
 * <p>Encapsulates multi-character trivia scanning while preserving strict forward progress and
 * graceful incomplete-input recovery:</p>
 * <ul>
 *   <li><b>Strings:</b> Recognizes single- and double-quoted literals with backslash escapes, emitting
 *       {@link CompactTokenTypes#UNTERMINATED_STRING} at EOF or raw line terminators.</li>
 *   <li><b>Comments:</b> Differentiates {@code /} ({@link CompactTokenTypes#SLASH}), line comments
 *       ({@code //}), and block comments ({@code /* ... *&#47;}). Nested {@code /*} inside a block
 *       comment is rejected immediately as {@link CompactTokenTypes#UNTERMINATED_BLOCK_COMMENT}
 *       to match the Compact compiler's {@code nested-comment-error} rule.</li>
 * </ul>
 *
 * <p><b>Threading:</b> Stateless utility; operates solely on the passed {@link CompactLexer} instance.</p>
 *
 * @see CompactLexer
 */
final class CompactTriviaScanner {

  private CompactTriviaScanner() {
  }

  /**
   * Consumes one or more contiguous whitespace characters starting at {@code lexer.position}.
   *
   * @param lexer the active lexer cursor positioned on whitespace
   */
  static void scanWhitespace(@NotNull CompactLexer lexer) {
    int pos = lexer.position;
    int end = lexer.endOffset;
    while (pos < end && CompactCharClassifier.isWhitespace(lexer.charAt(pos))) {
      pos++;
    }
    lexer.finishToken(pos, TokenType.WHITE_SPACE);
  }

  /**
   * Scans a single- or double-quoted string literal starting at {@code lexer.position}.
   *
   * @param lexer the active lexer cursor positioned on the opening quote
   * @param quote opening quote delimiter ({@code '"'} or {@code '\''})
   */
  static void scanString(@NotNull CompactLexer lexer, char quote) {
    int pos = lexer.position + 1;
    int end = lexer.endOffset;

    while (pos < end) {
      char ch = lexer.charAt(pos);
      if (ch == '\\') {
        pos++;
        if (pos >= end) {
          lexer.finishToken(pos, CompactTokenTypes.UNTERMINATED_STRING);
          return;
        }
        pos++;
        continue;
      }
      if (ch == quote) {
        lexer.finishToken(pos + 1, CompactTokenTypes.STRING_LITERAL);
        return;
      }
      if (ch == '\n' || ch == '\r') {
        lexer.finishToken(pos, CompactTokenTypes.UNTERMINATED_STRING);
        return;
      }
      pos++;
    }

    lexer.finishToken(pos, CompactTokenTypes.UNTERMINATED_STRING);
  }

  /**
   * Scans a {@code //}, {@code /* ... *&#47;}, or bare {@code /} token starting at {@code lexer.position}.
   *
   * @param lexer the active lexer cursor positioned on {@code '/'}
   */
  static void scanSlashOrComment(@NotNull CompactLexer lexer) {
    int pos = lexer.position + 1;
    int end = lexer.endOffset;
    if (pos >= end) {
      lexer.finishToken(pos, CompactTokenTypes.SLASH);
      return;
    }

    char next = lexer.charAt(pos);
    if (next == '/') {
      scanLineComment(lexer, pos, end);
      return;
    }
    if (next == '*') {
      scanBlockComment(lexer, pos + 1, end);
      return;
    }
    lexer.finishToken(pos, CompactTokenTypes.SLASH);
  }

  private static void scanLineComment(@NotNull CompactLexer lexer, int pos, int end) {
    do {
      pos++;
    } while (pos < end && lexer.charAt(pos) != '\n' && lexer.charAt(pos) != '\r');
    lexer.finishToken(pos, CompactTokenTypes.LINE_COMMENT);
  }

  private static void scanBlockComment(@NotNull CompactLexer lexer, int pos, int end) {
    while (pos < end) {
      char ch = lexer.charAt(pos);
      if (ch == '/' && pos + 1 < end && lexer.charAt(pos + 1) == '*') {
        lexer.finishToken(pos, CompactTokenTypes.UNTERMINATED_BLOCK_COMMENT);
        return;
      }
      if (ch == '*' && pos + 1 < end && lexer.charAt(pos + 1) == '/') {
        lexer.finishToken(pos + 2, CompactTokenTypes.BLOCK_COMMENT);
        return;
      }
      pos++;
    }
    lexer.finishToken(pos, CompactTokenTypes.UNTERMINATED_BLOCK_COMMENT);
  }
}
