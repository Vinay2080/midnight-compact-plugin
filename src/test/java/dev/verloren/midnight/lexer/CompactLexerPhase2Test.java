package dev.verloren.midnight.lexer;

import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.intellij.util.text.CharArrayCharSequence;
import org.jetbrains.annotations.NotNull;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Concrete regression and equivalence tests for Phase 2 lexer optimizations:
 * {@link com.intellij.util.text.CharArrayUtil#fromSequenceWithoutCopying(CharSequence)} fast-path,
 * sub-slice safety, and SRP scanner delegates ({@link CompactNumberScanner},
 * {@link CompactTriviaScanner}, {@link CompactOperatorScanner}).
 */
public class CompactLexerPhase2Test {

  private record TokenSpan(IElementType type, int start, int end, String text) {
  }

  @Test
  public void charArrayFastPathEngagesAndMatchesStringOnSubSlices() {
    String full = """
            ignored_prefix
            pragma language_version >= 0.20.0;
            /* comment */
            export circuit transfer(amount: Uint<64>): Field {
              for (const i of 0..10) {
                const a = 0x1aF + 0b101 - 0o77;
                const s = "ok\\"line";
              }
              return amount as Field;
            }
            ignored_suffix
            """;
    int start = "ignored_prefix\n".length();
    int end = full.length() - "\nignored_suffix\n".length();

    List<TokenSpan> expected = lexAll(full, start, end, false);
    List<TokenSpan> fromIjArraySeq = lexAll(new CharArrayCharSequence(full.toCharArray()), start, end, true);
    List<TokenSpan> fromSubArraySeq = lexAll(
            new CharArrayCharSequence(full.toCharArray(), start, end),
            0,
            end - start,
            null
    );
    List<TokenSpan> fromNonArraySeq = lexAll(new NonArrayCharSequence(full), start, end, false);

    assertEquals(expected, fromIjArraySeq);
    assertEquals(shiftOffsets(expected, -start), fromSubArraySeq);
    assertEquals(expected, fromNonArraySeq);
  }

  @Test
  public void numberAndVersionScannerHandlesEofAndRangeBoundaries() {
    assertTypes("0", CompactTokenTypes.DECIMAL_LITERAL);
    assertTypes("0.", CompactTokenTypes.INVALID_VERSION);
    assertTypes("1.", CompactTokenTypes.INVALID_VERSION);
    assertTypes("1.2.", CompactTokenTypes.INVALID_VERSION);
    assertTypes("0..10", CompactTokenTypes.DECIMAL_LITERAL, CompactTokenTypes.RANGE, CompactTokenTypes.DECIMAL_LITERAL);
    assertTypes("1.2..10", CompactTokenTypes.VERSION_LITERAL, CompactTokenTypes.RANGE, CompactTokenTypes.DECIMAL_LITERAL);
    assertTypes("0x", CompactTokenTypes.HEX_LITERAL);
    assertTypes("0b", CompactTokenTypes.BINARY_LITERAL);
    assertTypes("0o", CompactTokenTypes.OCTAL_LITERAL);
    assertTypes("0xG", CompactTokenTypes.HEX_LITERAL, CompactTokenTypes.IDENTIFIER);
    assertTypes("0b2", CompactTokenTypes.BINARY_LITERAL, CompactTokenTypes.DECIMAL_LITERAL);
    assertTypes("0o8", CompactTokenTypes.OCTAL_LITERAL, CompactTokenTypes.DECIMAL_LITERAL);
    assertTypes("123abc", CompactTokenTypes.INVALID_VERSION);
  }

  @Test
  public void triviaScannerHandlesStringsCommentsAndEofEdges() {
    assertTypes("/", CompactTokenTypes.SLASH);
    assertTypes("//", CompactTokenTypes.LINE_COMMENT);
    assertTypes("// hi\r\n", CompactTokenTypes.LINE_COMMENT, TokenType.WHITE_SPACE);
    assertTypes("/**/", CompactTokenTypes.BLOCK_COMMENT);
    assertTypes("/* / * */", CompactTokenTypes.BLOCK_COMMENT);
    assertTypes("/*", CompactTokenTypes.UNTERMINATED_BLOCK_COMMENT);
    assertTypes("/* /* */", CompactTokenTypes.UNTERMINATED_BLOCK_COMMENT, CompactTokenTypes.BLOCK_COMMENT);
    assertTypes("\"\"", CompactTokenTypes.STRING_LITERAL);
    assertTypes("''", CompactTokenTypes.STRING_LITERAL);
    assertTypes("\"a\\\\\"", CompactTokenTypes.STRING_LITERAL);
    assertTypes("\"a\\", CompactTokenTypes.UNTERMINATED_STRING);
    assertTypes("\"a\nb\"", CompactTokenTypes.UNTERMINATED_STRING, TokenType.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER, CompactTokenTypes.UNTERMINATED_STRING);
    assertTypes("\"a\rb\"", CompactTokenTypes.UNTERMINATED_STRING, TokenType.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER, CompactTokenTypes.UNTERMINATED_STRING);
  }

  @Test
  public void operatorScannerHandlesAllSingleMultiCharAndEofTokens() {
    assertTypes("> >= < <= ! != & && | || + += - -= = == => . .. ... ....",
            CompactTokenTypes.GT, TokenType.WHITE_SPACE, CompactTokenTypes.GTE, TokenType.WHITE_SPACE,
            CompactTokenTypes.LT, TokenType.WHITE_SPACE, CompactTokenTypes.LTE, TokenType.WHITE_SPACE,
            CompactTokenTypes.NOT, TokenType.WHITE_SPACE, CompactTokenTypes.NEQ, TokenType.WHITE_SPACE,
            TokenType.BAD_CHARACTER, TokenType.WHITE_SPACE, CompactTokenTypes.ANDAND, TokenType.WHITE_SPACE,
            TokenType.BAD_CHARACTER, TokenType.WHITE_SPACE, CompactTokenTypes.OROR, TokenType.WHITE_SPACE,
            CompactTokenTypes.PLUS, TokenType.WHITE_SPACE, CompactTokenTypes.PLUS_ASSIGN, TokenType.WHITE_SPACE,
            CompactTokenTypes.MINUS, TokenType.WHITE_SPACE, CompactTokenTypes.MINUS_ASSIGN, TokenType.WHITE_SPACE,
            CompactTokenTypes.ASSIGN, TokenType.WHITE_SPACE, CompactTokenTypes.EQEQ, TokenType.WHITE_SPACE,
            CompactTokenTypes.ARROW, TokenType.WHITE_SPACE,
            CompactTokenTypes.DOT, TokenType.WHITE_SPACE,
            CompactTokenTypes.RANGE, TokenType.WHITE_SPACE,
            CompactTokenTypes.SPREAD, TokenType.WHITE_SPACE,
            CompactTokenTypes.SPREAD, CompactTokenTypes.DOT);

    assertTypes(">", CompactTokenTypes.GT);
    assertTypes("<", CompactTokenTypes.LT);
    assertTypes("!", CompactTokenTypes.NOT);
    assertTypes("&", TokenType.BAD_CHARACTER);
    assertTypes("|", TokenType.BAD_CHARACTER);
    assertTypes("+", CompactTokenTypes.PLUS);
    assertTypes("-", CompactTokenTypes.MINUS);
    assertTypes("=", CompactTokenTypes.ASSIGN);
    assertTypes(".", CompactTokenTypes.DOT);
    assertTypes("..", CompactTokenTypes.RANGE);
  }

  @Test
  public void fuzzInputsMaintainContiguousForwardProgressAndArrayParity() {
    String[] fragments = {
            "circuit", "Field", "Uint", "0", "0x", "0b1", "0o7", "1.2", "..", "...", ".",
            "=", "==", "=>", "!", "!=", "&", "&&", "|", "||", "/", "//", "/*", "*/",
            "\"", "'", "\\", "\n", "\r", " ", "\t", "@", "~", "#", ";", "<", ">", "α"
    };
    Random random = new Random(20261207L);

    for (int trial = 0; trial < 400; trial++) {
      StringBuilder sb = new StringBuilder();
      int count = 5 + random.nextInt(30);
      for (int j = 0; j < count; j++) {
        sb.append(fragments[random.nextInt(fragments.length)]);
      }
      String input = sb.toString();
      List<TokenSpan> fromString = lexAll(input, 0, input.length(), null);
      List<TokenSpan> fromArray = lexAll(new CharArrayCharSequence(input.toCharArray()), 0, input.length(), true);
      List<TokenSpan> fromFallback = lexAll(new NonArrayCharSequence(input), 0, input.length(), false);
      assertEquals("Array mismatch on fuzz trial " + trial, fromString, fromArray);
      assertEquals("Fallback mismatch on fuzz trial " + trial, fromString, fromFallback);

      StringBuilder reconstructed = new StringBuilder();
      int cursor = 0;
      for (TokenSpan span : fromString) {
        assertEquals(cursor, span.start());
        assertTrue(span.end() > span.start());
        cursor = span.end();
        reconstructed.append(span.text());
      }
      assertEquals(input.length(), cursor);
      assertEquals(input, reconstructed.toString());
    }
  }

  private static void assertTypes(String input, IElementType... expected) {
    List<TokenSpan> actual = lexAll(input, 0, input.length(), null);
    assertEquals("Token count mismatch for: " + input, expected.length, actual.size());
    for (int i = 0; i < expected.length; i++) {
      assertEquals("Token mismatch at index " + i + " for: " + input, expected[i], actual.get(i).type());
    }
  }

  private static List<TokenSpan> lexAll(
          CharSequence input,
          int startOffset,
          int endOffset,
          Boolean expectedDirectArray
  ) {
    CompactLexer lexer = new CompactLexer();
    lexer.start(input, startOffset, endOffset, 0);
    if (expectedDirectArray != null) {
      if (expectedDirectArray) {
        assertTrue("Expected direct char[] fast-path", lexer.hasDirectCharArray());
      } else {
        assertFalse("Expected CharSequence fallback", lexer.hasDirectCharArray());
      }
    }
    List<TokenSpan> tokens = new ArrayList<>();
    int steps = 0;
    int maxSteps = Math.max(1, endOffset - startOffset + 1);
    while (lexer.getTokenType() != null) {
      assertEquals(0, lexer.getState());
      int start = lexer.getTokenStart();
      int end = lexer.getTokenEnd();
      assertTrue("Token must strictly advance", end > start);
      tokens.add(new TokenSpan(lexer.getTokenType(), start, end, input.subSequence(start, end).toString()));
      lexer.advance();
      assertTrue("Possible infinite lexer loop", ++steps <= maxSteps);
    }
    assertEquals(endOffset, lexer.getTokenStart());
    assertEquals(endOffset, lexer.getTokenEnd());
    return tokens;
  }

  private static List<TokenSpan> shiftOffsets(List<TokenSpan> spans, int delta) {
    return spans.stream()
            .map(s -> new TokenSpan(s.type(), s.start() + delta, s.end() + delta, s.text()))
            .toList();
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
