# Run-to-Error Caret Focus Polish & Core Refactorings

- **Status:** Planned (Highest ROI #5 — Execution Ergonomics & Editing Power)
- **Priority:** Medium–High (Run UX Fix + Safe Delete & Extract Variable / Circuit)
- **Risk:** Low–Medium (caret/focus coordination with Run ToolWindow; multi-reference AST rewrites for refactorings)
- **Target Components:**
  - [`CompactRunProfileState.java`](../../src/main/java/dev/verloren/midnight/run/CompactRunProfileState.java#L139-L149)
  - [`CompactConsoleFilter.java`](../../src/main/java/dev/verloren/midnight/run/CompactConsoleFilter.java)
  - [`CompactRefactoringSupportProvider.java`](../../src/main/java/dev/verloren/midnight/refactoring/CompactRefactoringSupportProvider.java)
  - `src/main/java/dev/verloren/midnight/refactoring/*` *(new Safe Delete / Extract Variable / Extract Circuit handlers)*
  - [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml) (`<refactoring.safeDeleteProcessor>`, `<refactoring.introduceVariableHandler>` / action registrations)
- **Related ADRs / Handoff:** [`ADR-015`](../decisions/ADR-015-run-configurations-and-gutter-markers.md), [`ADR-021`](../decisions/ADR-021-find-usages-and-rename-refactoring.md), [`.ai/handoff.md`](../handoff.md)

---

## 1. Problem Statement

Two developer-workflow gaps remain in execution ergonomics and daily refactoring:

1. **Run-to-Error Focus Race** ([`CompactRunProfileState.java:139-149`](../../src/main/java/dev/verloren/midnight/run/CompactRunProfileState.java#L139-L149)):
   When `compactc` compilation exits with a non-zero exit code, `firstError.navigate(project)` opens the failing file and moves the caret—however, IntelliJ's Run ToolWindow console activation can race and steal keyboard focus back from the editor.
2. **Limited Refactoring Beyond In-Place Rename** ([`CompactRefactoringSupportProvider.java`](../../src/main/java/dev/verloren/midnight/refactoring/CompactRefactoringSupportProvider.java)):
   Developers have Shift+F6 rename, `Find Usages`, and local unused-variable quick-fix removal, but lack **Safe Delete** (`Alt+Delete`) with usage warnings for `circuit`/`witness`/`struct`/`enum`/`type`/`ledger` declarations and **Extract Variable** (`Ctrl+Alt+V`) / **Extract Circuit** (`Ctrl+Alt+M`).

---

## 2. Proposed Improvements

### Part A: Compiler Run Auto-Caret Focus Polish
- In [`CompactRunProfileState.createProcessListener()`](../../src/main/java/dev/verloren/midnight/run/CompactRunProfileState.java#L128-L151), coordinate with `FileEditorManager.getInstance(project).openTextEditor(..., focusEditor = true)` and `IdeFocusManager` (or `ToolWindowManager` post-activation hook) so the navigated editor reliably keeps focus at the first compiler error coordinate without fighting the Run console.
- Ensure navigation happens only when `firstError != null`, never on cancelled user stops if unhelpful, and never blocks background process cleanup.

### Part B: Safe Delete (`Alt+Delete`)
- Implement `CompactSafeDeleteProcessorDelegate` (`com.intellij.refactoring.safeDelete.SafeDeleteProcessorDelegateBase`) registered via `<refactoring.safeDeleteProcessor>` in [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml).
- Reuse `ReferencesSearch` + `CompactFindUsagesProvider` to detect callers/type references across files before deletion (including `export { ... }` lists) and cleanly remove whole declarations inside `WriteCommandAction`.

### Part C: Extract Variable (`Ctrl+Alt+V`) & Extract Circuit (`Ctrl+Alt+M`)
- Wire `CompactRefactoringSupportProvider.getIntroduceVariableHandler()` (`const name = <expr>;`) and `getExtractMethodHandler()` (`circuit helper(...) : ReturnType { ... }`).
- Infer return/binding types via `CompactTypeInferenceUtil` (without introducing hardcoded `Void` defaults when inference returns `UNKNOWN`; omit or infer accurately per [`ADR-009`](../decisions/ADR-009-compact-type-system-grammar-alignment.md)).
- Auto-generate conflict-free names via [`CompactDeclarationNameGenerator`](../../src/main/java/dev/verloren/midnight/ide/templates/CompactDeclarationNameGenerator.java) and preserve `pure` / `disclose(...)` semantics when extracting code blocks into helper circuits.

---

## 3. Downstream Blast Radius

- **Run UX:** Improves every failed `compactc` run with zero impact on parser/type layers.
- **Refactorings:** Exercises existing PSI element factory (`CompactElementFactory`), formatter (`CompactFormattingModelBuilder`), resolve (`CompactResolveUtil`), and `SideEffectGuard` / preview safety.

---

## 4. Verification Plan When Implementing

1. **Part A:** Add unit tests covering `CompactRunProfileState` failure navigation behavior and verify live in `runIdeNoMtui` by running `Compile` on a failing `.compact` file and confirming immediate editor caret focus.
2. **Parts B & C:** Add headless fixture tests under `src/test/java/dev/verloren/midnight/refactoring/` for Safe Delete (unused vs referenced symbol conflict warning, cross-file reference check) and Extract Variable / Circuit (type inference, `WriteCommandAction` safety, formatting, and `PsiErrorElement` tolerance).
3. Run JetBrains MCP `get_file_problems` / `lint_files` and `.\scripts\verify-patch.ps1 -AllTests`.
