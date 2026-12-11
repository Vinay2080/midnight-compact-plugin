# Current Handoff

## Current Feature / Bug Fix
Bundled Default Light & Dark Color Schemes (`ai/highlighter-default-color-schemes` -> merged to `master`). Next up: Dot-call typing false-positive fix (`AccessControl.compact`) and Compact `0.36.x`/`0.37.0` + `0.34.0`–`0.35.0` parity updates.

## Status
- **Accomplished**:
  - **Version Parity & Dot-Call Investigation Backlog (`ai/highlighter-default-color-schemes`)**:
    - Diagnosed `AccessControl.compact` MCP errors (`1` `CompactPragmaVersion` `>= 0.28.0` error after `compact-contracts` `45437a3e` bump + `4` `CompactTypeMismatch` false positives from `CompactCallExprImpl.getCalleeReference()` picking the receiver instead of the dot-method callee, surfaced by `41635ed` + `877dca3` + `ce57f2f`).
    - Cross-checked `0.34.0`/`0.35.0` implementation against `compact/compiler/*` (`db08780d`) and documented upcoming `0.36.0`/`0.36.1` (`0.28.0`) & `0.37.0` (`0.29.0`) changes in [`.ai/future-improvements/compact-version-updates-and-parity.md`](future-improvements/compact-version-updates-and-parity.md).
  - **Bundled Default Light & Dark Syntax Color Schemes (`ai/highlighter-default-color-schemes`, ADR-024)**:
    - Created [`CompactDefault.xml`](../src/main/resources/colorSchemes/CompactDefault.xml) and [`CompactDarcula.xml`](../src/main/resources/colorSchemes/CompactDarcula.xml) covering 25 Compact semantic and lexical `TextAttributesKey` entries that IntelliJ's Light and Dark schemes left uncolored or collapsed (`BUILTIN_TYPE`, `STRUCT_DECLARATION`, `ENUM_DECLARATION`, `CONTRACT_DECLARATION`, `TYPE_ALIAS_DECLARATION`, `TYPE_REFERENCE`, `TYPE_PARAMETER`, `MODULE_DECLARATION`, `IMPORTED_SYMBOL`, `CIRCUIT_*`, `WITNESS_*`, `BUILTIN_FUNCTION`, `PARAMETER_*`, `LOCAL_VARIABLE_*`, `LEDGER_*`, `MODIFIER`, `OPERATOR`).
    - Explicitly registered all 8 bundled Light and Dark scheme IDs via `<additionalTextAttributes>` in [`plugin.xml`](../src/main/resources/META-INF/plugin.xml) (`Default`, `Light`, `IntelliJ Light` -> `CompactDefault.xml`; `Darcula`, `Dark`, `Islands Dark`, `Darcula Contrast`, `High contrast` -> `CompactDarcula.xml`) so child scheme fallbacks (`DEFAULT_KEYWORD`, `DEFAULT_FUNCTION_CALL`, etc.) do not intercept parent lookup, while preserving all 53 `COMPACT_*` keys, user Settings overrides, and `DefaultLanguageHighlighterColors` fallbacks for third-party schemes (e.g., Material Theme UI).
    - Added [`CompactDefaultColorSchemesTest`](../src/test/java/dev/verloren/midnight/highlighter/CompactDefaultColorSchemesTest.java) (6/6 passing) verifying classpath resource key parity, `plugin.xml` registration for all 8 schemes, `EditorColorsManager` semantic distinction, child-scheme fallback interception fix, WCAG AA (`>= 4.5:1`) contrast on `#FFFFFF`, `#191A1C`, `#1E1F22`, `#2B2B2B`, and `#000000`, and editable user scheme override precedence.
    - Verification: JetBrains MCP `get_file_problems` (`errors: []`), `lint_files` (`items: []`), `reformat_file`, Checkstyle (`checkstyleMain`, `checkstyleTest`), `verifyPluginStructure` / `verifyPluginProjectConfiguration`, and `verify-patch.ps1 -AllTests` (`overall_status: "PASSED"`, `808` tests across `89` suites, `0` failures, `0` skipped) all passed.
  - **Downstream Surrogate Fixes & Integration/Fuzz Coverage (`ai/lexer-integration-tests`)**:
    - `CompactWordsScanner` & `CompactFindUsagesProvider`: Replaced `DefaultWordsScanner` (which dropped non-BMP identifiers during UTF-16 `char` `stripWords()` scans) with a code-point-aware `VersionedWordsScanner` (`getVersion() = 2`) emitting intact `IDENTIFIER` tokens and bounded surrogate-safe comment/literal words.
    - `CompactStringEscapeLexer`: Guarded the unrecognized escape fallback so valid surrogate pairs after `\` are consumed intact inside `INVALID_ESCAPE`.
    - Added 8 high-ROI integration, reuse, corpus, and fuzz tests across `CompactSyntaxHighlighterTest` (4/4), `CompactFindUsagesTest` (12/12), `CompactRenameTest` (11/11), and `CompactLexerPhase3Test` (7/7).
    - Verification: JetBrains MCP `get_file_problems` (`errors: []`) and `lint_files` (`items: []`) clean across all touched files; `verify-patch.ps1 -AllTests` passed (`802` tests across `88` suites, `0` failures, `0` skipped).
  - **Lexer Optimizations, Decomposition & Upstream Parity (Phases 1–3 / Unreleased)**:
    - `CompactCharClassifier`: Added `byte[128]` ASCII classification bitmask, strict ASCII `'0'..'9'` / hex validation, and code-point UAX #31 identifier predicates (`isIdentifierStart(int)`, `isIdentifierPart(int)`).
    - `CompactKeywordLookup`: Zero-allocation length + character-switch dispatch replacing hash-map `subSequence(...).toString()` allocations.
    - `CompactLexer` Decomposition & `CharArrayUtil` Fast-Path: Decomposed `CompactLexer` (490 -> 208 lines) into `CompactNumberScanner`, `CompactTriviaScanner`, and `CompactOperatorScanner`, cleared Checkstyle `FileLength`/`MethodLength` suppressions, added sub-slice safe `CharArrayUtil` access, surrogate-safe `codePointAt`, and 2-dot `VERSION_LITERAL` validation (`1.2.3.4` -> `INVALID_VERSION`).
    - `CompactStringEscapeLexer` & `CompactSyntaxHighlighter`: Tier-1 `LayeredLexer` escape highlighting strictly in `CompactSyntaxHighlighter` plus `INVALID_VERSION -> BAD_CHARACTER` key mapping.
  - **Tool Window Installed Compiler Cards & Status Bar Removal (ADR-035 / Phase 32 / v1.4.2)**:
    - `CompactCompilerPanel` & `CompactInstalledVersionCard`: Centralized toolchain selection and management in the tool window. Wrapped in a borderless `JBScrollPane` for fluid two-axis viewport responsiveness. Contains a version selection dropdown (installed vs cloud releases) and a list of minimalist cards representing locally downloaded compilers with one-click uninstallation (active compiler protected against deletion).
    - Status Bar Removal: Completely removed `CompactStatusBarWidget`, `CompactStatusBarPopup`, and `CompactStatusBarWidgetFactory` to eliminate split control points and unify toolchain operations in the sidebar tool window.
    - `CompactNotificationUtil`: Dedicated notification utility delegating to the IDE `Midnight Notifications` balloon group.
    - Test Coverage: Unit tests added in `CompactCompilerPanelTest` asserting scrollable tracks, lack of inline execution buttons/labels, dropdown synchronization, installed card rendering, and deletion button actions. All verification gates passed.
  - **Run Configuration Document Synchronization & Hyperlink Resolution (v1.4.2)**:
    - `CompactRunProfileState`: Synchronously flushes dirty in-memory editor documents to disk (`FileDocumentManager.getInstance().saveAllDocuments()`) before spawning `compactc`, eliminating coordinate drift and stale compilation. Passes target contract file path to `CompactConsoleFilter`.
    - `CompactConsoleFilter`: Added multi-tier file resolution: target-file matching, project-relative lookup, and fallback iterative breadth-first search (`findFileInTree`) to resolve bare filenames emitted for contracts in nested subdirectories. Added range coordinate parsing (`:line:col-endcol` and `:line:col:endline:endcol`).
    - `CompactConsoleFilterTest`: Added 3 unit tests (`testBareFilenameInSubdirectoryResolvedViaTargetFile`, `testBareFilenameInSubdirectoryResolvedViaProjectTreeSearch`, `testDiagnosticRangeFormat`). All 10 tests pass.
    - Total test suite: 775 tests across 69 suites with 100% pass rate.
    - All verification gates passed (Gate 0, Gate 1, Gate 1b, Gate 2, Gate 3).
  - **Run Configuration Auto-Navigation on Compiler Failure (v1.4.2)**:
    - `CompactConsoleFilter`: Added thread-safe tracking of the first resolved error hyperlink via `AtomicReference<OpenFileHyperlinkInfo>`.
    - `CompactRunProfileState`: Integrated automated editor navigation into `processTerminated` when the compiler process finishes with a non-zero exit code (`event.getExitCode() != 0`). Safely dispatches `firstError.navigate(project)` onto the EDT via `ApplicationManager.getApplication().invokeLater(..., ModalityState.any())`.
  - **First-Class Type Hierarchy & Substitutor (Phase 31 / v1.4.2)**:
    - Sealed `CompactType` hierarchy, `CompactTypeVariable`, and `CompactTypeSubstitutor` in `dev.verloren.midnight.type`.
    - Integrated with `CompactTypeInferenceUtil` with primitive priority and nominal base matching.
  - **Compact 0.35.0 & Language 0.27.0 Support (v1.4.1)**:
    - `CompactVersionManager`: Added release entry `("0.35.0", "0.27.0", "Midnight Ledger 9", false)` and added `"0.35.0"` to `KNOWN_VERSIONS`.
    - Built-in types `PublicAddress`, `Secp256r1`, `Curve25519` and cryptographic functions `secp256r1EcdsaVerify`, `ed25519Verify`, `sha512`.

## Immediate Next Priorities
1. **Run Feature — Auto-Move Caret to First Error on Compilation Failure**:
   - Refine automatic editor navigation when `compactc` compilation terminates with a non-zero exit code (`event.getExitCode() != 0`).
   - Solve focus race conditions between the IntelliJ Run ToolWindow console and the editor: ensure that after `OpenFileHyperlinkInfo.navigate(project)` or `FileEditorManager.openTextEditor(...)`, the editor window takes focus and places the caret precisely on the first error line/column without console focus stealing it back.
   - Investigate alignment with the IntelliJ Build/Problems view (`CompilerResultsView` / `ProblemsView`) pattern used by Java `javac` for seamless error browsing.
2. **Project View File System Error Underlining (WolfTheProblemSolver / ProblemHighlightFilter)**:
   - Display red wavy error underlines on `.compact` file names and parent folder nodes in the Project ToolWindow tree (left-side file explorer) when files contain syntax or compiler errors, matching standard Java IDE behavior.
   - Investigate `com.intellij.problemHighlightFilter` registration in `plugin.xml` and integrate with `WolfTheProblemSolver.getInstance(project)` so error-level annotations from the annotator/inspections propagate to the Project View tree decorator and Problems ToolWindow.
3. **Phase 32 Modular Completion Providers**: Decompose monolithic `CompactCompletionContributor` into distinct `CompletionProvider` subclasses.
4. **Phase 33 Stub Indexing**: Implement project-wide stub indexing (`CompactStubIndex`) for cross-file declarations without parsing full AST.
