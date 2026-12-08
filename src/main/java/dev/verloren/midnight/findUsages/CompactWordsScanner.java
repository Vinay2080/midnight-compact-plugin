package dev.verloren.midnight.findUsages;

import com.intellij.lang.cacheBuilder.VersionedWordsScanner;
import com.intellij.lang.cacheBuilder.WordOccurrence;
import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.intellij.util.Processor;
import dev.verloren.midnight.lexer.CompactLexer;
import dev.verloren.midnight.lexer.CompactTokenSets;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import org.jetbrains.annotations.NotNull;

/**
 * Code-point-aware {@link VersionedWordsScanner} for Compact source files.
 *
 * <h3>Why Not {@link com.intellij.lang.cacheBuilder.DefaultWordsScanner}?</h3>
 * <p>IntelliJ's {@code DefaultWordsScanner.stripWords()} scans identifier tokens UTF-16 {@code char} by
 * {@code char} using {@link Character#isJavaIdentifierStart(char)}. Surrogate halves for supplementary
 * Unicode code points (for example mathematical symbols like {@code \uD835\uDC1A}) fail that single-{@code char}
 * check, causing {@code IdIndex} to drop valid Compact identifiers from cross-file Find Usages.</p>
 *
 * <h3>Indexing Behaviour</h3>
 * <ul>
 *   <li>{@link CompactTokenTypes#IDENTIFIER} tokens are emitted directly as full {@link WordOccurrence.Kind#CODE}
 *       words without re-splitting.</li>
 *   <li>{@link CompactTokenSets#COMMENTS} and {@link CompactTokenSets#LITERALS} are scanned with bounded
 *       UTF-16 surrogate pair awareness ({@link #codePointAt(CharSequence, int, int)}).</li>
 *   <li>Whitespace and {@link TokenType#BAD_CHARACTER} tokens are skipped.</li>
 * </ul>
 *
 * <h3>Concurrency Contract</h3>
 * <p>Not thread-safe; {@link CompactFindUsagesProvider#getWordsScanner()} must return a fresh instance per
 * indexing/search request. Concurrent reuse throws {@link IllegalStateException}.</p>
 */
public final class CompactWordsScanner extends VersionedWordsScanner {

  private static final int SCANNER_VERSION = 2;
  private static final int ASCII_LIMIT = 128;

  private final CompactLexer lexer = new CompactLexer();
  private volatile boolean busy;

  @Override
  public int getVersion() {
    return SCANNER_VERSION;
  }

  @Override
  public void processWords(
          @NotNull CharSequence fileText,
          @NotNull Processor<? super WordOccurrence> processor) {
    if (busy) {
      throw new IllegalStateException(
              "CompactWordsScanner must be instantiated per request and not shared across threads");
    }
    busy = true;
    try {
      lexer.start(fileText);
      WordOccurrence occurrence = new WordOccurrence(fileText, 0, 0, null);
      IElementType type;
      while ((type = lexer.getTokenType()) != null) {
        if (!processToken(fileText, type, occurrence, processor)) {
          return;
        }
        lexer.advance();
      }
    } finally {
      busy = false;
    }
  }

  private boolean processToken(
          @NotNull CharSequence fileText,
          @NotNull IElementType type,
          @NotNull WordOccurrence occurrence,
          @NotNull Processor<? super WordOccurrence> processor) {
    int start = lexer.getTokenStart();
    int end = lexer.getTokenEnd();
    if (type == CompactTokenTypes.IDENTIFIER) {
      occurrence.init(fileText, start, end, WordOccurrence.Kind.CODE);
      return processor.process(occurrence);
    }
    if (CompactTokenSets.COMMENTS.contains(type)) {
      return scanWords(processor, fileText, start, end, WordOccurrence.Kind.COMMENTS, occurrence);
    }
    if (CompactTokenSets.LITERALS.contains(type)) {
      return scanWords(processor, fileText, start, end, WordOccurrence.Kind.LITERALS, occurrence);
    }
    if (type != CompactTokenTypes.WHITE_SPACE && type != TokenType.BAD_CHARACTER) {
      return scanWords(processor, fileText, start, end, WordOccurrence.Kind.CODE, occurrence);
    }
    return true;
  }

  private static boolean scanWords(
          @NotNull Processor<? super WordOccurrence> processor,
          @NotNull CharSequence text,
          int from,
          int to,
          @NotNull WordOccurrence.Kind kind,
          @NotNull WordOccurrence occurrence) {
    int index = from;
    while (index < to) {
      int cp = codePointAt(text, index, to);
      int charCount = Character.charCount(cp);
      if (isWordPart(cp)) {
        int wordStart = index;
        index += charCount;
        while (index < to) {
          int nextCp = codePointAt(text, index, to);
          if (isWordPart(nextCp)) {
            index += Character.charCount(nextCp);
          } else {
            break;
          }
        }
        occurrence.init(text, wordStart, index, kind);
        if (!processor.process(occurrence)) {
          return false;
        }
      } else {
        index += charCount;
      }
    }
    return true;
  }

  private static int codePointAt(@NotNull CharSequence text, int index, int limit) {
    char first = text.charAt(index);
    if (Character.isHighSurrogate(first) && index + 1 < limit) {
      char second = text.charAt(index + 1);
      if (Character.isLowSurrogate(second)) {
        return Character.toCodePoint(first, second);
      }
    }
    return first;
  }

  private static boolean isWordPart(int codePoint) {
    if (codePoint < ASCII_LIMIT) {
      return (codePoint >= 'a' && codePoint <= 'z')
              || (codePoint >= 'A' && codePoint <= 'Z')
              || (codePoint >= '0' && codePoint <= '9')
              || codePoint == '_'
              || codePoint == '$';
    }
    return Character.isJavaIdentifierPart(codePoint);
  }
}
