package dev.verloren.midnight.lexer;

import com.intellij.lexer.LexerBase;
import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.intellij.util.text.CharArrayUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Handwritten, stateless lexer coordinator for the Compact smart contract language.
 *
 * <p>Extends IntelliJ's {@link LexerBase} and tokenizes an input character buffer into atomic
 * {@link IElementType} tokens for AST construction ({@code CompactParserDefinition}), Tier-1 syntax
 * highlighting ({@code CompactSyntaxHighlighter}), word indexing ({@code DefaultWordsScanner}),
 * and rename validation ({@code CompactNamesValidator}).</p>
 *
 * <h3>Lexing &amp; Delegation Architecture</h3>
 * <pre>
 *   CompactLexer.advance()
 *     ├── CompactCharClassifier   ──► byte[128] ASCII bitmask + Unicode fallback
 *     ├── CompactKeywordLookup    ──► zero-allocation Phase B keyword/type dispatch
 *     ├── CompactNumberScanner    ──► hex / binary / octal / decimal / SemVer / '..' guard
 *     ├── CompactTriviaScanner    ──► whitespace, strings, '//' and '/* ... *&#47;' comments
 *     └── CompactOperatorScanner  ──► multi-char operators and '.', '..', '...'
 * </pre>
 *
 * <ul>
 *   <li><b>Fast Buffer Access:</b> Extracts a direct {@code char[]} via
 *       {@link CharArrayUtil#fromSequenceWithoutCopying(CharSequence)} when contiguous, falling
 *       back transparently to {@link CharSequence#charAt(int)} on rope/gap-buffer documents.</li>
 *   <li><b>Sub-Slice Safety:</b> Never assumes {@code startOffset == 0} or {@code endOffset == buffer.length()},
 *       preserving incremental highlighting invariants on editor sub-slices.</li>
 *   <li><b>Statelessness:</b> Always returns {@code 0} from {@link #getState()}.</li>
 * </ul>
 *
 * @see CompactCharClassifier
 * @see CompactKeywordLookup
 * @see CompactNumberScanner
 * @see CompactTriviaScanner
 * @see CompactOperatorScanner
 */
public final class CompactLexer extends LexerBase {

  private CharSequence buffer = "";
  private char @Nullable [] chars;
  int endOffset;
  int position;
  private int tokenStart;
  private int tokenEnd;
  private IElementType tokenType;

  @Override
  public void start(@NotNull CharSequence buffer, int startOffset, int endOffset, int initialState) {
    this.buffer = buffer;
    char[] candidate = CharArrayUtil.fromSequenceWithoutCopying(buffer);
    this.chars = candidate != null && candidate.length >= endOffset ? candidate : null;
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
    char ch = charAt(position);
    if (ch >= CompactCharClassifier.ASCII_LIMIT) {
      advanceNonAscii(ch);
      return;
    }
    if (CompactCharClassifier.isWhitespace(ch)) {
      CompactTriviaScanner.scanWhitespace(this);
    } else if (CompactCharClassifier.isIdentifierStart(ch)) {
      lexIdentifierOrKeyword(position + 1);
    } else if (CompactCharClassifier.isDigit(ch)) {
      CompactNumberScanner.scan(this);
    } else if (ch == '"' || ch == '\'') {
      CompactTriviaScanner.scanString(this, ch);
    } else if (ch == '/') {
      CompactTriviaScanner.scanSlashOrComment(this);
    } else {
      IElementType single = singleCharToken(ch);
      if (single != null) {
        finishToken(position + 1, single);
      } else {
        CompactOperatorScanner.scan(this, ch);
      }
    }
  }

  @Override
  public @NotNull CharSequence getBufferSequence() {
    return buffer;
  }

  @Override
  public int getBufferEnd() {
    return endOffset;
  }

  char charAt(int index) {
    return chars != null ? chars[index] : buffer.charAt(index);
  }

  int codePointAt(int index) {
    char first = charAt(index);
    if (Character.isHighSurrogate(first) && index + 1 < endOffset) {
      char second = charAt(index + 1);
      if (Character.isLowSurrogate(second)) {
        return Character.toCodePoint(first, second);
      }
    }
    return first;
  }

  boolean hasDirectCharArray() {
    return chars != null;
  }

  void finishToken(int nextPosition, @NotNull IElementType type) {
    this.position = nextPosition;
    this.tokenEnd = nextPosition;
    this.tokenType = type;
  }

  private void advanceNonAscii(char first) {
    if (CompactCharClassifier.isWhitespace(first)) {
      CompactTriviaScanner.scanWhitespace(this);
      return;
    }
    int cp = codePointAt(position);
    int charCount = Character.charCount(cp);
    if (CompactCharClassifier.isIdentifierStart(cp)) {
      lexIdentifierOrKeyword(position + charCount);
    } else {
      finishToken(position + charCount, TokenType.BAD_CHARACTER);
    }
  }

  private void lexIdentifierOrKeyword(int pos) {
    while (pos < endOffset) {
      char ch = charAt(pos);
      if (ch < CompactCharClassifier.ASCII_LIMIT) {
        if (!CompactCharClassifier.isIdentifierPart(ch)) {
          break;
        }
        pos++;
      } else {
        int cp = codePointAt(pos);
        if (!CompactCharClassifier.isIdentifierPart(cp)) {
          break;
        }
        pos += Character.charCount(cp);
      }
    }
    finishToken(pos, CompactKeywordLookup.resolve(chars, buffer, tokenStart, pos));
  }

  private static @Nullable IElementType singleCharToken(char ch) {
    return switch (ch) {
      case ';' -> CompactTokenTypes.SEMICOLON;
      case '(' -> CompactTokenTypes.LPAREN;
      case ')' -> CompactTokenTypes.RPAREN;
      case ',' -> CompactTokenTypes.COMMA;
      case '[' -> CompactTokenTypes.LBRACKET;
      case ']' -> CompactTokenTypes.RBRACKET;
      case '{' -> CompactTokenTypes.LBRACE;
      case '}' -> CompactTokenTypes.RBRACE;
      case ':' -> CompactTokenTypes.COLON;
      case '?' -> CompactTokenTypes.QUESTION;
      case '%' -> CompactTokenTypes.PERCENT;
      case '*' -> CompactTokenTypes.STAR;
      case '#' -> CompactTokenTypes.HASH;
      default -> null;
    };
  }
}
