# Lexer Optimizations & Upstream Parity Improvements

- **Status:** Completed (2026-12-07 — Phases 1–3 merged)
- **Target Component:** [`CompactLexer.java`](../../src/main/java/dev/verloren/midnight/lexer/CompactLexer.java)
- **Upstream Reference:** [`references/lexer.ss`](../../references/lexer.ss)
- **Related ADR / KB:** [`ADR-001`](../decisions/ADR-001-handwritten-lexer-and-parser.md), [`2026-10-01-lexer-bad-character-double-advancement.md`](../bugs/2026-10-01-lexer-bad-character-double-advancement.md)

---

## 1. Downstream Blast Radius

Even though [`CompactLexer`](../../src/main/java/dev/verloren/midnight/lexer/CompactLexer.java) lives at Layer 1, **six subsystems** instantiate it directly or depend on its exact token stream:

1. **Parser & PSI Tree**: [`CompactParserDefinition.createLexer`](../../src/main/java/dev/verloren/midnight/parser/CompactParserDefinition.java)
2. **Tier-1 Syntax Highlighting**: [`CompactSyntaxHighlighter`](../../src/main/java/dev/verloren/midnight/highlighter/CompactSyntaxHighlighter.java) / `LexerEditorHighlighter`
3. **Find Usages Word Index**: [`CompactFindUsagesProvider`](../../src/main/java/dev/verloren/midnight/findUsages/CompactFindUsagesProvider.java) (`DefaultWordsScanner`)
4. **Rename Validation**: [`CompactNamesValidator`](../../src/main/java/dev/verloren/midnight/refactoring/CompactNamesValidator.java) (`isKeyword` / `isIdentifier`)
5. **Editor Typing & Spellchecking**: [`CompactAngleBraceTypedHandler`](../../src/main/java/dev/verloren/midnight/editor/CompactAngleBraceTypedHandler.java), [`CompactSpellcheckingStrategy`](../../src/main/java/dev/verloren/midnight/editor/CompactSpellcheckingStrategy.java)
6. **Parser Type Recovery**: [`CompactTypePatternParser`](../../src/main/java/dev/verloren/midnight/parser/CompactTypePatternParser.java)

---

## 2. Candidate Improvements (Ordered by Safety & ROI)

