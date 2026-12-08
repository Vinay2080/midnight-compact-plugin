# Surrogate-Pair Truncation in Find Usages Word Indexing and Tier-1 Escape Highlighting

- **Date:** 2026-12-08
- **Feature / Component:** findUsages / highlighter / lexer
- **Severity:** Medium
- **Status:** Resolved

## Symptoms

1. **Supplementary Unicode Identifiers Dropped from Find Usages Word Index**: Identifiers composed of non-BMP surrogate-pair Unicode letters (for example `\uD835\uDC1A`) were omitted from `WordOccurrence.Kind.CODE` entries emitted by `CompactFindUsagesProvider.getWordsScanner()`, preventing cross-file `IdIndex` pre-filtering for declarations with supplementary Unicode names.
2. **Surrogate-Pair Splitting on Unrecognized String Escapes**: In `CompactStringEscapeLexer`, an unrecognized escape sequence followed by a supplementary Unicode character (such as `"\\\uD835\uDC1Az"`) emitted `INVALID_ESCAPE` covering only `\\` and the high surrogate (`1..3`), leaving the low surrogate (`\uDC1A`) stranded in the trailing `STRING_LITERAL` sub-token.

## Context

While implementing the four downstream integration, reuse, corpus, and fuzz test suites for the Phase 1–3 lexer optimizations (`ai/lexer-integration-tests`), black-box tests in `CompactFindUsagesTest` and `CompactSyntaxHighlighterTest` exercised `CompactFindUsagesProvider.getWordsScanner()` and `CompactStringEscapeLexer` with supplementary UTF-16 surrogate pairs.

## Root Cause

1. **`DefaultWordsScanner.stripWords()` UTF-16 `char` Loop**: `CompactFindUsagesProvider.getWordsScanner()` delegated to IntelliJ's `DefaultWordsScanner`, whose `stripWords(...)` iterates single 16-bit `char` values using `Character.isJavaIdentifierStart(char)` and `Character.isJavaIdentifierPart(char)`. Both halves of a UTF-16 surrogate pair return `false` for those single-`char` checks, so `DefaultWordsScanner` silently discarded any `CompactTokenTypes.IDENTIFIER` token made of supplementary code points (as well as supplementary words inside comments and literals).
2. **`CompactStringEscapeLexer.scanEscape()` Unbounded 1-`char` Fallback**: When `scanEscape()` encountered an unrecognized escape character `esc`, the fallback branch always computed `finishToken(nextIdx + 1, INVALID_ESCAPE)` without checking whether `esc` was the high surrogate of a valid surrogate pair within `[startOffset, endOffset)`.

## Investigation

1. Inspected IntelliJ's `com.intellij.lang.cacheBuilder.DefaultWordsScanner` source from the platform SDK sources archive (`idea-2026.2.0.1-sources.jar`) and confirmed `stripWords` scans token slices `char` by `char` rather than using `CompactLexer`'s token spans or `Character.codePointAt`.
2. Verified `CompactFindUsagesTest.testWordsScannerIndexesUnicodeIdentifiersAndClassifiesCommentsAndLiterals()` failed with `Expected surrogate identifier in CODE words: [const, $dollarId, const, αβγ, const]` (missing `\uD835\uDC1A`).
3. Audited `CompactStringEscapeLexer.scanEscape()` against randomized surrogate and CRLF escape fragments (`"\\\uD835\uDC1Az"`, `"\\\uD835"`), confirming the fallback branch split valid surrogate pairs.

## Solution

1. **`CompactWordsScanner` & `CompactFindUsagesProvider`**:
   - Created `CompactWordsScanner` extending `VersionedWordsScanner` (`getVersion() = 2`).
   - Emits `CompactTokenTypes.IDENTIFIER` tokens directly as intact `WordOccurrence.Kind.CODE` entries without re-splitting via single-`char` predicates.
   - Scans comments, literals, and non-identifier code tokens using bounded `codePointAt(CharSequence, int, int)` that never crosses token boundaries (`to`), properly preserving supplementary Unicode words in comments and literals as well.
   - Updated `CompactFindUsagesProvider.getWordsScanner()` to return a fresh `CompactWordsScanner` per request.
2. **`CompactStringEscapeLexer.scanEscape()`**:
   - In the unrecognized escape fallback branch, checks `Character.isHighSurrogate(esc) && nextIdx + 1 < endOffset && Character.isLowSurrogate(buffer.charAt(nextIdx + 1))`, advancing `charCount = 2` (or `1` for an unpaired/EOF surrogate) so valid supplementary code points stay intact inside `INVALID_ESCAPE`.

## Verification

1. **JetBrains MCP Inspection (`get_file_problems`, `lint_files`)**: 0 errors and 0 warnings across all modified/created files (`CompactWordsScanner.java`, `CompactFindUsagesProvider.java`, `CompactStringEscapeLexer.java`, and all 4 test files).
2. **JetBrains MCP & Multi-Gate Test Verification**:
   - `CompactFindUsagesTest`: 12/12 passed, including `testWordsScannerIndexesUnicodeIdentifiersAndClassifiesCommentsAndLiterals` and `testFindUsagesCrossFileSurrogateIdentifier`.
   - `CompactSyntaxHighlighterTest`: 4/4 passed, including `testIncrementalEditorHighlighterMatchesFullLexAcrossEdits` and `testTier1EscapeLexerFuzzAndSurrogateSafety` (250 randomized trials).
   - `CompactRenameTest`: 11/11 passed; `CompactLexerPhase3Test`: 7/7 passed.
   - Full `verify-patch.ps1 -AllTests`: `overall_status: "PASSED"` across all 88 suites (`802` tests, `0` failures, `0` skipped).

## Prevention / Lesson

Whenever `CompactLexer` gains support for supplementary Unicode code points (`> U+FFFF`), every downstream character-scanning consumer (`DefaultWordsScanner`, layered sub-lexers, rename validators, formatters) must be tested with surrogate pairs (`\uD835\uDC1A`) and split-surrogate slices (`\uD835` at EOF/slice boundary). Never rely on IntelliJ platform `char`-at-a-time helpers (`DefaultWordsScanner.stripWords`) when indexing tokens whose lexer accepts non-BMP code points.

## Related Files

- `src/main/java/dev/verloren/midnight/findUsages/CompactWordsScanner.java`
- `src/main/java/dev/verloren/midnight/findUsages/CompactFindUsagesProvider.java`
- `src/main/java/dev/verloren/midnight/highlighter/CompactStringEscapeLexer.java`
- `src/test/java/dev/verloren/midnight/findUsages/CompactFindUsagesTest.java`
- `src/test/java/dev/verloren/midnight/highlighter/CompactSyntaxHighlighterTest.java`

## Related ADRs / Context

- `ADR-001-handwritten-lexer-and-parser.md`
- `ADR-021-find-usages-and-rename-refactoring.md`
- `2026-12-07-lexer-upstream-parity-and-version-validation.md`
