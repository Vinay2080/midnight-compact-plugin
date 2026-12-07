package dev.verloren.midnight.highlighter;

import com.intellij.lexer.Lexer;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.psi.tree.IElementType;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import dev.verloren.midnight.lexer.CompactLexer;
import dev.verloren.midnight.lexer.CompactTokenTypes;

import java.util.ArrayList;
import java.util.List;

/**
 * Unit tests for CompactSyntaxHighlighter token attribute mapping and Tier-1 layered escape highlighting.
 */
public class CompactSyntaxHighlighterTest extends BasePlatformTestCase {

  private record HighlightToken(String text, TextAttributesKey key) {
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
}
