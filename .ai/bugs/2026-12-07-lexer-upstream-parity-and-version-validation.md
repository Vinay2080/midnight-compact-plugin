# Lexer Upstream Parity: Non-ASCII Digits, Code-Point Identifiers, and Multi-Segment Version Validation

- **Date:** 2026-12-07
- **Feature / Component:** lexer / highlighter
- **Severity:** Medium
- **Status:** Resolved

## Symptoms

1. **Non-ASCII Digit Acceptance**: Unicode decimal digits (such as Arabic-Indic `٠١٢`) were tokenized as `DECIMAL_LITERAL` or `HEX_LITERAL` instead of `BAD_CHARACTER`, diverging from the upstream Compact lexer (`references/lexer.ss`).
2. **Supplementary Code-Point Identifier Truncation**: Identifiers containing surrogate-pair Unicode letters (above `U+FFFF`) failed to scan as `IDENTIFIER` because classification operated on individual UTF-16 `char` units rather than Unicode code points.
3. **Version Literal Over-Scanning & Highlighting Gap**: Dotted version sequences with more than three segments (e.g., `1.2.3.4`) or invalid version forms were not strictly rejected as `INVALID_VERSION`, and `CompactSyntaxHighlighter` did not explicitly map `INVALID_VERSION` to `HighlighterColors.BAD_CHARACTER`.
4. **Missing Tier-1 String Escape Sub-Token Highlighting**: Entire string literals were highlighted uniformly at Tier 1 without sub-token highlighting for escape sequences (`\n`, `\xHH`, `\uHHHH`, `\u{...}`) or invalid escapes.

## Context

While implementing the lexer optimization and parity plan (`.ai/future-improvements/c-lexer-optimizations-and-parity.md`), `CompactLexer`, `CompactNumberScanner`, and `CompactSyntaxHighlighter` were audited line-by-line against `references/lexer.ss` (`(#\0 - #\9)`, `uax31-start?`, `uax31-part?`, SemVer literals, and string escape syntax).

## Root Cause

1. `CompactCharClassifier` and number scanning delegated to `Character.isDigit(char)` / `Character.digit(char, 16)`, which match all Unicode decimal digits rather than strictly ASCII `'0'..'9'`, `'a'..'f'`, `'A'..'F'`.
2. `CompactLexer` classified identifiers using `char`-based `isIdentifierStart(char)` and `isIdentifierPart(char)`, which split supplementary UTF-16 surrogate pairs and differed from the upstream UAX #31 Unicode general category predicates (`Lu`, `Ll`, `Lt`, `Lm`, `Lo`, `Nl`, `Mn`, `Mc`, `Nd`, `Pc`, `_`, `$`).
3. `CompactNumberScanner` lacked a segment-dot cap in version literal scanning and `CompactSyntaxHighlighter` lacked an explicit `INVALID_VERSION` key mapping to `HighlighterColors.BAD_CHARACTER`.
4. `CompactSyntaxHighlighter.getHighlightingLexer()` returned the bare `CompactLexer` instead of wrapping it with a `LayeredLexer` for `STRING_LITERAL` escape sub-tokens.

## Investigation

1. Cross-checked `references/lexer.ss` for numeric digit ranges (`(#\0 - #\9)`), UAX #31 identifier character categories, and string escape forms (`\b`, `\f`, `\n`, `\r`, `\t`, `\v`, `\'`, `\"`, `\\`, `\xHH`, `\uHHHH`, `\u{H...}`, and `\<LF>`).
2. Authored failing edge-case parity tests in `CompactLexerPhase3Test` and `CompactSyntaxHighlighterTest` covering non-ASCII digits (`\u0660\u0661`), supplementary Unicode code points (`\uD835\uDC9E`), split/unpaired surrogates at slice boundaries, 4-segment `1.2.3.4` version tokens, and Tier-1 string escapes while verifying `CompactParserDefinition` retains the unlayered `CompactLexer`.

## Solution

1. **`CompactCharClassifier`**: Restricted `isDigit` and `isHexDigit` strictly to ASCII bitmask lookups (`'0'..'9'`, `'a'..'f'`, `'A'..'F'`), and added `isIdentifierStart(int codePoint)` and `isIdentifierPart(int codePoint)` matching upstream UAX #31 categories.
2. **`CompactLexer`**: Added `codePointAt(int)` and code-point-aware identifier scanning with strict `position + Character.charCount(cp) <= endOffset` bounds checks so split surrogates never cause infinite loops or `IndexOutOfBoundsException`.
3. **`CompactNumberScanner`**: Enforced the 2-dot cap on `VERSION_LITERAL` scanning (`1.2.3.4` -> `INVALID_VERSION`) and preserved `..` range operator lookahead (`1..10`) alongside malformed trailing code-point handling.
4. **`CompactStringEscapeLexer` & `CompactSyntaxHighlighter`**: Layered `CompactStringEscapeLexer` over `CompactTokenTypes.STRING_LITERAL` strictly inside `CompactSyntaxHighlighter.getHighlightingLexer()` and mapped `INVALID_VERSION` to `HighlighterColors.BAD_CHARACTER`, leaving `CompactParserDefinition`'s PSI lexer unchanged.

## Verification

1. **JetBrains MCP Inspection (`lint_files`)**: `items: []` (0 errors, 0 warnings) across all 13 modified/created production and test files.
2. **JetBrains MCP Test Runs (`execute_run_configuration`)**: Passed for `CompactLexerPhase3Test` (5/5), `CompactLexerPhase2Test` (5/5), `CompactCharClassifierAndLookupTest` (7/7), `LexerTest` (19/19), `PragmaTest` (3/3), `CompactSyntaxHighlighterTest` (2/2), `CompactHighlightingTest` (16/16), and `CompactArchitectureTest` (2/2).
3. **Full Verification Harness**: `powershell -ExecutionPolicy Bypass -File .\scripts\verify-patch.ps1 -AllTests` returned `overall_status: "PASSED"` (`794` tests across `88` suites, `0` failures, `0` skipped).

## Prevention / Lesson

Always inspect lexer digit, identifier, and version predicates against `references/lexer.ss` rather than relying on JDK locale/Unicode defaults (`Character.isDigit`), and guard all code-point loops with `position + Character.charCount(cp) <= endOffset` for IntelliJ `LexerEditorHighlighter` sub-slice safety. Keep `LayeredLexer` sub-tokenizers isolated inside `CompactSyntaxHighlighter` so AST/PSI token invariants remain untouched.

## Related Files

- `src/main/java/dev/verloren/midnight/lexer/CompactCharClassifier.java`
- `src/main/java/dev/verloren/midnight/lexer/CompactLexer.java`
- `src/main/java/dev/verloren/midnight/lexer/CompactNumberScanner.java`
- `src/main/java/dev/verloren/midnight/highlighter/CompactStringEscapeLexer.java`
- `src/main/java/dev/verloren/midnight/highlighter/CompactSyntaxHighlighter.java`
- `src/test/java/dev/verloren/midnight/lexer/CompactLexerPhase3Test.java`
- `src/test/java/dev/verloren/midnight/highlighter/CompactSyntaxHighlighterTest.java`

## Related ADRs / Context

- `ADR-001-handwritten-lexer-and-parser.md`
- `ADR-024-two-tier-semantic-syntax-highlighting.md`
- `.ai/future-improvements/c-lexer-optimizations-and-parity.md`
