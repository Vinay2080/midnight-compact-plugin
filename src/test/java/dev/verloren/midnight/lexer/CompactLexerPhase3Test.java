package dev.verloren.midnight.lexer;

import com.intellij.lexer.Lexer;
import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.intellij.util.text.CharArrayCharSequence;
import dev.verloren.midnight.highlighter.CompactSyntaxHighlighter;
import org.jetbrains.annotations.NotNull;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Concrete regression and boundary tests for Phase 3 lexer parity:
 * strict ASCII numeric/hex digits, UAX #31 and surrogate-pair identifiers,
 * split/unpaired surrogate safety, 3-component SemVer boundaries,
 * lexer instance reuse across buffer types, and repository corpus verification.
 */
public class CompactLexerPhase3Test {

  private static final Set<IElementType> UNEXPECTED_CORPUS_TOKENS = Set.of(
          TokenType.BAD_CHARACTER,
          CompactTokenTypes.INVALID_VERSION,
          CompactTokenTypes.UNTERMINATED_STRING,
          CompactTokenTypes.UNTERMINATED_BLOCK_COMMENT
  );

  private record TokenSpan(IElementType type, int start, int end, String text) {
  }

  @Test
  public void rejectsNonAsciiUnicodeDigitsAcrossDecimalHexAndVersion() {
    assertTokens("٠", TokenType.BAD_CHARACTER);
    assertTokens("۰", TokenType.BAD_CHARACTER);
    assertTokens("０", TokenType.BAD_CHARACTER);
    assertTokens("०", TokenType.BAD_CHARACTER);

    assertTokens("1٠2", CompactTokenTypes.DECIMAL_LITERAL, TokenType.BAD_CHARACTER, CompactTokenTypes.DECIMAL_LITERAL);
    assertTokens("0x1٠", CompactTokenTypes.HEX_LITERAL, TokenType.BAD_CHARACTER);
    assertTokens("1.٠", CompactTokenTypes.INVALID_VERSION);
    assertTokens("12.٠", CompactTokenTypes.INVALID_VERSION);
  }

  @Test
  public void acceptsUax31AndSurrogatePairIdentifiers() {
    String mathBoldA = "\uD835\uDC1A"; // U+1D41A MATHEMATICAL BOLD SMALL A
    assertTokens(mathBoldA, CompactTokenTypes.IDENTIFIER);
    assertTokens(mathBoldA + "1", CompactTokenTypes.IDENTIFIER);
    assertTokens("foo" + mathBoldA, CompactTokenTypes.IDENTIFIER);
    assertTokens("const " + mathBoldA + " = 1;",
            CompactTokenTypes.CONST, TokenType.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER, TokenType.WHITE_SPACE,
            CompactTokenTypes.ASSIGN, TokenType.WHITE_SPACE,
            CompactTokenTypes.DECIMAL_LITERAL, CompactTokenTypes.SEMICOLON);

    // Letter_Number (Nl), Nonspacing_Mark (Mn), Spacing_Mark (Mc), Connector_Punctuation (Pc)
    assertTokens("Ⅰ", CompactTokenTypes.IDENTIFIER);
    assertTokens("a\u0301", CompactTokenTypes.IDENTIFIER);
    assertTokens("aः", CompactTokenTypes.IDENTIFIER);
    assertTokens("a‿b", CompactTokenTypes.IDENTIFIER);

    // Non-ASCII digit cannot start an identifier, though Nd continues an identifier per UAX #31
    assertTokens("a٠", CompactTokenTypes.IDENTIFIER);
    assertTokens("٠a", TokenType.BAD_CHARACTER, CompactTokenTypes.IDENTIFIER);
  }

  @Test
  public void handlesSplitAndUnpairedSurrogatesAndSupplementaryNonLettersSafely() {
    String rocket = "\uD83D\uDE80"; // U+1F680 ROCKET (So)
    List<TokenSpan> rocketTokens = lexAll(rocket, 0, rocket.length());
    assertEquals(List.of(new TokenSpan(TokenType.BAD_CHARACTER, 0, 2, rocket)), rocketTokens);

    // Lone/split high surrogate at EOF, middle, and sub-slice boundary
    assertTokens("\uD835", TokenType.BAD_CHARACTER);
    assertTokens("abc\uD835", CompactTokenTypes.IDENTIFIER, TokenType.BAD_CHARACTER);
    assertTokens("a\uD835b", CompactTokenTypes.IDENTIFIER, TokenType.BAD_CHARACTER, CompactTokenTypes.IDENTIFIER);

    String splitSubSlice = "x\uD835\uDC1Ay";
    // Start directly on the low surrogate inside a sub-slice: must not crash or loop
    List<TokenSpan> lowSurrogateSlice = lexAll(splitSubSlice, 2, splitSubSlice.length());
    assertEquals(List.of(
            new TokenSpan(TokenType.BAD_CHARACTER, 2, 3, "\uDC1A"),
            new TokenSpan(CompactTokenTypes.IDENTIFIER, 3, 4, "y")
    ), lowSurrogateSlice);

    // End directly after the high surrogate inside a sub-slice
    List<TokenSpan> highSurrogateSlice = lexAll(splitSubSlice, 0, 2);
    assertEquals(List.of(
            new TokenSpan(CompactTokenTypes.IDENTIFIER, 0, 1, "x"),
            new TokenSpan(TokenType.BAD_CHARACTER, 1, 2, "\uD835")
    ), highSurrogateSlice);
  }

