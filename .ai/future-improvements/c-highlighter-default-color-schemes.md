# Default Light & Dark Color Schemes for Compact Highlighting

- **Status:** Completed (`ai/highlighter-default-color-schemes`)
- **Priority:** Medium (UX & Readability)
- **Risk:** Low (additive XML resources; preserves all 53 `COMPACT_*` keys and user overrides)
- **Target Components:**
  - [`CompactHighlighterColors.java`](../../src/main/java/dev/verloren/midnight/highlighter/CompactHighlighterColors.java)
  - [`CompactSyntaxHighlighter.java`](../../src/main/java/dev/verloren/midnight/highlighter/CompactSyntaxHighlighter.java)
  - [`CompactColorSettingsPage.java`](../../src/main/java/dev/verloren/midnight/highlighter/CompactColorSettingsPage.java)
  - [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml)
  - [`CompactDefault.xml`](../../src/main/resources/colorSchemes/CompactDefault.xml)
  - [`CompactDarcula.xml`](../../src/main/resources/colorSchemes/CompactDarcula.xml)
- **Related ADR:** [`ADR-024`](../decisions/ADR-024-semantic-syntax-highlighting-and-color-settings.md)

---

## 1. Problem Statement

Although [`CompactHighlighterColors`](../../src/main/java/dev/verloren/midnight/highlighter/CompactHighlighterColors.java) defines **53 distinct `TextAttributesKey` entries**, the plugin ships **zero bundled color scheme overrides** (`<additionalTextAttributes>`). Every Compact key relies exclusively on `DefaultLanguageHighlighterColors.*` fallbacks.

Inspection of IntelliJ's built-in **`Islands Light`** (`themes/expUI/expUI_lightScheme.xml`) and **`Islands Dark`** (`themes/islands/IslandSchemeDark.xml`) schemes shows why `.compact` files render mostly plain out of the box:

1. **IntelliJ Leaves Most Base Semantic Keys Uncolored:**
   In both `Islands Light` and `Islands Dark`, the following fallback keys have no foreground color and inherit plain `IDENTIFIER` / `TEXT` (`#000000` in Light, `#BCBEC4` in Dark):
   - `CLASS_NAME` (`CONTRACT_DECLARATION`, `STRUCT_DECLARATION`, `ENUM_DECLARATION`)
   - `CLASS_REFERENCE` (`TYPE_REFERENCE`)
   - `INTERFACE_NAME` (`TYPE_ALIAS_DECLARATION`)
   - `PARAMETER` (`TYPE_PARAMETER`, `PARAMETER_DECLARATION`, `PARAMETER_USAGE`)
   - `LOCAL_VARIABLE` (`LOCAL_VARIABLE_DECLARATION`, `LOCAL_VARIABLE_USAGE`)
   - `GLOBAL_VARIABLE` (`LEDGER_DECLARATION`, `LEDGER_USAGE`, `LEDGER_WRITE`)
   - `FUNCTION_CALL` (`CIRCUIT_CALL`)
   - `OPERATION_SIGN` (`OPERATOR`)

2. **Distinct Compact Concepts Collapse to Identical Fallbacks:**
   - `KEYWORD`, `MODIFIER`, `RESERVED_KEYWORD`, `BUILTIN_TYPE`, and `BOOLEAN` all inherit `KEYWORD`.
   - `CIRCUIT_DECLARATION`, `WITNESS_DECLARATION`, and `CONSTRUCTOR_DECLARATION` all inherit `FUNCTION_DECLARATION` (and `#00627A` in `Islands Light` reads nearly black on white).
   - `LEDGER_DECLARATION`, `LEDGER_USAGE`, and `LEDGER_WRITE` all inherit `GLOBAL_VARIABLE`, so ledger mutations (`_totalSupply = ...`) do **not** visually stand out from reads by default—contrary to the auditability goal in [`ADR-024`](../decisions/ADR-024-semantic-syntax-highlighting-and-color-settings.md).
   - `MODULE_DECLARATION` and `IMPORTED_SYMBOL` inherit `IDENTIFIER`.

