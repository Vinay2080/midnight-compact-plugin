# Default Light & Dark Color Schemes Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bundle default Light (`Default`) and Dark (`Darcula`) `<additionalTextAttributes>` XML color schemes for Midnight Compact so `.compact` files render with rich, accessible semantic distinction out of the box in `Islands Light`, `Light`, `IntelliJ Light`, `Islands Dark`, `Dark`, and `Darcula`.

**Architecture:** Register two XML scheme fragments (`src/main/resources/colorSchemes/CompactDefault.xml` and `src/main/resources/colorSchemes/CompactDarcula.xml`) via `<additionalTextAttributes>` in `plugin.xml`. These target IntelliJ's root `Default` and `Darcula` schemes (inherited by all bundled Light and Dark variants), assigning distinct foregrounds, font styles, and mutation underlines to Compact's `COMPACT_*` keys while keeping user overrides in `Settings > Editor > Color Scheme > Compact` and third-party theme fallbacks intact.

**Tech Stack:** IntelliJ Platform SDK 2026.2 (`EditorColorsManager`, `TextAttributesKey`, `<additionalTextAttributes>`), Java 25, JUnit / `BasePlatformTestCase`, Checkstyle, ArchUnit.

**Spec:** [`.ai/future-improvements/c-highlighter-default-color-schemes.md`](../../../.ai/future-improvements/c-highlighter-default-color-schemes.md) and [`ADR-024`](../../../.ai/decisions/ADR-024-semantic-syntax-highlighting-and-color-settings.md)

## Global Constraints

- Work strictly on dedicated branch `ai/highlighter-default-color-schemes` (never edit `master` directly).
- Preserve all 53 `COMPACT_*` `TextAttributesKey` constants in `CompactHighlighterColors` and all `CompactColorSettingsPage` descriptors/tags.
- New Java classes must be `<= 400` lines and methods `<= 40` lines (enforced by Checkstyle).
- All Java code must use modern Java 25 idioms (`record`, pattern matching, immutable collections, text blocks).
- All foreground colors must achieve WCAG AA contrast (`>= 4.5:1`) against `#FFFFFF` (Light) and `#1E1F22` / `#2B2B2B` (Islands Dark / Darcula).
- Prioritize JetBrains MCP tools (`get_file_problems`, `lint_files`, `reformat_file`, `execute_run_configuration`) first, followed by `scripts/verify-patch.ps1`.
- Never commit without explicit user permission (`AGENTS.md` rule).

## Review Focus

1. Misspelled or orphaned `COMPACT_*` option names in XML silently fall back to plain text -> Task 1 & Task 2 tests assert every XML `<option name="...">` matches a real `TextAttributesKey` in `CompactHighlighterColors`.
2. Invalid `<additionalTextAttributes>` resource paths in `plugin.xml` fail silently at runtime -> Task 1 & Task 2 verify `EditorColorsManager.getInstance().getScheme("Default")` and `getScheme("Darcula")` load the attributes and `verifyPluginStructure` passes.
3. Low-contrast foreground colors make Compact code unreadable on Light (`#FFFFFF`) or Dark (`#1E1F22`/`#2B2B2B`) editors -> Task 1 tests compute WCAG contrast ratio (`>= 4.5:1`) for every foreground color in both XMLs.
4. Semantic pairs collapse visually (`BUILTIN_TYPE` vs `KEYWORD`, `LEDGER_WRITE` vs `LEDGER_USAGE`, `WITNESS_CALL` vs `CIRCUIT_CALL`) -> Task 1 tests assert distinct visual attributes (`FOREGROUND` / `FONT_TYPE` / `EFFECT_TYPE`) for each pair.
5. Non-standard XML value schema breaks IntelliJ's `AbstractColorsScheme` parser or user overrides -> Task 1 tests verify cloned editable scheme overrides take precedence over bundled defaults.

---

### Task 1: Failing Integration Tests for Bundled Light & Dark Default Color Schemes

