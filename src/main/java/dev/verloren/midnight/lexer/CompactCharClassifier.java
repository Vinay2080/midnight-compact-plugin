package dev.verloren.midnight.lexer;

/**
 * Package-private ASCII bitmask classifier for {@link CompactLexer}.
 *
 * <p>Replaces repeated JDK Unicode table lookups ({@link Character#isWhitespace(char)},
 * {@link Character#isLetter(char)}, {@link Character#isLetterOrDigit(char)}, and
 * {@link Character#isDigit(char)}) in hot lexer scanning loops with a single {@code byte[128]}
 * array read for all 7-bit ASCII characters, while preserving exact {@link Character} semantics
 * for non-ASCII BMP characters ({@code ch >= 128}).</p>
 *
 * <h3>Classification Bitmask Layout</h3>
 * <pre>
 *   Bit 0 (0x01): MASK_WHITESPACE  - ASCII whitespace (' ', '\t', '\n', '\r', '\f', 0x0B, 0x1C..0x1F)
 *   Bit 1 (0x02): MASK_ID_START    - ASCII identifier start ('a'..'z', 'A'..'Z', '_', '$')
 *   Bit 2 (0x04): MASK_ID_PART     - ASCII identifier part (ID_START | '0'..'9')
 *   Bit 3 (0x08): MASK_DIGIT       - ASCII decimal digit ('0'..'9')
 *   Bit 4 (0x10): MASK_HEX_DIGIT   - ASCII hexadecimal digit ('0'..'9', 'a'..'f', 'A'..'F')
 * </pre>
 *
 * <p><b>Threading:</b> Stateless and thread-safe; {@link #ASCII_TABLE} is populated once during
 * class initialization and read without synchronization across concurrent lexer instances.</p>
 *
 * @see CompactLexer
 */
final class CompactCharClassifier {

  static final int ASCII_LIMIT = 128;

  private static final int MASK_WHITESPACE = 1;
  private static final int MASK_ID_START = 1 << 1;
  private static final int MASK_ID_PART = 1 << 2;
  private static final int MASK_DIGIT = 1 << 3;
  private static final int MASK_HEX_DIGIT = 1 << 4;

  /** Precomputed classification bitmask for all 7-bit ASCII code units {@code [0, 127]}. */
  private static final byte[] ASCII_TABLE = new byte[ASCII_LIMIT];

  static {
    for (int i = 0; i < ASCII_LIMIT; i++) {
      char ch = (char) i;
      int flags = 0;
      if (Character.isWhitespace(ch)) {
        flags |= MASK_WHITESPACE;
      }
      if (isAsciiDigit(ch)) {
        flags |= MASK_DIGIT | MASK_HEX_DIGIT | MASK_ID_PART;
      }
      if ((ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F')) {
        flags |= MASK_HEX_DIGIT;
      }
      if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || ch == '_' || ch == '$') {
        flags |= MASK_ID_START | MASK_ID_PART;
      }
      ASCII_TABLE[i] = (byte) flags;
    }
  }

  private CompactCharClassifier() {
  }

  /**
   * Returns {@code true} if {@code ch} is an ASCII decimal digit ({@code '0'..'9'}).
   *
   * @param ch the UTF-16 code unit to test
   * @return {@code true} strictly for {@code '0' <= ch <= '9'}
   */
  static boolean isAsciiDigit(char ch) {
    return ch >= '0' && ch <= '9';
  }

  /**
   * Tests whether {@code ch} is lexical whitespace, using the ASCII table for {@code ch < 128}.
   *
   * @param ch the UTF-16 code unit to test
   * @return {@code true} if {@code ch} is whitespace according to {@link Character#isWhitespace(char)}
   */
  static boolean isWhitespace(char ch) {
    return ch < ASCII_LIMIT ? (ASCII_TABLE[ch] & MASK_WHITESPACE) != 0 : Character.isWhitespace(ch);
  }

  /**
   * Tests whether a UTF-16 code unit can start a Compact identifier.
   *
   * @param ch the UTF-16 code unit to test
   * @return {@code true} if {@code ch} is a valid BMP identifier start character
   */
  static boolean isIdentifierStart(char ch) {
    return isIdentifierStart((int) ch);
  }

  /**
   * Tests whether a Unicode code point can start a Compact identifier, matching
   * {@code references/lexer.ss} ({@code Lu, Ll, Lt, Lm, Lo, Nl}, {@code '_'}, {@code '$'}).
   *
   * @param codePoint the Unicode code point to test
   * @return {@code true} if {@code codePoint} is a valid identifier start
   */
  static boolean isIdentifierStart(int codePoint) {
    if (codePoint < ASCII_LIMIT) {
      return codePoint >= 0 && (ASCII_TABLE[codePoint] & MASK_ID_START) != 0;
    }
    return Character.isLetter(codePoint) || Character.getType(codePoint) == Character.LETTER_NUMBER;
  }

  /**
   * Tests whether a UTF-16 code unit can continue a Compact identifier.
   *
   * @param ch the UTF-16 code unit to test
   * @return {@code true} if {@code ch} is a valid BMP identifier continuation character
   */
  static boolean isIdentifierPart(char ch) {
    return isIdentifierPart((int) ch);
  }

  /**
   * Tests whether a Unicode code point can continue a Compact identifier, matching
   * {@code references/lexer.ss} ({@code identifier-initial?} plus {@code Mn, Mc, Nd, Pc}).
   *
   * @param codePoint the Unicode code point to test
   * @return {@code true} if {@code codePoint} is a valid identifier continuation character
   */
  static boolean isIdentifierPart(int codePoint) {
    if (codePoint < ASCII_LIMIT) {
      return codePoint >= 0 && (ASCII_TABLE[codePoint] & MASK_ID_PART) != 0;
    }
    if (isIdentifierStart(codePoint) || Character.isDigit(codePoint)) {
      return true;
    }
    int type = Character.getType(codePoint);
    return type == Character.NON_SPACING_MARK
            || type == Character.COMBINING_SPACING_MARK
            || type == Character.CONNECTOR_PUNCTUATION;
  }

  /**
   * Tests whether {@code ch} is a decimal digit allowed in Compact integer and version literals.
   *
   * <p>Matches {@code references/lexer.ss} ({@code (#\0 - #\9)}), rejecting non-ASCII Unicode digits.</p>
   *
   * @param ch the UTF-16 code unit to test
   * @return {@code true} strictly for ASCII {@code '0'..'9'}
   */
  static boolean isDigit(char ch) {
    return isAsciiDigit(ch);
  }

  /**
   * Tests whether {@code ch} is an ASCII hexadecimal digit ({@code [0-9a-fA-F]}).
   *
   * <p>Matches {@code references/lexer.ss}, rejecting non-ASCII Unicode digits.</p>
   *
   * @param ch the UTF-16 code unit to test
   * @return {@code true} strictly for ASCII {@code [0-9a-fA-F]}
   */
  static boolean isHexDigit(char ch) {
    return ch < ASCII_LIMIT && (ASCII_TABLE[ch] & MASK_HEX_DIGIT) != 0;
  }
}