  @Test
  public void enforcesThreeComponentSemVerBoundaryMatchingCompiler() {
    assertTokens("1.2", CompactTokenTypes.VERSION_LITERAL);
    assertTokens("1.2.3", CompactTokenTypes.VERSION_LITERAL);
    assertTokens("1.2.3.4", CompactTokenTypes.VERSION_LITERAL, CompactTokenTypes.DOT, CompactTokenTypes.DECIMAL_LITERAL);
    assertTokens("1.2.3.", CompactTokenTypes.VERSION_LITERAL, CompactTokenTypes.DOT);
    assertTokens("1.2.3a", CompactTokenTypes.INVALID_VERSION);
    assertTokens("1\uD835\uDC1A", CompactTokenTypes.INVALID_VERSION);
    assertTokens("1.\uD835\uDC1A", CompactTokenTypes.INVALID_VERSION);
  }

  @Test
  public void unicodeAndSurrogateFuzzInputsMaintainContiguousProgress() {
    String[] fragments = {
            "0", "1", "٠", "0x", "a", "\uD835\uDC1A", "\uD83D\uDE80",
            "\uD835", "\uDC1A", "\u0301", "‿", ".", "..", "1.2.3", " ", ";"
    };
    Random random = new Random(20261208L);
    for (int trial = 0; trial < 300; trial++) {
      StringBuilder sb = new StringBuilder();
      int parts = 4 + random.nextInt(24);
      for (int i = 0; i < parts; i++) {
        sb.append(fragments[random.nextInt(fragments.length)]);
      }
      String input = sb.toString();
      List<TokenSpan> spans = lexAll(input, 0, input.length());
      List<TokenSpan> fromArray = lexAll(new CharArrayCharSequence(input.toCharArray()), 0, input.length());
      List<TokenSpan> fromFallback = lexAll(new NonArrayCharSequence(input), 0, input.length());
      assertEquals("Array mismatch on trial " + trial, spans, fromArray);
      assertEquals("Fallback mismatch on trial " + trial, spans, fromFallback);

      if (input.length() > 3) {
        int sliceStart = 1 + random.nextInt(Math.max(1, input.length() / 3));
        int sliceEnd = sliceStart + random.nextInt(input.length() - sliceStart);
        List<TokenSpan> sliceString = lexAll(input, sliceStart, sliceEnd);
        List<TokenSpan> sliceFallback = lexAll(new NonArrayCharSequence(input), sliceStart, sliceEnd);
        assertEquals("Sub-slice fallback mismatch on trial " + trial, sliceString, sliceFallback);
      }

      int cursor = 0;
      StringBuilder rebuilt = new StringBuilder();
      for (TokenSpan span : spans) {
        assertEquals("Gap/overlap on trial " + trial, cursor, span.start());
        assertTrue(span.end() > span.start());
        cursor = span.end();
        rebuilt.append(span.text());
      }
      assertEquals(input.length(), cursor);
      assertEquals(input, rebuilt.toString());
    }
  }