**Files:**
- Create: `src/test/java/dev/verloren/midnight/highlighter/CompactDefaultColorSchemesTest.java`

**Interfaces:**
- Consumes: `CompactHighlighterColors.*` (`TextAttributesKey` external names), `CompactHighlighterColors.DESCRIPTORS`, `EditorColorsManager.getInstance().getScheme("Default" | "Darcula")`
- Produces: `CompactDefaultColorSchemesTest` verifying scheme loading, key validity, WCAG contrast, semantic distinction, and editable scheme overrides

- [x] **Step 1: Write the failing test `CompactDefaultColorSchemesTest`**

Create `src/test/java/dev/verloren/midnight/highlighter/CompactDefaultColorSchemesTest.java` with tests:
- `testLightAndDarkSchemeResourcesLoadAndMatchDefinedKeys()`: parses `colorSchemes/CompactDefault.xml` and `colorSchemes/CompactDarcula.xml` from classpath, asserts both exist and every `<option name="...">` belongs to the external names in `CompactHighlighterColors.DESCRIPTORS`.
- `testEditorColorsManagerAppliesDistinctColorsForDefaultAndDarcula()`: queries `EditorColorsManager.getInstance().getScheme("Default")` and `getScheme("Darcula")`, asserting non-null foreground colors for `BUILTIN_TYPE`, `STRUCT_DECLARATION`, `ENUM_DECLARATION`, `TYPE_REFERENCE`, `TYPE_PARAMETER`, `CIRCUIT_DECLARATION`, `CIRCUIT_CALL`, `WITNESS_DECLARATION`, `WITNESS_CALL`, `BUILTIN_FUNCTION`, `PARAMETER_DECLARATION`, `LOCAL_VARIABLE_DECLARATION`, `LEDGER_DECLARATION`, `LEDGER_USAGE`, `LEDGER_WRITE`, and asserting:
  - `BUILTIN_TYPE` attributes differ from `KEYWORD`
  - `LEDGER_WRITE` attributes differ from `LEDGER_USAGE` (and have `EFFECT_TYPE` underline / bold)
  - `WITNESS_DECLARATION` / `WITNESS_CALL` attributes differ from `CIRCUIT_DECLARATION` / `CIRCUIT_CALL`
  - `STRUCT_DECLARATION` and `TYPE_REFERENCE` have explicit non-default foreground colors (not null / not plain `#000000` in Default or `#BCBEC4` in Darcula)
- `testAllSchemeForegroundColorsMeetWcagContrast()`: verifies every configured `FOREGROUND` hex color in `CompactDefault.xml` has contrast `>= 4.5` against `#FFFFFF` and every foreground in `CompactDarcula.xml` has contrast `>= 4.5` against both `#1E1F22` (Islands Dark) and `#2B2B2B` (Darcula).
- `testUserSchemeOverridesTakePrecedence()`: clones `"Default"` via `(EditorColorsScheme) scheme.clone()`, overrides `COMPACT_STRUCT_DECLARATION`, and asserts the cloned scheme returns the user override.

- [x] **Step 2: Run test to verify it fails (RED)**

Run: `powershell -ExecutionPolicy Bypass -File .\scripts\verify-patch.ps1 -TestPattern "dev.verloren.midnight.highlighter.CompactDefaultColorSchemesTest"`
Expected: FAIL (`CompactDefault.xml` / `CompactDarcula.xml` not found).

---

### Task 2: Bundle Light & Dark Color Scheme XMLs and Register in `plugin.xml`

**Files:**
- Create: `src/main/resources/colorSchemes/CompactDefault.xml`
- Create: `src/main/resources/colorSchemes/CompactDarcula.xml`
- Modify: `src/main/resources/META-INF/plugin.xml:232-235`
- Modify: `src/main/java/dev/verloren/midnight/highlighter/CompactHighlighterColors.java` *(align `LEDGER_WRITE` fallback with `REASSIGNED_LOCAL_VARIABLE` or keep consistent)*

