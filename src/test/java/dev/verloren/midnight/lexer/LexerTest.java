package dev.verloren.midnight.lexer;

import com.intellij.psi.tree.IElementType;
import org.junit.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LexerTest {

  private static final Map<String, IElementType> EXPECTED_KEYWORDS = Map.ofEntries(
          Map.entry("pragma", CompactTokenTypes.PRAGMA),
          Map.entry("export", CompactTokenTypes.EXPORT),
          Map.entry("from", CompactTokenTypes.FROM),
          Map.entry("import", CompactTokenTypes.IMPORT),
          Map.entry("module", CompactTokenTypes.MODULE),
          Map.entry("prefix", CompactTokenTypes.PREFIX),
          Map.entry("assert", CompactTokenTypes.ASSERT),
          Map.entry("as", CompactTokenTypes.AS),
          Map.entry("circuit", CompactTokenTypes.CIRCUIT),
          Map.entry("const", CompactTokenTypes.CONST),
          Map.entry("constructor", CompactTokenTypes.CONSTRUCTOR),
          Map.entry("contract", CompactTokenTypes.CONTRACT),
          Map.entry("default", CompactTokenTypes.DEFAULT),
          Map.entry("disclose", CompactTokenTypes.DISCLOSE),
          Map.entry("else", CompactTokenTypes.ELSE),
          Map.entry("enum", CompactTokenTypes.ENUM),
          Map.entry("fold", CompactTokenTypes.FOLD),
          Map.entry("for", CompactTokenTypes.FOR),
          Map.entry("if", CompactTokenTypes.IF),
          Map.entry("implements", CompactTokenTypes.IMPLEMENTS),
          Map.entry("include", CompactTokenTypes.INCLUDE),
          Map.entry("ledger", CompactTokenTypes.LEDGER),
          Map.entry("map", CompactTokenTypes.MAP),
          Map.entry("new", CompactTokenTypes.NEW),
          Map.entry("of", CompactTokenTypes.OF),
          Map.entry("pad", CompactTokenTypes.PAD),
          Map.entry("pure", CompactTokenTypes.PURE),
          Map.entry("return", CompactTokenTypes.RETURN),
          Map.entry("sealed", CompactTokenTypes.SEALED),
          Map.entry("slice", CompactTokenTypes.SLICE),
          Map.entry("struct", CompactTokenTypes.STRUCT),
          Map.entry("type", CompactTokenTypes.TYPE),
          Map.entry("witness", CompactTokenTypes.WITNESS),
          Map.entry("emit", CompactTokenTypes.EMIT),
          Map.entry("external", CompactTokenTypes.EXTERNAL),
          Map.entry("let", CompactTokenTypes.LET),
          Map.entry("true", CompactTokenTypes.TRUE),
          Map.entry("false", CompactTokenTypes.FALSE)
  );

  private static final Map<String, IElementType> EXPECTED_BUILTIN_TYPES = Map.ofEntries(
          Map.entry("Boolean", CompactTokenTypes.BOOLEAN_TYPE),
          Map.entry("Bytes", CompactTokenTypes.BYTES_TYPE),
          Map.entry("Field", CompactTokenTypes.FIELD_TYPE),
          Map.entry("Opaque", CompactTokenTypes.OPAQUE_TYPE),
          Map.entry("Uint", CompactTokenTypes.UINT_TYPE),
          Map.entry("Vector", CompactTokenTypes.VECTOR_TYPE),
          Map.entry("JubjubScalar", CompactTokenTypes.JUBJUB_SCALAR_TYPE),
          Map.entry("Secp256k1Base", CompactTokenTypes.SECP256K1_BASE_TYPE),
          Map.entry("Secp256k1Scalar", CompactTokenTypes.SECP256K1_SCALAR_TYPE)
  );

  @Test
  public void lexesNotEqualOperator() {
    assertTokens("!=", CompactTokenTypes.NEQ);
    assertTokens("a != b",
            CompactTokenTypes.IDENTIFIER,
            CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.NEQ,
            CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER);
  }

  private static void assertTokens(String text, IElementType... expectedTypes) {
    CompactLexer lexer = new CompactLexer();
    lexer.start(text, 0, text.length(), 0);

    for (IElementType expectedType : expectedTypes) {
      assertEquals("Mismatch in token stream for input: " + text, expectedType, lexer.getTokenType());
      lexer.advance();
    }
    assertNull(lexer.getTokenType());
  }

  @Test
  public void lexesRangeExpressions() {
    assertTokens("1..10",
            CompactTokenTypes.DECIMAL_LITERAL,
            CompactTokenTypes.RANGE,
            CompactTokenTypes.DECIMAL_LITERAL);
  }

  @Test
  public void lexesHashPunctuation() {
    assertTokens("#N", CompactTokenTypes.HASH, CompactTokenTypes.IDENTIFIER);
  }

  @Test
  public void lexesImplementsAndExternalKeywords() {
    assertTokens("implements", CompactTokenTypes.IMPLEMENTS);
    assertTokens("external", CompactTokenTypes.EXTERNAL);
  }

  @Test
  public void lexesSingleAndDoubleQuotedStrings() {
    assertTokens("'hello'", CompactTokenTypes.STRING_LITERAL);
    assertTokens("\"world\"", CompactTokenTypes.STRING_LITERAL);
  }

  @Test
  public void lexesNumericPrefixes() {
    assertTokens("0o755", CompactTokenTypes.OCTAL_LITERAL);
    assertTokens("0x1AF", CompactTokenTypes.HEX_LITERAL);
    assertTokens("0b1010", CompactTokenTypes.BINARY_LITERAL);
  }

  @Test
  public void lexesIdentifiersWithDollar() {
    assertTokens("$foo", CompactTokenTypes.IDENTIFIER);
  }

  @Test
  public void lexesSlashOperator() {
    assertTokens("/", CompactTokenTypes.SLASH);
  }

  @Test
  public void lexesStringEscapesAndUnclosedString() {
    assertTokens("\"hello \\\"world\\\"\"", CompactTokenTypes.STRING_LITERAL);
    assertTokens("\"line1\\nline2\"", CompactTokenTypes.STRING_LITERAL);
    assertTokens("\"unclosed", CompactTokenTypes.UNTERMINATED_STRING);
  }

  @Test
  public void lexesNumericBoundaries() {
    assertTokens("0x0", CompactTokenTypes.HEX_LITERAL);
    assertTokens("0b0", CompactTokenTypes.BINARY_LITERAL);
    assertTokens("0o0", CompactTokenTypes.OCTAL_LITERAL);
    assertTokens("12345678901234567890", CompactTokenTypes.DECIMAL_LITERAL);
  }

  @Test
  public void lexesOperatorDisambiguation() {
    assertTokens(". .. ...",
            CompactTokenTypes.DOT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.RANGE, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.SPREAD);
    assertTokens("= == =>",
            CompactTokenTypes.ASSIGN, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.EQEQ, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.ARROW);
    assertTokens("< <= > >=",
            CompactTokenTypes.LT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.LTE, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.GT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.GTE);
  }

  @Test
  public void lexesKeywordsAndIdentifiers() {
    assertTokens("let const circuit struct enum contract witness",
            CompactTokenTypes.LET, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.CONST, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.CIRCUIT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.STRUCT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.ENUM, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.CONTRACT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.WITNESS);
  }

  @Test
  public void lexesUnrecognizedCharactersWithoutSwallowingNextToken() {
    assertTokens("@a", CompactTokenTypes.BAD_CHARACTER, CompactTokenTypes.IDENTIFIER);
    assertTokens("~1", CompactTokenTypes.BAD_CHARACTER, CompactTokenTypes.DECIMAL_LITERAL);
    assertTokens("`foo`", CompactTokenTypes.BAD_CHARACTER, CompactTokenTypes.IDENTIFIER, CompactTokenTypes.BAD_CHARACTER);
  }

  @Test
  public void lexesCustomStructTypesAndGenericsMirror() {
    assertTokens("struct Pair<A, B> { a: A, b: B }",
            CompactTokenTypes.STRUCT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER,
            CompactTokenTypes.LT,
            CompactTokenTypes.IDENTIFIER, CompactTokenTypes.COMMA, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER,
            CompactTokenTypes.GT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.LBRACE, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER, CompactTokenTypes.COLON, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER, CompactTokenTypes.COMMA, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER, CompactTokenTypes.COLON, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.RBRACE);
  }

  @Test
  public void lexesAllKeywordsInSyncWithTokenSets() {
    assertEquals(
            Set.of(CompactTokenSets.KEYWORDS.getTypes()),
            new HashSet<>(EXPECTED_KEYWORDS.values())
    );
    for (Map.Entry<String, IElementType> entry : EXPECTED_KEYWORDS.entrySet()) {
      assertTokens(entry.getKey(), entry.getValue());
    }
  }

  @Test
  public void lexesAllBuiltinTypesInSyncWithTokenSets() {
    assertEquals(
            Set.of(CompactTokenSets.BUILTIN_TYPES.getTypes()),
            new HashSet<>(EXPECTED_BUILTIN_TYPES.values())
    );
    for (Map.Entry<String, IElementType> entry : EXPECTED_BUILTIN_TYPES.entrySet()) {
      assertTokens(entry.getKey(), entry.getValue());
    }
  }

  @Test
  public void lexesNearMissAndBoundaryIdentifiersAsIdentifiers() {
    String[] identifiers = {
            "a", "i", "x", "T", "_", "$", "_as", "$if",
            "as1", "circuits", "constructorName", "constructors", "forall", "trueish",
            "Uint8", "Fields", "Secp256k1", "Secp256k1Scalars",
            "AS", "Circuit", "FIELD", "boolean", "uint", "vector", "secp256k1Scalar",
            "bar", "go", "let_x", "zoo", "Alpha", "Result"
    };
    for (String identifier : identifiers) {
      assertTokens(identifier, CompactTokenTypes.IDENTIFIER);
    }
  }

  @Test
  public void lexesSubSliceWithNonZeroStartOffset() {
    String full = "ignored circuit Foo<Uint<8>> ignored";
    int start = "ignored ".length();
    int end = full.length() - " ignored".length();
    CompactLexer lexer = new CompactLexer();
    lexer.start(full, start, end, 0);

    IElementType[] expected = {
            CompactTokenTypes.CIRCUIT, CompactTokenTypes.WHITE_SPACE,
            CompactTokenTypes.IDENTIFIER, CompactTokenTypes.LT,
            CompactTokenTypes.UINT_TYPE, CompactTokenTypes.LT,
            CompactTokenTypes.DECIMAL_LITERAL, CompactTokenTypes.GT, CompactTokenTypes.GT
    };
    int cursor = start;
    for (IElementType type : expected) {
      assertEquals(type, lexer.getTokenType());
      assertEquals(cursor, lexer.getTokenStart());
      assertTrue(lexer.getTokenEnd() > lexer.getTokenStart());
      cursor = lexer.getTokenEnd();
      lexer.advance();
    }
    assertEquals(end, cursor);
    assertNull(lexer.getTokenType());
  }

  @Test
  public void maintainsContiguousSpansAndStatelessness() {
    String contract = """
            pragma language_version >= 0.16.0;
            // line comment
            struct Pair<A, B> { first: A, second: B }
            export circuit check(x: Uint<8>, flag: Boolean): Field {
              let res = disclose(x as Field) + 0x0a;
              return res;
            }
            """;
    CompactLexer lexer = new CompactLexer();
    lexer.start(contract, 0, contract.length(), 0);
    int expectedStart = 0;
    while (lexer.getTokenType() != null) {
      assertEquals(0, lexer.getState());
      assertEquals(expectedStart, lexer.getTokenStart());
      assertTrue("Token must advance strictly", lexer.getTokenEnd() > lexer.getTokenStart());
      expectedStart = lexer.getTokenEnd();
      lexer.advance();
    }
    assertEquals(contract.length(), expectedStart);
  }
}
