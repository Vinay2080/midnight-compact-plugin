package dev.verloren.midnight.lexer;

import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Concrete regression and boundary tests for Phase 3 lexer parity:
 * strict ASCII numeric/hex digits, UAX #31 and surrogate-pair identifiers,
 * split/unpaired surrogate safety, and 3-component SemVer version boundaries.
 */
public class CompactLexerPhase3Test {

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
}