3. **Minor Mapping Gap:**
   - `COMPACT_RESERVED_KEYWORD` is registered in [`CompactHighlighterColors.DESCRIPTORS`](../../src/main/java/dev/verloren/midnight/highlighter/CompactHighlighterColors.java#L318), but [`CompactSyntaxHighlighter.getTokenHighlights`](../../src/main/java/dev/verloren/midnight/highlighter/CompactSyntaxHighlighter.java#L148-L303) never emits it.

---

## 2. Proposed Improvements

### Item 1: Add Bundled Light & Dark `<additionalTextAttributes>` Scheme XMLs
Create color scheme XML files under `src/main/resources/colorSchemes/` and register them in [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml):
- **Light schemes** (`scheme="Default"`, `scheme="Light"`, `scheme="IntelliJ Light"`): `colorSchemes/CompactDefault.xml`
- **Dark schemes** (`scheme="Darcula"`, `scheme="Dark"`, `scheme="Islands Dark"`, `scheme="Darcula Contrast"`, `scheme="High contrast"`): `colorSchemes/CompactDarcula.xml`

Prioritize clear, accessible contrast for Compact's ZK and smart-contract semantics:
1. **Types vs. Keywords:** Give `COMPACT_BUILTIN_TYPE` (`Field`, `Uint`, `Bytes`, `Boolean`, `Void`, `Counter`, etc.) a distinct type color separate from `COMPACT_KEYWORD` / `COMPACT_MODIFIER`.
2. **User-Defined Types:** Style `COMPACT_STRUCT_DECLARATION`, `COMPACT_ENUM_DECLARATION`, `COMPACT_CONTRACT_DECLARATION`, `COMPACT_TYPE_ALIAS_DECLARATION`, `COMPACT_TYPE_REFERENCE`, and `COMPACT_TYPE_PARAMETER` so type signatures stand out from values.
3. **ZK Execution Boundaries (Circuit vs. Witness vs. Builtin):** Differentiate `COMPACT_CIRCUIT_DECLARATION` / `COMPACT_CIRCUIT_CALL`, `COMPACT_WITNESS_DECLARATION` / `COMPACT_WITNESS_CALL`, and `COMPACT_BUILTIN_FUNCTION` (`disclose`, `assert`, `persistentHash`, etc.).
4. **State Mutability Safety:** Highlight `COMPACT_LEDGER_DECLARATION` and `COMPACT_LEDGER_USAGE` distinctly from locals, and give `COMPACT_LEDGER_WRITE` (and `COMPACT_LOCAL_VARIABLE_WRITE`) a clear mutation indicator (e.g., bold or underline/background accent).
5. **Parameters & Modules:** Give `COMPACT_PARAMETER_DECLARATION` / `COMPACT_PARAMETER_USAGE` and `COMPACT_MODULE_DECLARATION` / `COMPACT_IMPORTED_SYMBOL` subtle distinction from plain identifiers.

### Item 2: Reconcile `COMPACT_RESERVED_KEYWORD`
- Either map reserved keywords in [`CompactSyntaxHighlighter`](../../src/main/java/dev/verloren/midnight/highlighter/CompactSyntaxHighlighter.java) if reserved keyword token types exist, or remove the dead descriptor entry if unused.

---

## 3. Downstream Blast Radius

- **User Customizations:** Any `COMPACT_*` attributes customized by users in **Settings → Editor → Color Scheme → Compact** continue to override the bundled defaults automatically.
- **Third-Party Themes:** Themes not inheriting `Default` or `Darcula` continue to fall back gracefully to `DefaultLanguageHighlighterColors`.
- **Zero Lexer/Parser/PSI Impact:** Purely visual XML attribute defaults; no changes to AST, resolve, or inspections.

---

## 4. Verification Plan When Implementing

1. Verify `<additionalTextAttributes>` registration and XML schema validity against IntelliJ Platform 2026.2+.
2. Visually inspect real `.compact` files and [`CompactColorSettingsPage`](../../src/main/java/dev/verloren/midnight/highlighter/CompactColorSettingsPage.java) preview under **Islands Light**, **Islands Dark**, **Darcula**, and **High Contrast** (checking WCAG contrast on both light and dark backgrounds).
3. Run JetBrains MCP checks (`get_file_problems`, `lint_files`) and automated highlighter tests:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\verify-patch.ps1 -TestPattern "dev.verloren.midnight.highlighter.*"
   ```
4. Verify plugin packaging and compatibility:
   ```powershell
   ./gradlew verifyPluginStructure
   ```
