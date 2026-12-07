package dev.verloren.midnight.lexer;

import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Package-private zero-allocation word classifier for {@link CompactLexer}.
 *
 * <p>Resolves scanned identifier spans into reserved keywords, built-in type tokens,
 * or {@link CompactTokenTypes#IDENTIFIER} directly over character buffers without
 * allocating intermediate {@link String} instances or querying hash maps.</p>
 *
 * <h3>Phase B Zero-Allocation Dispatch Strategy</h3>
 * <pre>
 *   identifier span [start, end)
 *        │
 *        ├── len ∉ [2, 15] or len <= 0 ──────────────► IDENTIFIER (O(1) exit)
 *        ├── lowercase initial, len ∈ [2, 11] ───────► length switch + tail compare (38 keywords)
 *        └── uppercase initial, len ∈ [4, 15] ───────► length switch + tail compare (9 built-in types)
 * </pre>
 *
 * <ul>
 *   <li><b>Disjoint Case Partition:</b> All 38 Compact keywords begin with lowercase ASCII letters
 *       (lengths 2..11), whereas all 9 built-in types begin with PascalCase ASCII letters
 *       (lengths 4..15), allowing single-branch dispatch.</li>
 *   <li><b>Direct Buffer Access:</b> When a backing {@code char[]} is supplied by {@link CompactLexer},
 *       characters are read directly via array indexing; otherwise falls back to {@link CharSequence#charAt(int)}.</li>
 *   <li><b>Parity Invariant:</b> Token coverage must remain 100% synchronized with
 *       {@link CompactTokenSets#KEYWORDS} and {@link CompactTokenSets#BUILTIN_TYPES}.</li>
 * </ul>
 *
 * <p><b>Threading:</b> Stateless and thread-safe; invoked on whatever thread drives
 * {@link CompactLexer#advance()}.</p>
 *
 * @see CompactLexer
 * @see CompactTokenSets#KEYWORDS
 * @see CompactTokenSets#BUILTIN_TYPES
 */
final class CompactKeywordLookup {

  private static final int MIN_KEYWORD_LENGTH = 2;
  private static final int MAX_KEYWORD_LENGTH = 11;
  private static final int MIN_BUILTIN_TYPE_LENGTH = 4;
  private static final int MAX_BUILTIN_TYPE_LENGTH = 15;

  private CompactKeywordLookup() {
  }

  /**
   * Classifies the word slice {@code buffer[start..end)} without allocating a {@link String}.
   *
   * @param buffer source character buffer (may be a sub-sliced editor/indexer buffer)
   * @param start  inclusive token start offset in {@code buffer}
   * @param end    exclusive token end offset in {@code buffer}
   * @return matching keyword/built-in type {@link IElementType}, or {@link CompactTokenTypes#IDENTIFIER}
   */
  static @NotNull IElementType resolve(@NotNull CharSequence buffer, int start, int end) {
    return resolve(null, buffer, start, end);
  }

  /**
   * Classifies the word slice {@code [start..end)} using direct {@code char[]} access when available,
   * falling back to {@code buffer.charAt(...)} when {@code chars} is {@code null}.
   *
   * @param chars  optional backing array matching {@code buffer} indices, or {@code null}
   * @param buffer source character buffer (used when {@code chars} is {@code null})
   * @param start  inclusive token start offset
   * @param end    exclusive token end offset
   * @return matching keyword/built-in type {@link IElementType}, or {@link CompactTokenTypes#IDENTIFIER}
   */
  static @NotNull IElementType resolve(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      int end
  ) {
    int len = end - start;
    if (len < MIN_KEYWORD_LENGTH || len > MAX_BUILTIN_TYPE_LENGTH) {
      return CompactTokenTypes.IDENTIFIER;
    }

    char first = charAt(chars, buffer, start);
    if (first >= 'a' && first <= 'z' && len <= MAX_KEYWORD_LENGTH) {
      return resolveKeyword(chars, buffer, start, len, first);
    }
    if (first >= 'A' && first <= 'Z' && len >= MIN_BUILTIN_TYPE_LENGTH) {
      return resolveBuiltinType(chars, buffer, start, len, first);
    }
    return CompactTokenTypes.IDENTIFIER;
  }

  private static @NotNull IElementType resolveKeyword(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      int len,
      char first
  ) {
    return switch (len) {
      case 2 -> resolveLength2(chars, buffer, start, first);
      case 3 -> resolveLength3(chars, buffer, start, first);
      case 4 -> resolveLength4(chars, buffer, start, first);
      case 5 -> resolveLength5(chars, buffer, start, first);
      case 6 -> resolveLength6(chars, buffer, start, first);
      case 7, 8, 10, 11 -> resolveLength7Plus(chars, buffer, start, len, first);
      default -> CompactTokenTypes.IDENTIFIER;
    };
  }

  private static @NotNull IElementType resolveLength2(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      char first
  ) {
    return switch (first) {
      case 'a' -> charAt(chars, buffer, start + 1) == 's' ? CompactTokenTypes.AS : CompactTokenTypes.IDENTIFIER;
      case 'i' -> charAt(chars, buffer, start + 1) == 'f' ? CompactTokenTypes.IF : CompactTokenTypes.IDENTIFIER;
      case 'o' -> charAt(chars, buffer, start + 1) == 'f' ? CompactTokenTypes.OF : CompactTokenTypes.IDENTIFIER;
      default -> CompactTokenTypes.IDENTIFIER;
    };
  }

  private static @NotNull IElementType resolveLength3(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      char first
  ) {
    return switch (first) {
      case 'f' -> matchesTail(chars, buffer, start, "for") ? CompactTokenTypes.FOR : CompactTokenTypes.IDENTIFIER;
      case 'l' -> matchesTail(chars, buffer, start, "let") ? CompactTokenTypes.LET : CompactTokenTypes.IDENTIFIER;
      case 'm' -> matchesTail(chars, buffer, start, "map") ? CompactTokenTypes.MAP : CompactTokenTypes.IDENTIFIER;
      case 'n' -> matchesTail(chars, buffer, start, "new") ? CompactTokenTypes.NEW : CompactTokenTypes.IDENTIFIER;
      case 'p' -> matchesTail(chars, buffer, start, "pad") ? CompactTokenTypes.PAD : CompactTokenTypes.IDENTIFIER;
      default -> CompactTokenTypes.IDENTIFIER;
    };
  }

  private static @NotNull IElementType resolveLength4(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      char first
  ) {
    return switch (first) {
      case 'e' -> switch (charAt(chars, buffer, start + 1)) {
        case 'l' -> matchesTail(chars, buffer, start, "else") ? CompactTokenTypes.ELSE : CompactTokenTypes.IDENTIFIER;
        case 'm' -> matchesTail(chars, buffer, start, "emit") ? CompactTokenTypes.EMIT : CompactTokenTypes.IDENTIFIER;
        case 'n' -> matchesTail(chars, buffer, start, "enum") ? CompactTokenTypes.ENUM : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      case 'f' -> switch (charAt(chars, buffer, start + 1)) {
        case 'o' -> matchesTail(chars, buffer, start, "fold") ? CompactTokenTypes.FOLD : CompactTokenTypes.IDENTIFIER;
        case 'r' -> matchesTail(chars, buffer, start, "from") ? CompactTokenTypes.FROM : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      case 'p' -> matchesTail(chars, buffer, start, "pure") ? CompactTokenTypes.PURE : CompactTokenTypes.IDENTIFIER;
      case 't' -> switch (charAt(chars, buffer, start + 1)) {
        case 'r' -> matchesTail(chars, buffer, start, "true") ? CompactTokenTypes.TRUE : CompactTokenTypes.IDENTIFIER;
        case 'y' -> matchesTail(chars, buffer, start, "type") ? CompactTokenTypes.TYPE : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      default -> CompactTokenTypes.IDENTIFIER;
    };
  }

  private static @NotNull IElementType resolveLength5(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      char first
  ) {
    return switch (first) {
      case 'c' -> matchesTail(chars, buffer, start, "const") ? CompactTokenTypes.CONST : CompactTokenTypes.IDENTIFIER;
      case 'f' -> matchesTail(chars, buffer, start, "false") ? CompactTokenTypes.FALSE : CompactTokenTypes.IDENTIFIER;
      case 's' -> matchesTail(chars, buffer, start, "slice") ? CompactTokenTypes.SLICE : CompactTokenTypes.IDENTIFIER;
      default -> CompactTokenTypes.IDENTIFIER;
    };
  }

  private static @NotNull IElementType resolveLength6(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      char first
  ) {
    return switch (first) {
      case 'a' -> matchesTail(chars, buffer, start, "assert") ? CompactTokenTypes.ASSERT : CompactTokenTypes.IDENTIFIER;
      case 'e' -> matchesTail(chars, buffer, start, "export") ? CompactTokenTypes.EXPORT : CompactTokenTypes.IDENTIFIER;
      case 'i' -> matchesTail(chars, buffer, start, "import") ? CompactTokenTypes.IMPORT : CompactTokenTypes.IDENTIFIER;
      case 'l' -> matchesTail(chars, buffer, start, "ledger") ? CompactTokenTypes.LEDGER : CompactTokenTypes.IDENTIFIER;
      case 'm' -> matchesTail(chars, buffer, start, "module") ? CompactTokenTypes.MODULE : CompactTokenTypes.IDENTIFIER;
      case 'p' -> switch (charAt(chars, buffer, start + 2)) {
        case 'a' -> matchesTail(chars, buffer, start, "pragma") ? CompactTokenTypes.PRAGMA : CompactTokenTypes.IDENTIFIER;
        case 'e' -> matchesTail(chars, buffer, start, "prefix") ? CompactTokenTypes.PREFIX : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      case 'r' -> matchesTail(chars, buffer, start, "return") ? CompactTokenTypes.RETURN : CompactTokenTypes.IDENTIFIER;
      case 's' -> switch (charAt(chars, buffer, start + 1)) {
        case 'e' -> matchesTail(chars, buffer, start, "sealed") ? CompactTokenTypes.SEALED : CompactTokenTypes.IDENTIFIER;
        case 't' -> matchesTail(chars, buffer, start, "struct") ? CompactTokenTypes.STRUCT : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      default -> CompactTokenTypes.IDENTIFIER;
    };
  }

  private static @NotNull IElementType resolveLength7Plus(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      int len,
      char first
  ) {
    return switch (len) {
      case 7 -> switch (first) {
        case 'c' -> matchesTail(chars, buffer, start, "circuit") ? CompactTokenTypes.CIRCUIT : CompactTokenTypes.IDENTIFIER;
        case 'd' -> matchesTail(chars, buffer, start, "default") ? CompactTokenTypes.DEFAULT : CompactTokenTypes.IDENTIFIER;
        case 'i' -> matchesTail(chars, buffer, start, "include") ? CompactTokenTypes.INCLUDE : CompactTokenTypes.IDENTIFIER;
        case 'w' -> matchesTail(chars, buffer, start, "witness") ? CompactTokenTypes.WITNESS : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      case 8 -> switch (first) {
        case 'c' -> matchesTail(chars, buffer, start, "contract") ? CompactTokenTypes.CONTRACT : CompactTokenTypes.IDENTIFIER;
        case 'd' -> matchesTail(chars, buffer, start, "disclose") ? CompactTokenTypes.DISCLOSE : CompactTokenTypes.IDENTIFIER;
        case 'e' -> matchesTail(chars, buffer, start, "external") ? CompactTokenTypes.EXTERNAL : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      case 10 -> first == 'i' && matchesTail(chars, buffer, start, "implements")
              ? CompactTokenTypes.IMPLEMENTS
              : CompactTokenTypes.IDENTIFIER;
      case 11 -> first == 'c' && matchesTail(chars, buffer, start, "constructor")
              ? CompactTokenTypes.CONSTRUCTOR
              : CompactTokenTypes.IDENTIFIER;
      default -> CompactTokenTypes.IDENTIFIER;
    };
  }

  private static @NotNull IElementType resolveBuiltinType(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      int len,
      char first
  ) {
    return switch (len) {
      case 4 -> first == 'U' && matchesTail(chars, buffer, start, "Uint")
              ? CompactTokenTypes.UINT_TYPE
              : CompactTokenTypes.IDENTIFIER;
      case 5 -> switch (first) {
        case 'B' -> matchesTail(chars, buffer, start, "Bytes") ? CompactTokenTypes.BYTES_TYPE : CompactTokenTypes.IDENTIFIER;
        case 'F' -> matchesTail(chars, buffer, start, "Field") ? CompactTokenTypes.FIELD_TYPE : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      case 6 -> switch (first) {
        case 'O' -> matchesTail(chars, buffer, start, "Opaque") ? CompactTokenTypes.OPAQUE_TYPE : CompactTokenTypes.IDENTIFIER;
        case 'V' -> matchesTail(chars, buffer, start, "Vector") ? CompactTokenTypes.VECTOR_TYPE : CompactTokenTypes.IDENTIFIER;
        default -> CompactTokenTypes.IDENTIFIER;
      };
      case 7 -> first == 'B' && matchesTail(chars, buffer, start, "Boolean")
              ? CompactTokenTypes.BOOLEAN_TYPE
              : CompactTokenTypes.IDENTIFIER;
      case 12 -> first == 'J' && matchesTail(chars, buffer, start, "JubjubScalar")
              ? CompactTokenTypes.JUBJUB_SCALAR_TYPE
              : CompactTokenTypes.IDENTIFIER;
      case 13 -> first == 'S' && matchesTail(chars, buffer, start, "Secp256k1Base")
              ? CompactTokenTypes.SECP256K1_BASE_TYPE
              : CompactTokenTypes.IDENTIFIER;
      case 15 -> first == 'S' && matchesTail(chars, buffer, start, "Secp256k1Scalar")
              ? CompactTokenTypes.SECP256K1_SCALAR_TYPE
              : CompactTokenTypes.IDENTIFIER;
      default -> CompactTokenTypes.IDENTIFIER;
    };
  }

  private static boolean matchesTail(
      char @Nullable [] chars,
      @NotNull CharSequence buffer,
      int start,
      @NotNull String expected
  ) {
    int len = expected.length();
    if (chars != null) {
      for (int i = 1; i < len; i++) {
        if (chars[start + i] != expected.charAt(i)) {
          return false;
        }
      }
      return true;
    }
    for (int i = 1; i < len; i++) {
      if (buffer.charAt(start + i) != expected.charAt(i)) {
        return false;
      }
    }
    return true;
  }

  private static char charAt(char @Nullable [] chars, @NotNull CharSequence buffer, int index) {
    return chars != null ? chars[index] : buffer.charAt(index);
  }
}
