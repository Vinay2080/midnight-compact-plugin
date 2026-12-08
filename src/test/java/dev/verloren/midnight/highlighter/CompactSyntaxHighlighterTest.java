package dev.verloren.midnight.highlighter;

import com.intellij.lexer.Lexer;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.editor.ex.EditorEx;
import com.intellij.openapi.editor.highlighter.HighlighterIterator;
import com.intellij.psi.tree.IElementType;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.util.text.CharArrayCharSequence;
import dev.verloren.midnight.CompactFileType;
import dev.verloren.midnight.lexer.CompactLexer;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Unit and platform integration tests for CompactSyntaxHighlighter token attribute mapping,
 * Tier-1 layered escape highlighting, and live Document/EditorEx incremental re-lexing.
 */
public class CompactSyntaxHighlighterTest extends BasePlatformTestCase {

  private record HighlightToken(String text, TextAttributesKey key) {
  }

  private record TokenSpan(IElementType type, int start, int end) {
  }

  public void testSyntaxHighlighterLexicalTokens() {
    CompactSyntaxHighlighter highlighter = new CompactSyntaxHighlighter();

    // Operators
    assertEquals(CompactHighlighterColors.OPERATOR, highlighter.getTokenHighlights(CompactTokenTypes.ASSIGN)[0]);
    assertEquals(CompactHighlighterColors.OPERATOR, highlighter.getTokenHighlights(CompactTokenTypes.EQEQ)[0]);
    assertEquals(CompactHighlighterColors.OPERATOR, highlighter.getTokenHighlights(CompactTokenTypes.NOT)[0]);
    assertEquals(CompactHighlighterColors.OPERATOR, highlighter.getTokenHighlights(CompactTokenTypes.GTE)[0]);
    assertEquals(CompactHighlighterColors.OPERATOR, highlighter.getTokenHighlights(CompactTokenTypes.LT)[0]);
    assertEquals(CompactHighlighterColors.OPERATOR, highlighter.getTokenHighlights(CompactTokenTypes.GT)[0]);

    // Numerics
    assertEquals(CompactHighlighterColors.NUMBER, highlighter.getTokenHighlights(CompactTokenTypes.DECIMAL_LITERAL)[0]);
    assertEquals(CompactHighlighterColors.NUMBER, highlighter.getTokenHighlights(CompactTokenTypes.HEX_LITERAL)[0]);
    assertEquals(CompactHighlighterColors.NUMBER, highlighter.getTokenHighlights(CompactTokenTypes.BINARY_LITERAL)[0]);
    assertEquals(CompactHighlighterColors.NUMBER, highlighter.getTokenHighlights(CompactTokenTypes.OCTAL_LITERAL)[0]);

    // Modifiers
    assertEquals(CompactHighlighterColors.MODIFIER, highlighter.getTokenHighlights(CompactTokenTypes.EXPORT)[0]);
    assertEquals(CompactHighlighterColors.MODIFIER, highlighter.getTokenHighlights(CompactTokenTypes.SEALED)[0]);
    assertEquals(CompactHighlighterColors.MODIFIER, highlighter.getTokenHighlights(CompactTokenTypes.PURE)[0]);

    // Keywords & Pragma
    assertEquals(CompactHighlighterColors.KEYWORD, highlighter.getTokenHighlights(CompactTokenTypes.CIRCUIT)[0]);
    assertEquals(CompactHighlighterColors.KEYWORD, highlighter.getTokenHighlights(CompactTokenTypes.LEDGER)[0]);
    assertEquals(CompactHighlighterColors.KEYWORD, highlighter.getTokenHighlights(CompactTokenTypes.LET)[0]);
    assertEquals(CompactHighlighterColors.PRAGMA, highlighter.getTokenHighlights(CompactTokenTypes.PRAGMA)[0]);

    // Lexical errors
    assertEquals(CompactHighlighterColors.BAD_CHARACTER, highlighter.getTokenHighlights(CompactTokenTypes.INVALID_VERSION)[0]);
    assertEquals(CompactHighlighterColors.BAD_CHARACTER, highlighter.getTokenHighlights(CompactTokenTypes.UNTERMINATED_STRING)[0]);
  }