  @Test
  public void reusedLexerResetsDirectArrayStateAcrossBufferTypes() {
    CompactLexer lexer = new CompactLexer();

    // 1. Long char[]-backed buffer
    String first = "export circuit alpha(): Field { return 42; }";
    lexer.start(new CharArrayCharSequence(first.toCharArray()), 0, first.length(), 0);
    assertTrue(lexer.hasDirectCharArray());
    assertEquals(first, reconstructText(lexer));

    // 2. Reuse same instance on shorter NonArrayCharSequence — must drop stale chars[]
    String second = "let \uD835\uDC1A = 1;";
    lexer.start(new NonArrayCharSequence(second), 0, second.length(), 0);
    assertFalse(lexer.hasDirectCharArray());
    assertEquals(second, reconstructText(lexer));

    // 3. Reuse on non-zero sub-slice of CharArrayCharSequence
    String padded = "ignored let beta = 7; ignored";
    int subStart = "ignored ".length();
    int subEnd = padded.length() - " ignored".length();
    lexer.start(new CharArrayCharSequence(padded.toCharArray()), subStart, subEnd, 0);
    assertTrue(lexer.hasDirectCharArray());
    assertEquals("let beta = 7;", reconstructText(lexer));

    // 4. Reuse on empty span (5, 5) and empty string
    lexer.start(padded, 5, 5, 0);
    assertNull(lexer.getTokenType());
    assertEquals(5, lexer.getTokenStart());
    assertEquals(5, lexer.getTokenEnd());

    lexer.start("", 0, 0, 0);
    assertNull(lexer.getTokenType());
    assertEquals(0, lexer.getTokenStart());
    assertEquals(0, lexer.getTokenEnd());
  }

  @Test
  public void lexesRepositoryCompactCorpusWithoutLexicalErrors() throws IOException {
    List<Path> corpus = List.of(
            Path.of("src", "main", "resources", "stdlib", "standard-library.compact"),
            Path.of("references", "type-example.compact")
    );
    CompactSyntaxHighlighter highlighter = new CompactSyntaxHighlighter();
    for (Path path : corpus) {
      assertTrue("Corpus file missing: " + path, Files.exists(path));
      String content = Files.readString(path);

      CompactLexer rawLexer = new CompactLexer();
      rawLexer.start(content, 0, content.length(), 0);
      assertCleanCorpusStream(path, "CompactLexer", rawLexer, content);

      Lexer highlightingLexer = highlighter.getHighlightingLexer();
      highlightingLexer.start(content, 0, content.length(), 0);
      assertCleanCorpusStream(path, "LayeredHighlightingLexer", highlightingLexer, content);
    }
  }

  private static void assertCleanCorpusStream(Path path, String lexerName, Lexer lexer, String content) {
    int cursor = 0;
    while (lexer.getTokenType() != null) {
      IElementType type = lexer.getTokenType();
      int start = lexer.getTokenStart();
      int end = lexer.getTokenEnd();
      assertEquals(lexerName + " span gap in " + path, cursor, start);
      assertTrue(lexerName + " non-advancing token in " + path, end > start);
      assertFalse(
              lexerName + " emitted unexpected error token " + type + " near '"
                      + content.substring(start, Math.min(content.length(), start + 24)) + "' in " + path,
              UNEXPECTED_CORPUS_TOKENS.contains(type)
      );
      cursor = end;
      lexer.advance();
    }
    assertEquals(lexerName + " did not reach EOF in " + path, content.length(), cursor);
  }

  private static String reconstructText(CompactLexer lexer) {
    StringBuilder sb = new StringBuilder();
    CharSequence seq = lexer.getBufferSequence();
    while (lexer.getTokenType() != null) {
      sb.append(seq, lexer.getTokenStart(), lexer.getTokenEnd());
      lexer.advance();
    }
    return sb.toString();
  }

  private static void assertTokens(String input, IElementType... expected) {
    List<TokenSpan> actual = lexAll(input, 0, input.length());
    assertEquals("Token count mismatch for: " + input, expected.length, actual.size());
    for (int i = 0; i < expected.length; i++) {
      assertEquals("Token mismatch at index " + i + " for: " + input, expected[i], actual.get(i).type());
    }
  }

  private static List<TokenSpan> lexAll(CharSequence input, int startOffset, int endOffset) {
    CompactLexer lexer = new CompactLexer();
    lexer.start(input, startOffset, endOffset, 0);
    List<TokenSpan> spans = new ArrayList<>();
    int steps = 0;
    int maxSteps = Math.max(1, endOffset - startOffset + 1);
    while (lexer.getTokenType() != null) {
      assertEquals(0, lexer.getState());
      int start = lexer.getTokenStart();
      int end = lexer.getTokenEnd();
      assertTrue(end > start);
      spans.add(new TokenSpan(lexer.getTokenType(), start, end, input.subSequence(start, end).toString()));
      lexer.advance();
      assertTrue(++steps <= maxSteps);
    }
    assertEquals(endOffset, lexer.getTokenStart());
    assertEquals(endOffset, lexer.getTokenEnd());
    return spans;
  }

  private record NonArrayCharSequence(String delegate) implements CharSequence {
    @Override
    public int length() {
      return delegate.length();
    }

    @Override
    public char charAt(int index) {
      return delegate.charAt(index);
    }

    @Override
    public @NotNull CharSequence subSequence(int start, int end) {
      return delegate.subSequence(start, end);
    }
  }
}
