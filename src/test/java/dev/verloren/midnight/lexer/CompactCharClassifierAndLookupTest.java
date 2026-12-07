package dev.verloren.midnight.lexer;

import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;
import org.junit.Test;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Concrete regression, equivalence, and allocation tests for Phase 1 lexer optimizations:
 * {@link CompactCharClassifier} and {@link CompactKeywordLookup} (Phase B).
 */
public class CompactCharClassifierAndLookupTest {

  private static final Map<String, IElementType> KEYWORDS = Map.ofEntries(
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

  private static final Map<String, IElementType> BUILTIN_TYPES = Map.ofEntries(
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

  private record TokenSpan(IElementType type, int start, int end) {
  }

  @Test
  public void classifierMatchesJdkPredicatesAcrossAllUtf16CodeUnits() {
    for (int codeUnit = 0; codeUnit <= Character.MAX_VALUE; codeUnit++) {
      char ch = (char) codeUnit;
      assertEquals("isWhitespace mismatch at U+" + Integer.toHexString(codeUnit),
              Character.isWhitespace(ch), CompactCharClassifier.isWhitespace(ch));
      boolean expectedStart = Character.isLetter(ch)
              || Character.getType(ch) == Character.LETTER_NUMBER
              || ch == '_' || ch == '$';
      assertEquals("isIdentifierStart mismatch at U+" + Integer.toHexString(codeUnit),
              expectedStart, CompactCharClassifier.isIdentifierStart(ch));
      int type = Character.getType(ch);
      boolean expectedPart = expectedStart || Character.isDigit(ch)
              || type == Character.NON_SPACING_MARK
              || type == Character.COMBINING_SPACING_MARK
              || type == Character.CONNECTOR_PUNCTUATION;
      assertEquals("isIdentifierPart mismatch at U+" + Integer.toHexString(codeUnit),
              expectedPart, CompactCharClassifier.isIdentifierPart(ch));
      boolean asciiDigit = ch >= '0' && ch <= '9';
      assertEquals("isDigit mismatch at U+" + Integer.toHexString(codeUnit),
              asciiDigit, CompactCharClassifier.isDigit(ch));
      boolean expectedHex = asciiDigit || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
      assertEquals("isHexDigit mismatch at U+" + Integer.toHexString(codeUnit),
              expectedHex, CompactCharClassifier.isHexDigit(ch));
      assertEquals("isAsciiDigit mismatch at U+" + Integer.toHexString(codeUnit),
              asciiDigit, CompactCharClassifier.isAsciiDigit(ch));
    }
  }

  @Test
  public void asciiDigitRejectsBoundaryAndUnicodeDigits() {
    assertTrue(CompactCharClassifier.isAsciiDigit('0'));
    assertTrue(CompactCharClassifier.isAsciiDigit('9'));
    assertFalse(CompactCharClassifier.isAsciiDigit('/'));
    assertFalse(CompactCharClassifier.isAsciiDigit(':'));
    assertFalse(CompactCharClassifier.isAsciiDigit('٠'));
    assertFalse(CompactCharClassifier.isAsciiDigit('۰'));
    assertFalse(CompactCharClassifier.isAsciiDigit('０'));
  }

  @Test
  public void keywordLookupMatchesTokenSetsAndOracleAcrossBothPaths() {
    assertEquals(Set.of(CompactTokenSets.KEYWORDS.getTypes()), new HashSet<>(KEYWORDS.values()));
    assertEquals(Set.of(CompactTokenSets.BUILTIN_TYPES.getTypes()), new HashSet<>(BUILTIN_TYPES.values()));

    assertOracleMatches(KEYWORDS);
    assertOracleMatches(BUILTIN_TYPES);
  }

  private static void assertOracleMatches(Map<String, IElementType> oracle) {
    for (Map.Entry<String, IElementType> entry : oracle.entrySet()) {
      String word = entry.getKey();
      IElementType expected = entry.getValue();
      String padded = "___" + word + "___";
      char[] chars = padded.toCharArray();
      CharSequence seq = new NonArrayCharSequence(padded);
      int start = 3;
      int end = start + word.length();

      assertEquals(expected, CompactKeywordLookup.resolve(padded, start, end));
      assertEquals(expected, CompactKeywordLookup.resolve(seq, start, end));
      assertEquals(expected, CompactKeywordLookup.resolve(chars, padded, start, end));
    }
  }

  @Test
  public void keywordLookupRejectsAllSingleCharMutationsAndLengthNeighbors() {
    Set<String> allReserved = new HashSet<>();
    allReserved.addAll(KEYWORDS.keySet());
    allReserved.addAll(BUILTIN_TYPES.keySet());

    for (String word : allReserved) {
      if (word.length() > 1) {
        String truncated = word.substring(0, word.length() - 1);
        assertResolvesAsExpected(truncated, allReserved);
      }
      assertResolvesAsExpected(word + "x", allReserved);
      assertResolvesAsExpected("x" + word, allReserved);

      for (int i = 0; i < word.length(); i++) {
        char orig = word.charAt(i);
        for (char replacement : new char[]{'a', 'e', 'x', 'z', 'A', 'X', '_', '0'}) {
          if (replacement == orig) {
            continue;
          }
          String mutated = word.substring(0, i) + replacement + word.substring(i + 1);
          assertResolvesAsExpected(mutated, allReserved);
        }
      }
    }
  }

  private static void assertResolvesAsExpected(String candidate, Set<String> allReserved) {
    IElementType expected = KEYWORDS.getOrDefault(candidate,
            BUILTIN_TYPES.getOrDefault(candidate, CompactTokenTypes.IDENTIFIER));
    assertEquals("Mismatch for candidate: " + candidate, expected,
            CompactKeywordLookup.resolve(candidate, 0, candidate.length()));
    assertEquals("Mismatch (char[]) for candidate: " + candidate, expected,
            CompactKeywordLookup.resolve(candidate.toCharArray(), candidate, 0, candidate.length()));
    if (!allReserved.contains(candidate)) {
      assertEquals(CompactTokenTypes.IDENTIFIER, expected);
    }
  }

  @Test
  public void keywordLookupHandlesDegenerateAndSubSliceSpansSafely() {
    assertEquals(CompactTokenTypes.IDENTIFIER, CompactKeywordLookup.resolve("as", 0, 0));
    assertEquals(CompactTokenTypes.IDENTIFIER, CompactKeywordLookup.resolve("as", 2, 1));
    assertEquals(CompactTokenTypes.IDENTIFIER, CompactKeywordLookup.resolve("a", 0, 1));
    assertEquals(CompactTokenTypes.IDENTIFIER, CompactKeywordLookup.resolve("Secp256k1Scalars", 0, 16));
    assertEquals(CompactTokenTypes.IDENTIFIER, CompactKeywordLookup.resolve("abcdefghi", 0, 9));
    assertEquals(CompactTokenTypes.IDENTIFIER, CompactKeywordLookup.resolve("ABCDEFGHIJKLMN", 0, 14));
    assertEquals(CompactTokenTypes.PRAGMA, CompactKeywordLookup.resolve("xxpragmayy", 2, 8));
    assertEquals(CompactTokenTypes.PREFIX, CompactKeywordLookup.resolve("xxprefixyy", 2, 8));
  }

  @Test
  public void lexerProducesIdenticalStreamsForCharSequenceAndEveryIncrementalRestart() {
    String contract = """
            pragma language_version >= 0.20.0;
            /* block comment */
            // line comment
            import CompactStandardLibrary prefix $;
            struct Pair<A, B> { first: A, second: B }
            export circuit check(x: Uint<8>, b: Boolean, s: Secp256k1Scalar): Field {
              for (const i of 0..10) {
                const hex = 0x1aF + 0b101 - 0o77;
                const msg = "ok\\n\\"hi\\"";
              }
              let unused_reserved = αβγ + $helper;
              @
              return disclose(x as Field);
            }
            """;

    List<TokenSpan> fromString = lexAll(contract, 0, contract.length());
    List<TokenSpan> fromNonArray = lexAll(new NonArrayCharSequence(contract), 0, contract.length());
    assertEquals(fromString, fromNonArray);

    int expectedPos = 0;
    for (int i = 0; i < fromString.size(); i++) {
      TokenSpan span = fromString.get(i);
      assertEquals(expectedPos, span.start());
      assertTrue(span.end() > span.start());
      expectedPos = span.end();

      List<TokenSpan> suffix = lexAll(contract, span.start(), contract.length());
      assertEquals("Incremental restart failed at token " + i,
              fromString.subList(i, fromString.size()), suffix);
    }
    assertEquals(contract.length(), expectedPos);
  }

  @Test
  public void keywordLookupAllocatesZeroBytesOnHotPaths() {
    if (!(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean)
            || !bean.isThreadAllocatedMemorySupported()) {
      return;
    }
    bean.setThreadAllocatedMemoryEnabled(true);

    List<String> samples = new ArrayList<>();
    samples.addAll(KEYWORDS.keySet());
    samples.addAll(BUILTIN_TYPES.keySet());
    samples.addAll(List.of("x", "count", "state", "flag", "index", "prefixValue", "Secp256k1", "αβγ"));
    List<char[]> charSamples = samples.stream().map(String::toCharArray).toList();

    runLookupBatch(samples, charSamples, 2_000);

    long tid = Thread.currentThread().threadId();
    long before = bean.getThreadAllocatedBytes(tid);
    int sink = runLookupBatch(samples, charSamples, 5_000);
    long allocated = bean.getThreadAllocatedBytes(tid) - before;
    assertTrue("Sink must stay live: " + sink, sink != 0);
    assertTrue("Expected near-zero allocation across 550k lookups, got " + allocated + " bytes",
            allocated < 4_096L);
  }

  private static int runLookupBatch(List<String> samples, List<char[]> charSamples, int rounds) {
    int sink = 0;
    for (int r = 0; r < rounds; r++) {
      for (int i = 0; i < samples.size(); i++) {
        String s = samples.get(i);
        sink += CompactKeywordLookup.resolve(s, 0, s.length()).getIndex();
        sink += CompactKeywordLookup.resolve(charSamples.get(i), s, 0, s.length()).getIndex();
      }
    }
    return sink;
  }

  private static List<TokenSpan> lexAll(CharSequence input, int startOffset, int endOffset) {
    CompactLexer lexer = new CompactLexer();
    lexer.start(input, startOffset, endOffset, 0);
    List<TokenSpan> tokens = new ArrayList<>();
    while (lexer.getTokenType() != null) {
      assertEquals(0, lexer.getState());
      tokens.add(new TokenSpan(lexer.getTokenType(), lexer.getTokenStart(), lexer.getTokenEnd()));
      lexer.advance();
    }
    assertEquals(endOffset, lexer.getTokenStart());
    assertEquals(endOffset, lexer.getTokenEnd());
    return tokens;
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
      throw new AssertionError("Lexer must not allocate via CharSequence.subSequence()");
    }

    @Override
    public @NotNull String toString() {
      throw new AssertionError("Lexer must not allocate via CharSequence.toString()");
    }
  }
}