  public void testTier1LayeredLexerHighlightsValidAndInvalidStringEscapes() {
    String literal = "\"ok\\n\\v\\f\\b\\x41\\u0041\\u{1F600}\\q\\x1\\u12\\u{}\"";
    CompactSyntaxHighlighter highlighter = new CompactSyntaxHighlighter();
    Lexer lexer = highlighter.getHighlightingLexer();
    lexer.start(literal);

    List<HighlightToken> tokens = new ArrayList<>();
    while (lexer.getTokenType() != null) {
      TextAttributesKey[] keys = highlighter.getTokenHighlights(lexer.getTokenType());
      TextAttributesKey key = keys.length > 0 ? keys[0] : null;
      tokens.add(new HighlightToken(literal.substring(lexer.getTokenStart(), lexer.getTokenEnd()), key));
      lexer.advance();
    }

    assertEquals(List.of(
            new HighlightToken("\"ok", CompactHighlighterColors.STRING),
            new HighlightToken("\\n", CompactHighlighterColors.VALID_STRING_ESCAPE),
            new HighlightToken("\\v", CompactHighlighterColors.VALID_STRING_ESCAPE),
            new HighlightToken("\\f", CompactHighlighterColors.VALID_STRING_ESCAPE),
            new HighlightToken("\\b", CompactHighlighterColors.VALID_STRING_ESCAPE),
            new HighlightToken("\\x41", CompactHighlighterColors.VALID_STRING_ESCAPE),
            new HighlightToken("\\u0041", CompactHighlighterColors.VALID_STRING_ESCAPE),
            new HighlightToken("\\u{1F600}", CompactHighlighterColors.VALID_STRING_ESCAPE),
            new HighlightToken("\\q", CompactHighlighterColors.INVALID_STRING_ESCAPE),
            new HighlightToken("\\x", CompactHighlighterColors.INVALID_STRING_ESCAPE),
            new HighlightToken("1", CompactHighlighterColors.STRING),
            new HighlightToken("\\u", CompactHighlighterColors.INVALID_STRING_ESCAPE),
            new HighlightToken("12", CompactHighlighterColors.STRING),
            new HighlightToken("\\u{}", CompactHighlighterColors.INVALID_STRING_ESCAPE),
            new HighlightToken("\"", CompactHighlighterColors.STRING)
    ), tokens);

    // Underlying parser lexer must remain unlayered (single STRING_LITERAL token)
    CompactLexer rawLexer = new CompactLexer();
    rawLexer.start(literal);
    IElementType rawType = rawLexer.getTokenType();
    assertEquals(CompactTokenTypes.STRING_LITERAL, rawType);
    rawLexer.advance();
    assertNull(rawLexer.getTokenType());
  }

  public void testIncrementalEditorHighlighterMatchesFullLexAcrossEdits() {
    String initial = """
            pragma language_version >= 0.27.0;
            export circuit transfer(amount: Uint<64>): Field {
              const msg = "ok";
              const \uD835\uDC1A = amount;
              return \uD835\uDC1A;
            }
            """;
    myFixture.configureByText(CompactFileType.INSTANCE, initial);
    EditorEx editor = (EditorEx) myFixture.getEditor();
    Document document = editor.getDocument();
    CompactSyntaxHighlighter highlighter = new CompactSyntaxHighlighter();
    assertEditorHighlighterMatchesFullLex(editor, document, highlighter);

    // 1. Insert string escape inside literal (exercises LayeredLexer + Document rope buffer)
    int msgOffset = document.getText().indexOf("ok") + 2;
    applyEdit(document, msgOffset, msgOffset, "\\n\\q");
    assertEditorHighlighterMatchesFullLex(editor, document, highlighter);

    // 2. Extend version literal to invalid 4th segment '.4' and then revert
    int verEnd = document.getText().indexOf("0.27.0") + "0.27.0".length();
    applyEdit(document, verEnd, verEnd, ".4");
    assertEditorHighlighterMatchesFullLex(editor, document, highlighter);
    applyEdit(document, verEnd, verEnd + 2, "");
    assertEditorHighlighterMatchesFullLex(editor, document, highlighter);

    // 3. Insert an unclosed block comment opener mid-file, then close it
    int circuitOffset = document.getText().indexOf("const msg");
    applyEdit(document, circuitOffset, circuitOffset, "/* ");
    assertEditorHighlighterMatchesFullLex(editor, document, highlighter);
    int returnOffset = document.getText().indexOf("return");
    applyEdit(document, returnOffset, returnOffset, "*/ ");
    assertEditorHighlighterMatchesFullLex(editor, document, highlighter);
  }