**Interfaces:**
- Consumes: `COMPACT_*` external attribute key names from `CompactHighlighterColors`
- Produces: Registered `<additionalTextAttributes scheme="Default" file="colorSchemes/CompactDefault.xml"/>` and `<additionalTextAttributes scheme="Darcula" file="colorSchemes/CompactDarcula.xml"/>`

- [x] **Step 1: Create `src/main/resources/colorSchemes/CompactDefault.xml`**

Define Light-theme-harmonious attributes (all foregrounds verified `>= 4.5:1` on `#FFFFFF`) for:
- Types: `COMPACT_BUILTIN_TYPE` (`#007E8A`), `COMPACT_CONTRACT_DECLARATION` (`#9C4A1A`, bold), `COMPACT_STRUCT_DECLARATION` (`#9C4A1A`), `COMPACT_ENUM_DECLARATION` (`#9C4A1A`), `COMPACT_TYPE_ALIAS_DECLARATION` (`#007E8A`), `COMPACT_TYPE_REFERENCE` (`#9C4A1A`), `COMPACT_TYPE_PARAMETER` (`#007E8A`, italic)
- Keywords / Modifiers: `COMPACT_MODIFIER` (`#0033B3`, italic)
- Declarations & Calls: `COMPACT_MODULE_DECLARATION` (`#00627A`, bold), `COMPACT_IMPORTED_SYMBOL` (`#1D56B8`), `COMPACT_CIRCUIT_DECLARATION` (`#00627A`, bold), `COMPACT_CONSTRUCTOR_DECLARATION` (`#00627A`, bold), `COMPACT_CIRCUIT_CALL` (`#00627A`), `COMPACT_WITNESS_DECLARATION` (`#6B3FA0`, bold), `COMPACT_WITNESS_CALL` (`#6B3FA0`, italic), `COMPACT_BUILTIN_FUNCTION` (`#1D56B8`, italic)
- Variables, Parameters, Ledger State: `COMPACT_PARAMETER_DECLARATION` (`#23599A`), `COMPACT_PARAMETER_USAGE` (`#23599A`), `COMPACT_LOCAL_VARIABLE_DECLARATION` (`#1E6B52`), `COMPACT_LOCAL_VARIABLE_USAGE` (`#1E6B52`), `COMPACT_LOCAL_VARIABLE_WRITE` (`#1E6B52` + underline `EFFECT_TYPE=1`), `COMPACT_LEDGER_DECLARATION` (`#871094`, bold), `COMPACT_LEDGER_USAGE` (`#871094`), `COMPACT_LEDGER_WRITE` (`#B0004E`, bold + underline `EFFECT_TYPE=1`)
- Operators: `COMPACT_OPERATOR` (`#4A5568`)

- [x] **Step 2: Create `src/main/resources/colorSchemes/CompactDarcula.xml`**

