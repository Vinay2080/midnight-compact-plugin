# Future Improvements Backlog

> **Purpose**: Lightweight backlog of planned, non-urgent optimizations, parity refinements, and architectural improvements identified during code exploration and review.  
> **Scope**: Safe, self-contained ideas to pick up when time permits—each document records **what** to change, **why** it helps, **blast radius / downstream impact**, and **verification steps**.

---

## Top 5 Highest-ROI Planned Features (Ordered by Impact vs. Effort)

| Rank | Feature | Subsystem | Priority | Risk | Document |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **#1** | **Static & Semantic Inspections Parity** *(Call-site/struct checks, `const` immutability, multi-hop `disclose`, control flow, Ledger ADTs)* | `dev.verloren.midnight.inspection` | High | Medium (`PsiErrorElement` & `UNKNOWN` guards required) | [`p-1-semantic-inspections-parity.md`](p-1-semantic-inspections-parity.md) |
| **#2** | **ZK Security & Runtime Pitfall Lints** *(Unchecked `Map.lookup`, `Uint` underflow + fix, `ownPublicKey()` auth, witness `assert` leaks, `proof: false`)* | `dev.verloren.midnight.inspection.security` | High | Low–Medium (advisory `WARNING` / `WEAK_WARNING` lints) | [`p-2-security-and-pitfall-inspections.md`](p-2-security-and-pitfall-inspections.md) |
| **#3** | **Project View Error Underlining** *(`ProblemHighlightFilter` + `WolfTheProblemSolver` red wavy tree underlines)* | `dev.verloren.midnight.editor`, `annotator` | High *(Quick Win)* | Low (platform extension point + daemon restart sync) | [`p-3-project-view-error-highlighting.md`](p-3-project-view-error-highlighting.md) |
| **#4** | **`StubIndex` & Cached Cross-File Resolution** *(`CompactStubIndex`, `CachedValuesManager`, faster Go-to-Symbol & `CompactResolveUtil` cleanup)* | `dev.verloren.midnight.stubs`, `resolve` | High | Medium–High (stub versioning & dumb-mode safety) | [`p-4-stub-indexing-and-cached-resolve.md`](p-4-stub-indexing-and-cached-resolve.md) |
| **#5** | **Run-to-Error Focus Polish & Core Refactorings** *(Console-vs-editor focus fix, Safe Delete, Extract Variable / Circuit)* | `dev.verloren.midnight.run`, `refactoring` | Medium–High | Low–Medium (`WriteCommandAction` & preview-safe rewrites) | [`p-5-run-focus-and-core-refactorings.md`](p-5-run-focus-and-core-refactorings.md) |

---

## Completed Items

| Topic | Subsystem | Priority | Risk | Document |
| :--- | :--- | :--- | :--- | :--- |
| **Compact `0.36.x`/`0.37.0` Updates, `0.34.0`–`0.35.0` Audit & Dot-Call Typing Fix** *(Completed in `v1.6.0` — remaining nested `Map` taint & destructuring duplicate checks folded into `p-1`)* | `version`, `psi`, `inspection`, `highlighter`, `stdlib` | High | Medium (cross-cutting stdlib, dot-call PSI & inspection updates) | [`c-compact-version-updates-and-parity.md`](c-compact-version-updates-and-parity.md) |
| **Toolchain Panel Sync, Downloads & Unknown Pragma Guard** *(Completed in `v1.6.0` — `dfea0c6`, `759d4de`, `68734c6`)* | `toolwindow`, `version`, `inspection`, `psi` | High | Low–Medium (`DaemonCodeAnalyzer` restart, release API & SemVer parity) | [`c-toolchain-panel-sync-and-import-validation.md`](c-toolchain-panel-sync-and-import-validation.md) |
| **Default Light & Dark Color Schemes** *(Completed on `ai/highlighter-default-color-schemes`)* | `dev.verloren.midnight.highlighter` | Medium | Low (additive XML resources) | [`c-highlighter-default-color-schemes.md`](c-highlighter-default-color-schemes.md) |
| **Lexer Performance & Upstream Parity** *(Completed)* | `dev.verloren.midnight.lexer` | Low / Medium | Low (if token stream is unchanged) | [`c-lexer-optimizations-and-parity.md`](c-lexer-optimizations-and-parity.md) |

---

## Guidelines When Picking Up an Item

1. **Follow [`AGENTS.md`](../../AGENTS.md) Step 0**: Work on a dedicated `ai/<task-slug>` branch or worktree—never directly on `master`.
2. **Check Downstream Consumers First**: Verify which subsystems (parser, highlighter, Find Usages `DefaultWordsScanner`, rename validator) consume the changed API or behavior.
3. **Verify Before & After**: Run JetBrains MCP inspections (`get_file_problems`, `lint_files`) and targeted tests (`LexerTest`, `CompactArchitectureTest`, etc.) before considering an item done.