  public void testTier1EscapeLexerFuzzAndSurrogateSafety() {
    String surrogateLiteral = "\"\\\uD835\uDC1Az\"";
    CompactSyntaxHighlighter highlighter = new CompactSyntaxHighlighter();
    Lexer layered = highlighter.getHighlightingLexer();
    layered.start(surrogateLiteral);
    List<TokenSpan> surrogateSpans = drainTokens(layered, surrogateLiteral.length(), false);
    assertEquals(List.of(
            new TokenSpan(CompactTokenTypes.STRING_LITERAL, 0, 1),
            new TokenSpan(CompactStringEscapeLexer.INVALID_ESCAPE, 1, 4),
            new TokenSpan(CompactTokenTypes.STRING_LITERAL, 4, 6)
    ), surrogateSpans);

    String[] fragments = {
            "a", "\\n", "\\r", "\\t", "\\b", "\\f", "\\v", "\\0", "\\\\", "\\\"", "\\'",
            "\\x41", "\\x", "\\u0041", "\\u12", "\\u{1F600}", "\\u{}", "\\q",
            "\\\uD835\uDC1A", "\\\uD835", "\uD835\uDC1A", "\\\n", "\\\r\n", "\\"
    };
    Random random = new Random(202612081L);
    for (int trial = 0; trial < 250; trial++) {
      StringBuilder inner = new StringBuilder();
      int count = 2 + random.nextInt(16);
      for (int i = 0; i < count; i++) {
        inner.append(fragments[random.nextInt(fragments.length)]);
      }
      String literal = "\"" + inner.toString().replace("\\\"", "\\\\\"") + "\"";
      if (literal.endsWith("\\\"")) {
        literal = literal.substring(0, literal.length() - 2) + "\\\\\"";
      }
      // Exercise directly through CompactStringEscapeLexer as well as LayeredLexer
      CompactStringEscapeLexer escapeLexer = new CompactStringEscapeLexer();
      escapeLexer.start(literal, 0, literal.length(), 0);
      List<TokenSpan> fromString = drainTokens(escapeLexer, literal.length(), true);
      escapeLexer.start(new CharArrayCharSequence(literal.toCharArray()), 0, literal.length(), 0);
      List<TokenSpan> fromArray = drainTokens(escapeLexer, literal.length(), true);
      escapeLexer.start(new NonArrayCharSequence(literal), 0, literal.length(), 0);
      List<TokenSpan> fromFallback = drainTokens(escapeLexer, literal.length(), true);
      assertEquals("Escape lexer array mismatch on trial " + trial, fromString, fromArray);
      assertEquals("Escape lexer fallback mismatch on trial " + trial, fromString, fromFallback);

      layered.start(literal, 0, literal.length(), 0);
      drainTokens(layered, literal.length(), false);
    }
  }

  private void applyEdit(Document document, int start, int end, String replacement) {
    WriteCommandAction.runWriteCommandAction(getProject(), () ->
            document.replaceString(start, end, replacement));
  }

  private static void assertEditorHighlighterMatchesFullLex(
          EditorEx editor,
          Document document,
          CompactSyntaxHighlighter highlighter
  ) {
    String text = document.getText();
    List<TokenSpan> expected = new ArrayList<>();
    Lexer fresh = highlighter.getHighlightingLexer();
    fresh.start(text, 0, text.length(), 0);
    while (fresh.getTokenType() != null) {
      expected.add(new TokenSpan(fresh.getTokenType(), fresh.getTokenStart(), fresh.getTokenEnd()));
      fresh.advance();
    }

    List<TokenSpan> actual = new ArrayList<>();
    HighlighterIterator iterator = editor.getHighlighter().createIterator(0);
    while (!iterator.atEnd()) {
      actual.add(new TokenSpan(iterator.getTokenType(), iterator.getStart(), iterator.getEnd()));
      iterator.advance();
    }
    assertEquals("EditorHighlighter spans diverged from full lex after edit", expected, actual);
  }

  private static List<TokenSpan> drainTokens(Lexer lexer, int endOffset, boolean requireZeroState) {
    List<TokenSpan> spans = new ArrayList<>();
    int cursor = 0;
    int steps = 0;
    int maxSteps = Math.max(1, endOffset + 1);
    while (lexer.getTokenType() != null) {
      if (requireZeroState) {
        assertEquals(0, lexer.getState());
      }
      int start = lexer.getTokenStart();
      int end = lexer.getTokenEnd();
      assertEquals("Gap or overlap in token stream", cursor, start);
      assertTrue("Token must advance strictly", end > start);
      spans.add(new TokenSpan(lexer.getTokenType(), start, end));
      cursor = end;
      lexer.advance();
      assertTrue("Possible infinite lexer loop", ++steps <= maxSteps);
    }
    assertEquals(endOffset, cursor);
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
