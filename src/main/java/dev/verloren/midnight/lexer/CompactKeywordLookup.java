package dev.verloren.midnight.lexer;

import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Package-private word classifier for {@link CompactLexer}.
 *
 * <p>Resolves scanned identifier spans into reserved keywords ({@link #KEYWORDS}),
 * built-in type tokens ({@link #BUILTIN_TYPES}), or {@link CompactTokenTypes#IDENTIFIER}
 * while avoiding {@code String} allocations for common non-matching identifiers.</p>
 *
 * <h3>Allocation-Avoidance Strategy (Phase A Guard)</h3>
 * <ul>
 *   <li><b>Disjoint Initials &amp; Lengths:</b> All Compact keywords are lowercase ASCII
 *       (lengths 2..11) and all built-in types are PascalCase ASCII (lengths 4..15).</li>
 *   <li><b>Fast Path:</b> Inspecting {@code buffer.charAt(tokenStart)} and span length
 *       eliminates single-character identifiers, long identifiers, underscores/{@code $}-prefixed
 *       names, and non-matching initials without allocating a {@code String} or hitting a map.</li>
 *   <li><b>Single Lookup:</b> Only matching candidates allocate a substring and perform a single
 *       map lookup against either {@code KEYWORDS} or {@code BUILTIN_TYPES}, never both.</li>
 * </ul>
 *
 * <p><b>Threading:</b> Stateless and thread-safe; invoked on whatever thread drives
 * {@link CompactLexer#advance()}.</p>
 */
final class CompactKeywordLookup {

  private static final int MIN_KEYWORD_LENGTH = 2;
  private static final int MAX_KEYWORD_LENGTH = 11;
  private static final int MIN_BUILTIN_TYPE_LENGTH = 4;
  private static final int MAX_BUILTIN_TYPE_LENGTH = 15;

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

  private CompactKeywordLookup() {
  }

  /**
   * Classifies the word slice {@code buffer[start..end)} without allocating for non-candidate identifiers.
   *
   * @param buffer source character buffer (may be a sub-sliced editor/indexer buffer)
   * @param start  inclusive token start offset in {@code buffer}
   * @param end    exclusive token end offset in {@code buffer}; must satisfy {@code end > start}
   * @return matching keyword/built-in type {@link IElementType}, or {@link CompactTokenTypes#IDENTIFIER}
   */
  static @NotNull IElementType resolve(@NotNull CharSequence buffer, int start, int end) {
    int len = end - start;
    char first = buffer.charAt(start);

    if (isKeywordCandidate(first, len)) {
      IElementType token = KEYWORDS.get(buffer.subSequence(start, end).toString());
      return token != null ? token : CompactTokenTypes.IDENTIFIER;
    }
    if (isBuiltinTypeCandidate(first, len)) {
      IElementType token = BUILTIN_TYPES.get(buffer.subSequence(start, end).toString());
      return token != null ? token : CompactTokenTypes.IDENTIFIER;
    }
    return CompactTokenTypes.IDENTIFIER;
  }

  private static boolean isKeywordCandidate(char first, int len) {
    if (len < MIN_KEYWORD_LENGTH || len > MAX_KEYWORD_LENGTH) {
      return false;
    }
    return switch (first) {
      case 'a', 'c', 'd', 'e', 'f', 'i', 'l', 'm', 'n', 'o', 'p', 'r', 's', 't', 'w' -> true;
      default -> false;
    };
  }

  private static boolean isBuiltinTypeCandidate(char first, int len) {
    if (len < MIN_BUILTIN_TYPE_LENGTH || len > MAX_BUILTIN_TYPE_LENGTH) {
      return false;
    }
    return switch (first) {
      case 'B', 'F', 'J', 'O', 'S', 'U', 'V' -> true;
      default -> false;
    };
  }
}
