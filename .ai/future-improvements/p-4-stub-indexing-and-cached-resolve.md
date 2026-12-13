# `StubIndex` & Cached Cross-File Resolution (`CompactStubIndex`)

- **Status:** Planned (Highest ROI #4 — Performance & Scale Milestone)
- **Priority:** High (Large-Repo Responsiveness & Instant Cross-File Navigation)
- **Risk:** Medium–High (requires careful stub serialization versioning, PSI-vs-stub consistency tests, and `CachedValuesManager` invalidation keys)
- **Target Components:**
  - `src/main/java/dev/verloren/midnight/stubs/*` *(new package: `CompactFileStub`, `CompactNamedStubElementType`, `CompactStubIndex`)*
  - [`CompactElementTypes.java`](../../src/main/java/dev/verloren/midnight/parser/CompactElementTypes.java) & [`CompactParserDefinition.java`](../../src/main/java/dev/verloren/midnight/parser/CompactParserDefinition.java)
  - [`CompactResolveUtil.java`](../../src/main/java/dev/verloren/midnight/resolve/CompactResolveUtil.java) (1,018 lines — candidate for caching + SRP decomposition)
  - [`CompactGotoClassContributor.java`](../../src/main/java/dev/verloren/midnight/navigation/CompactGotoClassContributor.java) & [`CompactGotoSymbolContributor.java`](../../src/main/java/dev/verloren/midnight/navigation/CompactGotoSymbolContributor.java)
  - [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml) (`<stubElementTypeHolder>`, `<stubIndex>`)
- **Related ADRs / Docs:** [`ADR-002`](../decisions/ADR-002-psi-based-single-file-resolution.md), [`ADR-020`](../decisions/ADR-020-symbol-navigation-and-type-declaration-provider.md), [`ENGINEERING_IMPROVEMENT_ROADMAP.md`](../../docs/engineering/ENGINEERING_IMPROVEMENT_ROADMAP.md)

---

## 1. Problem Statement

[`CompactResolveUtil.java`](../../src/main/java/dev/verloren/midnight/resolve/CompactResolveUtil.java) currently resolves symbols across `include` / `import` graphs and project files by walking full PSI ASTs (`PsiTreeUtil.findChildrenOfType(...)`). While fast on single-file contracts, large multi-file repositories (such as `compact-contracts`) incur repeated full-file parses during daemon highlighting, completion, **Go to Symbol** (`Ctrl+Alt+Shift+N`), **Go to Class** (`Ctrl+N`), and **Find Usages**.

Additionally, [`CompactResolveUtil.java`](../../src/main/java/dev/verloren/midnight/resolve/CompactResolveUtil.java) is 1,018 lines and relies on Checkstyle `FileLength`/`MethodLength` suppressions.

---

## 2. Proposed Improvements

### Item I1: `CachedValuesManager` for Included File & Exported Symbol Resolution
- Cache per-file exported `VALUE` / `TYPE` declaration maps and resolved `include` targets using `CachedValuesManager.getCachedValue(...)` keyed to `PsiModificationTracker.MODIFICATION_COUNT`.
- Enforce the memory-leak rule strictly: never store `PsiElement`, `PsiFile`, or `Project` in static fields.

### Item I2: `CompactStubIndex` for Top-Level & Module Declarations
- Introduce lightweight `IStubFileElementType` + `StubElement` types for indexable Compact declarations separated by namespace:
  - **Value index (`CompactValueIndex`)**: `circuit`, `witness`, `ledger`, top-level `const` / `module` exports.
  - **Type index (`CompactTypeIndex`)**: `contract`, `struct`, `enum`, `type` aliases, `module`.
- Keep stub tree creation lightweight and error-tolerant (`PsiErrorElement` safe); bump `getStubVersion()` whenever stub serialization format changes.

### Item I3: Index-Backed Global Navigation & Resolution
- Wire [`CompactGotoClassContributor`](../../src/main/java/dev/verloren/midnight/navigation/CompactGotoClassContributor.java) and [`CompactGotoSymbolContributor`](../../src/main/java/dev/verloren/midnight/navigation/CompactGotoSymbolContributor.java) to query `CompactStubIndex` instead of scanning every `.compact` file in project scope.
- Use `CompactStubIndex` in [`CompactResolveUtil`](../../src/main/java/dev/verloren/midnight/resolve/CompactResolveUtil.java) while strictly preserving `Namespace.VALUE` vs `Namespace.TYPE` isolation and innermost lexical shadowing.

### Item I4: Concurrent Cleanup of `CompactResolveUtil`
- While introducing indexed lookups, decompose [`CompactResolveUtil.java`](../../src/main/java/dev/verloren/midnight/resolve/CompactResolveUtil.java) into focused delegates (`CompactLocalScopeResolver`, `CompactImportIncludeResolver`, `CompactMemberResolver`) to eliminate its Checkstyle `FileLength`/`MethodLength` suppressions.

---

## 3. Downstream Blast Radius

- **Every Semantic Consumer Benefits:** Highlighting annotator, code completion, inspections, Go to Declaration, Find Usages, and Parameter Info all speed up without changing language semantics.
- **Dumb Mode Guard:** Index queries must respect IntelliJ `DumbService` / `IndexNotReadyException` gracefully (falling back or skipping during indexing).

---

## 4. Verification Plan When Implementing

1. Add stub serialization/deserialization round-trip tests (validating `PsiFile` tree vs stub-backed PSI parity across incomplete/malformed `.compact` code).
2. Run multi-file resolve, Go to Symbol, and Find Usages regression suites (`CompactResolveTest`, `CompactCrossFileResolveTest`, `CompactChooseByNameTest`, `CompactFindUsagesTest`).
3. Verify Checkstyle (including removing `CompactResolveUtil` suppressions if decomposed), ArchUnit (`CompactArchitectureTest` ensuring `psi` / `resolve` remain independent of UI/editor layers), JetBrains MCP `get_file_problems`/`lint_files`, and `.\scripts\verify-patch.ps1 -AllTests`.
