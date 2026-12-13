# Project View Error Underlining (`WolfTheProblemSolver` & `ProblemHighlightFilter`)

- **Status:** Planned (Highest ROI #3 — Quick Win & Visual Clarity)
- **Priority:** High (IDE Visual Feedback & Problem Discovery)
- **Risk:** Low (standard IntelliJ Platform extension point + existing daemon/external annotator pipeline)
- **Target Components:**
  - `src/main/java/dev/verloren/midnight/editor/CompactProblemHighlightFilter.java` *(new)*
  - `src/main/java/dev/verloren/midnight/annotator/CompactExternalAnnotator.java`
  - [`CompactProblemUtil.java`](../../src/main/java/dev/verloren/midnight/annotator/CompactProblemUtil.java)
  - [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml) (`<problemHighlightFilter>` + problem reporting integration)
- **Related ADRs / Handoff:** [`ADR-004`](../decisions/ADR-004-resilient-semantic-inspections-and-quick-fixes.md), [`ADR-016`](../decisions/ADR-016-asynchronous-external-annotator-pipeline.md), [`.ai/handoff.md`](../handoff.md)

---

## 1. Problem Statement

Currently, syntax errors, semantic inspection errors (`CompactTypeMismatch`, `CompactPragmaVersion`), and external `compactc` errors are shown only inside open editor tabs and the Problems tool window. In the left **Project** tool window tree, `.compact` files and their enclosing directories do **not** display red wavy error underlines like Java/Kotlin/TypeScript files do.

Integrating Compact files with IntelliJ's `ProblemHighlightFilter` and `WolfTheProblemSolver` surfaces broken contracts immediately across the entire project tree—even before opening every file.

---

## 2. Proposed Design

### Item P1: Register `CompactProblemHighlightFilter`
- Create `CompactProblemHighlightFilter` implementing `com.intellij.codeInsight.daemon.ProblemHighlightFilter` and register it in [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml) (`<problemHighlightFilter implementation="..."/>`).
- Return `true` for `.compact` files inside active project content roots so IntelliJ's daemon analysis and Project View problem decorator track Compact files consistently, while excluding read-only bundled `standard-library.compact` virtual stubs or excluded build directories.

### Item P2: Synchronize `WolfTheProblemSolver` State with Annotators & Compiler Runs
- Ensure `HighlightSeverity.ERROR` diagnostics from built-in inspections (`CompactTypeMismatchInspection`, `CompactPragmaVersionInspection`, parser errors) and [`CompactExternalAnnotator`](../../src/main/java/dev/verloren/midnight/annotator/CompactExternalAnnotator.java) propagate cleanly to `WolfTheProblemSolver.getInstance(project)`.
- In [`CompactProblemUtil.clearProblemsAndRestart`](../../src/main/java/dev/verloren/midnight/annotator/CompactProblemUtil.java#L72), verify `WolfTheProblemSolver.clearProblems(...)` / `DaemonCodeAnalyzer.restart(...)` clears stale red underlines in the Project View as soon as errors are fixed or compiler versions are switched.

### Item P3: Guard Intention Previews & Performance
- Never mutate `WolfTheProblemSolver` during `IntentionPreviewUtils.isIntentionPreviewActive()` sessions (preview-only `PsiFile` copies).
- Avoid synchronous project-wide file scans on EDT; rely on IntelliJ's incremental daemon passes and `ReadAction` checks.

---

## 3. Downstream Blast Radius

- **Zero Parser/Resolve Impact:** Purely UI / daemon problem reporting integration.
- **Project View Tree & Tabs:** Automatically enables error underlines on `.compact` editor tabs, Project View files, and ancestor package/folder nodes via IntelliJ's built-in `ProjectViewNodeDecorator`.

---

## 4. Verification Plan When Implementing

1. Add integration tests verifying `ProblemHighlightFilter.shouldHighlightFile(psiFile)` returns `true` for project `.compact` files and `false` for bundled stdlib/non-project files, and that `WolfTheProblemSolver.hasProblemFilesBeneath(project)` updates cleanly after fixes.
2. Run JetBrains MCP `get_file_problems` and `lint_files` on all touched files.
3. Run `.\scripts\verify-patch.ps1 -AllTests` and visually verify red wavy underlines in `runIdeNoMtui` on `AccessControl.compact` / intentionally broken `.compact` files.