### Item 1: Eliminate Per-Identifier `String` Allocation
- **Current Behavior** ([`CompactLexer.java:230-250`](../../src/main/java/dev/verloren/midnight/lexer/CompactLexer.java#L230-L250)):
  Every identifier, keyword, and built-in type calls `buffer.subSequence(tokenStart, position).toString()` to perform `KEYWORDS.get(text)` and `BUILTIN_TYPES.get(text)`.
- **Proposed Improvement**:
  - *Phase A (Low-effort guard)*: Check `int len = position - tokenStart;` first. Longest keyword is `"constructor"` (11 chars) and longest built-in type is `"Secp256k1Scalar"` (15 chars). If `len < 2 || len > 15` (or first char doesn't match any keyword/type initial), return `IDENTIFIER` immediately with zero allocation.
  - *Phase B (Zero-allocation)*: Replace map lookups with a length + character-index `switch` / trie operating directly on `CharSequence.charAt(...)` (or `CharArrayUtil.regionMatches(...)`).
- **Downstream Impact**: **Zero** — identical `(tokenType, tokenStart, tokenEnd)` output.
- **Guardrails**: Ensure `KEYWORDS` and `BUILTIN_TYPES` coverage remains 100% synced with [`CompactTokenTypes`](../../src/main/java/dev/verloren/midnight/lexer/CompactTokenTypes.java) and [`CompactTokenSets`](../../src/main/java/dev/verloren/midnight/lexer/CompactTokenSets.java).

---

### Item 2: Fast `char[]` Buffer Access via `CharArrayUtil`
- **Current Behavior**:
  Every character scan uses `buffer.charAt(position)`, which goes through virtual `CharSequence` dispatch (and rope/gap-buffer segment lookup on IntelliJ `Document` buffers).
- **Proposed Improvement**:
  In `start(CharSequence buffer, int startOffset, int endOffset, int initialState)`, attempt `char[] chars = CharArrayUtil.fromSequenceWithoutCopying(buffer);` and use direct array indexing when non-null, falling back to `buffer.charAt(...)` when `null`.
- **Downstream Impact**: **Zero** if bounds are respected.
- **Critical Trap**: `start(...)` is frequently invoked on **sub-slices** (`startOffset > 0`, `endOffset < buffer.length()`) by `LexerEditorHighlighter` and `DefaultWordsScanner`. Never assume `startOffset == 0` or `endOffset == chars.length`.

---

### Item 3: Restrict Digit Scanning to ASCII `'0'..'9'`
- **Current Behavior** ([`CompactLexer.java:141, 314, 554`](../../src/main/java/dev/verloren/midnight/lexer/CompactLexer.java#L141)):
  Uses `Character.isDigit(ch)` for number/version scanning, which performs a Unicode table lookup and accepts non-ASCII Unicode digits (e.g. `٠١٢`) that [`references/lexer.ss`](../../references/lexer.ss#L215) (`(#\0 - #\9)`) rejects.
- **Proposed Improvement**:
  Replace `Character.isDigit(ch)` with `isAsciiDigit(ch)` (`ch >= '0' && ch <= '9'`).
- **Downstream Impact**: Minimal and spec-aligning (non-ASCII digits become `BAD_CHARACTER` rather than `DECIMAL_LITERAL`).
- **Note**: Confirm whether `0123` (leading zero followed by decimal digits) should stay tolerant in the IDE lexer (handled as an inspection/external compiler error) or emit an invalid token.

---

### Item 4: Unicode Code-Point Identifiers (UAX #31 Parity) — *Optional / Lower Priority*
- **Current Behavior**:
  `isIdentifierStart(char)` / `isIdentifierPart(char)` inspect single UTF-16 `char` values (`Character.isLetter`, `Character.isLetterOrDigit`, `_`, `$`), missing surrogate-pair code points and differing slightly from [`references/lexer.ss:144-164`](../../references/lexer.ss#L144-L164) (ECMAScript / Unicode UAX #31 categories `Lu`, `Ll`, `Lt`, `Lm`, `Lo`, `Nl`, `Mn`, `Mc`, `Nd`, `Pc`).
- **Proposed Improvement**:
  Evaluate whether Unicode/surrogate-pair identifiers are common enough in Compact to warrant `Character.codePointAt(buffer, position)` + `Character.charCount(cp)`.
- **Downstream Impact**: **Moderate** — affects Parser `IDENTIFIER`, [`CompactNamesValidator`](../../src/main/java/dev/verloren/midnight/refactoring/CompactNamesValidator.java) (rename validation), and `DefaultWordsScanner` (Find Usages).
- **Critical Trap**: Advancing by `Character.charCount(cp)` (`1` or `2`) requires careful `position + charCount <= endOffset` bounds checks so a split/trailing surrogate never causes an infinite loop or `IndexOutOfBoundsException`.

---

### Item 5: String Escape Sub-Token Highlighting (`LayeredLexer` / `StringLiteralLexer`) — *Optional UI Polish*
- **Current Behavior**:
  Entire `"..."` strings are emitted as a single `STRING_LITERAL` token.
- **Proposed Improvement**:
  Consider wrapping `CompactLexer` in a `LayeredLexer` + `StringLiteralLexer` inside [`CompactSyntaxHighlighter`](../../src/main/java/dev/verloren/midnight/highlighter/CompactSyntaxHighlighter.java) ONLY (keeping `CompactParserDefinition`'s lexer untouched!).
- **Downstream Impact**: **Zero on parser / PSI / Find Usages** if applied strictly in `CompactSyntaxHighlighter.getHighlightingLexer()`.

---

## 3. Non-Negotiable Lexer Invariants (Checklist Before Any Edit)

1. **Strict Forward Progress**: `tokenEnd > tokenStart` whenever `tokenType != null` (zero-length tokens freeze the EDT).
2. **Contiguous Coverage**: Every character in `[startOffset, endOffset)` belongs to exactly one token (`next.tokenStart == prev.tokenEnd`) with no gaps or overlaps.
3. **Statelessness**: `getState()` returns `0` and ignores `initialState` unless a real stateful mode is deliberately introduced and tested for incremental highlighting.
4. **Strict Layering**: `dev.verloren.midnight.lexer` must NEVER import `parser`, `psi`, or higher layers (enforced by `CompactArchitectureTest`).

---

## 4. Verification Plan When Implementing

1. Run JetBrains MCP diagnostics on `CompactLexer.java`: `get_file_problems` and `lint_files`.
2. Add/run targeted tests in [`LexerTest.java`](../../src/test/java/dev/verloren/midnight/lexer/LexerTest.java) covering:
   - All keywords vs. identifiers sharing prefixes/lengths (e.g. `circuits`, `constructorName`, `Field2`)
   - Sub-slice lexing (`lexer.start(buf, 5, 12, 0)`)
   - Unrecognized characters (`@a`, `~1`), non-ASCII digits, unterminated strings/comments
   - Contiguous span & zero-length token assertions across sample `.compact` contracts
3. Verify architecture & regression gates:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\verify-patch.ps1 -TestPattern "dev.verloren.midnight.lexer.*"
   powershell -ExecutionPolicy Bypass -File .\scripts\verify-patch.ps1 -TestPattern "CompactArchitectureTest"
   ```