Define Dark-theme-harmonious attributes (all foregrounds verified `>= 4.5:1` on `#1E1F22` and `#2B2B2B`) matching Islands Dark / Darcula:
- Types: `COMPACT_BUILTIN_TYPE` (`#4EC9B0`), `COMPACT_CONTRACT_DECLARATION` (`#E5C07B`, bold), `COMPACT_STRUCT_DECLARATION` (`#E5C07B`), `COMPACT_ENUM_DECLARATION` (`#E5C07B`), `COMPACT_TYPE_ALIAS_DECLARATION` (`#4EC9B0`), `COMPACT_TYPE_REFERENCE` (`#E5C07B`), `COMPACT_TYPE_PARAMETER` (`#16BAAC`, italic)
- Keywords / Modifiers: `COMPACT_MODIFIER` (`#CF8E6D`, italic)
- Declarations & Calls: `COMPACT_MODULE_DECLARATION` (`#56A8F5`, bold), `COMPACT_IMPORTED_SYMBOL` (`#7FB5FF`), `COMPACT_CIRCUIT_DECLARATION` (`#56A8F5`, bold), `COMPACT_CONSTRUCTOR_DECLARATION` (`#56A8F5`, bold), `COMPACT_CIRCUIT_CALL` (`#56A8F5`), `COMPACT_WITNESS_DECLARATION` (`#B98EFF`, bold), `COMPACT_WITNESS_CALL` (`#B98EFF`, italic), `COMPACT_BUILTIN_FUNCTION` (`#56C1D6`, italic)
- Variables, Parameters, Ledger State: `COMPACT_PARAMETER_DECLARATION` (`#9CDCFE`), `COMPACT_PARAMETER_USAGE` (`#9CDCFE`), `COMPACT_LOCAL_VARIABLE_DECLARATION` (`#7FD1AE`), `COMPACT_LOCAL_VARIABLE_USAGE` (`#7FD1AE`), `COMPACT_LOCAL_VARIABLE_WRITE` (`#7FD1AE` + underline `EFFECT_TYPE=1`, `EFFECT_COLOR=84868C`), `COMPACT_LEDGER_DECLARATION` (`#C77DBB`, bold), `COMPACT_LEDGER_USAGE` (`#C77DBB`), `COMPACT_LEDGER_WRITE` (`#F7768E`, bold + underline `EFFECT_TYPE=1`, `EFFECT_COLOR=F7768E`)
- Operators: `COMPACT_OPERATOR` (`#9DA0A8`)

- [x] **Step 3: Register `<additionalTextAttributes>` in `src/main/resources/META-INF/plugin.xml`**

Add `<additionalTextAttributes scheme="Default" file="colorSchemes/CompactDefault.xml"/>` and `<additionalTextAttributes scheme="Darcula" file="colorSchemes/CompactDarcula.xml"/>` right after `<colorSettingsPage .../>`.

- [x] **Step 4: Run `CompactDefaultColorSchemesTest` and all highlighter tests to verify GREEN**

Run: `powershell -ExecutionPolicy Bypass -File .\scripts\verify-patch.ps1 -TestPattern "dev.verloren.midnight.highlighter.*"`
Expected: PASS (all tests in `CompactDefaultColorSchemesTest`, `CompactColorSettingsPageTest`, `CompactSyntaxHighlighterTest`, `CompactHighlightingTest`, `CompactAdvancedHighlightingTest` green).

---

### Task 3: MCP Inspections, Multi-Gate Verification & State Synchronization

**Files:**
- Modify: `.ai/future-improvements/c-highlighter-default-color-schemes.md`
- Modify: `.ai/future-improvements/README.md`
- Modify: `.ai/decisions/ADR-024-semantic-syntax-highlighting-and-color-settings.md`
- Modify: `.ai/project-state.yaml`
- Modify: `.ai/context/current-state.md`
- Modify: `.ai/handoff.md`
- Modify: `CHANGELOG.md`

- [x] **Step 1: Run JetBrains MCP inspections & formatting**

Run `get_file_problems`, `lint_files`, and `reformat_file` on all new/modified Java and XML files; verify 0 errors and 0 warnings.

- [x] **Step 2: Execute IDE run configurations & full verification harness**

Run MCP `execute_run_configuration` for `CompactSyntaxHighlighterTest` and `CompactArchitectureTest`, then run:
`powershell -ExecutionPolicy Bypass -File .\scripts\verify-patch.ps1 -AllTests`
Expected: `build/verification-report.json` has `overall_status: "PASSED"`.

- [x] **Step 3: Synchronize documentation, state files, and user-facing `CHANGELOG.md`**

Update `c-highlighter-default-color-schemes.md` (status: Completed), `ADR-024`, `.ai/project-state.yaml`, `.ai/context/current-state.md`, `.ai/handoff.md`, and `CHANGELOG.md` (`## [Unreleased]`). Present results and request user approval before committing/merging to `master`.
