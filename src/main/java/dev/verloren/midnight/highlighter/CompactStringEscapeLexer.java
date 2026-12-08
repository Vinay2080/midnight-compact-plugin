package dev.verloren.midnight.highlighter;

import com.intellij.lexer.LexerBase;
import com.intellij.psi.tree.IElementType;
import dev.verloren.midnight.CompactLanguage;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tier-1 highlighting sub-lexer used by {@link CompactSyntaxHighlighter} via
 * {@link com.intellij.lexer.LayeredLexer} to highlight escape sequences inside
 * {@link CompactTokenTypes#STRING_LITERAL} tokens immediately during typing.
 *
 * <p>Supports single-character escapes ({@code \n}, {@code \r}, {@code \t}, {@code \b},
 * {@code \f}, {@code \v}, {@code \0}, {@code \"}, {@code \'}, {@code \\}), line
 * continuations ({@code \<newline>}), 2-digit hex escapes ({@code \xHH}), 4-digit
 * compiler Unicode escapes (<code>&#92;uHHHH</code>), and braced Unicode escapes (<code>&#92;u{...}</code>).</p>
 *
 * <p><b>Layering &amp; Threading:</b> Used exclusively by {@link CompactSyntaxHighlighter};
 * {@link dev.verloren.midnight.parser.CompactParserDefinition} retains raw {@code CompactLexer}
 * so AST/PSI structure remains unchanged. Stateless per-buffer cursor, safe across rendering threads.</p>
 */
final class CompactStringEscapeLexer extends LexerBase {

  static final IElementType VALID_ESCAPE = new IElementType("COMPACT_VALID_STRING_ESCAPE", CompactLanguage.INSTANCE);
  static final IElementType INVALID_ESCAPE = new IElementType("COMPACT_INVALID_STRING_ESCAPE", CompactLanguage.INSTANCE);

  private CharSequence buffer = "";
  private int endOffset;
  private int position;
  private int tokenStart;
  private int tokenEnd;
  private IElementType tokenType;

  @Override
  public void start(@NotNull CharSequence buffer, int startOffset, int endOffset, int initialState) {
    this.buffer = buffer;
    this.endOffset = endOffset;
    this.position = startOffset;
    this.tokenStart = startOffset;
    this.tokenEnd = startOffset;
    this.tokenType = null;
    advance();
  }

  @Override
  public int getState() {
    return 0;
  }

  @Override
  public @Nullable IElementType getTokenType() {
    return tokenType;
  }

  @Override
  public int getTokenStart() {
    return tokenStart;
  }

  @Override
  public int getTokenEnd() {
    return tokenEnd;
  }

  @Override
  public void advance() {
    if (position >= endOffset) {
      tokenStart = endOffset;
      tokenEnd = endOffset;
      tokenType = null;
      return;
    }

    tokenStart = position;
    if (buffer.charAt(position) == '\\') {
      scanEscape();
      return;
    }

    int pos = position + 1;
    while (pos < endOffset && buffer.charAt(pos) != '\\') {
      pos++;
    }
    finishToken(pos, CompactTokenTypes.STRING_LITERAL);
  }

  @Override
  public @NotNull CharSequence getBufferSequence() {
    return buffer;
  }

  @Override
  public int getBufferEnd() {
    return endOffset;
  }

  private void scanEscape() {
    int nextIdx = position + 1;
    if (nextIdx >= endOffset) {
      finishToken(endOffset, INVALID_ESCAPE);
      return;
    }

    char esc = buffer.charAt(nextIdx);
    if (isSimpleEscape(esc)) {
      finishToken(nextIdx + 1, VALID_ESCAPE);
    } else if (esc == 'x') {
      scanHexByteEscape(nextIdx + 1);
    } else if (esc == 'u') {
      scanUnicodeEscape(nextIdx + 1);
    } else {
      // Advance across the full supplementary code point so unrecognized escapes never split a surrogate pair.
      int charCount = (Character.isHighSurrogate(esc)
          && nextIdx + 1 < endOffset
          && Character.isLowSurrogate(buffer.charAt(nextIdx + 1))) ? 2 : 1;
      finishToken(nextIdx + charCount, INVALID_ESCAPE);
    }
  }

  private void scanHexByteEscape(int hexStart) {
    if (hexStart + 1 < endOffset && isHexDigit(buffer.charAt(hexStart)) && isHexDigit(buffer.charAt(hexStart + 1))) {
      finishToken(hexStart + 2, VALID_ESCAPE);
    } else {
      finishToken(hexStart, INVALID_ESCAPE);
    }
  }

  private void scanUnicodeEscape(int afterU) {
    if (afterU < endOffset && buffer.charAt(afterU) == '{') {
      scanBracedUnicodeEscape(afterU + 1);
      return;
    }
    if (afterU + 3 < endOffset && allHex(afterU, afterU + 4)) {
      finishToken(afterU + 4, VALID_ESCAPE);
      return;
    }
    finishToken(afterU, INVALID_ESCAPE);
  }

  private void scanBracedUnicodeEscape(int hexStart) {
    int pos = hexStart;
    while (pos < endOffset && pos - hexStart < 6 && isHexDigit(buffer.charAt(pos))) {
      pos++;
    }
    if (pos > hexStart && pos < endOffset && buffer.charAt(pos) == '}') {
      finishToken(pos + 1, VALID_ESCAPE);
    } else if (pos < endOffset && buffer.charAt(pos) == '}') {
      finishToken(pos + 1, INVALID_ESCAPE);
    } else {
      finishToken(Math.min(hexStart, endOffset), INVALID_ESCAPE);
    }
  }

  private boolean allHex(int start, int end) {
    for (int i = start; i < end; i++) {
      if (!isHexDigit(buffer.charAt(i))) {
        return false;
      }
    }
    return true;
  }

  private void finishToken(int nextPos, @NotNull IElementType type) {
    this.position = nextPos;
    this.tokenEnd = nextPos;
    this.tokenType = type;
  }

  private static boolean isSimpleEscape(char ch) {
    return switch (ch) {
      case 'n', 'r', 't', 'b', 'f', 'v', '\\', '"', '\'', '0', '\n' -> true;
      default -> false;
    };
  }

  private static boolean isHexDigit(char ch) {
    return (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
  }
}
