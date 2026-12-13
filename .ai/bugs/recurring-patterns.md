# Recurring Bug Patterns & Escalation Ladder

This ledger tracks recurring failure modes across debugging incidents in `.ai/bugs/` and governs their escalation into permanent automated enforcement gates.

---

## 1. The 3-Tier Escalation Ladder

```text
Level 1: Single Incident
  └── Action: Document in .ai/bugs/YYYY-MM-DD-*.md
  └── Action: Add unit regression test to project test suite.

Level 2: Recurrence (2 Occurrences of the Same Pattern)
  └── Action: Mark as "Emerging Anti-Pattern" in this ledger.
  └── Action: Add targeted path rule in .agents/rules/*.rules.md.
  └── Action: Add property-based / edge-case stress test.

Level 3: Chronic Anti-Pattern (>= 3 Occurrences)
  └── Action: Propose deterministic IntelliJ inspection or Qodana rule.
  └── Action: Elevate invariant to root AGENTS.md.
  └── Action: Create refactor ticket to eliminate pattern structurally.
```

---

## 2. Active Pattern Tracker

### Pattern PAT-001: EDT UI Freeze / Threading Inversion
- **Category:** Threading & Concurrency
- **Occurrences:** 3 incidents
  1. `2026-09-16-caret-freeze-on-spacebar.md` (EDT slow indexing)
  2. `2026-09-16-annotator-trailing-space-caret-jump.md` (Annotator whitespace stripping on EDT)
  3. `2026-09-16-external-annotator-lag-and-stale-underlines.md` (Synchronous process execution)
- **Root Cause:** Executing disk I/O, regex indexing, or process waiting directly on the Event Dispatch Thread (EDT).
- **Escalation Level:** **Level 3 (Chronic Anti-Pattern)**
- **Enforcement:**
  - Invariant enshrined in `AGENTS.md` Section 6 and `.agents/rules/threading.rules.md`.
  - Qodana inspection enabled for EDT blocking calls.

### Pattern PAT-002: Autocompletion Scope Leakage & Suppression
- **Category:** Completion & Live Templates
- **Occurrences:** 4 incidents
  1. `2026-09-16-comment-completion-suppression.md` (Completions in comments)
  2. `2026-09-16-template-type-completion-suppression.md` (Suppression in live template navigation)
  3. `2026-09-16-sized-type-completion-angle-brackets.md` (Angle bracket auto-insertion)
  4. `2026-09-18-completion-return-value-declaration-filtering.md` (Return statement variable filtering)
- **Root Cause:** Missing `psiElement().inside(...)` pattern matching guards in `CompactCompletionContributor`.
- **Escalation Level:** **Level 3 (Chronic Anti-Pattern)**
- **Enforcement:**
  - Structural pattern matching mandatory in all completion contributors.
  - Test suites in `CompactCompletionTest` require negative assertions for comment and string scopes.

### Pattern PAT-003: SideEffectGuard Violation in Quick-Fix Previews
- **Category:** Editor Intentions & Annotators
- **Occurrences:** 1 incident
  1. `2026-09-16-quickfix-preview-side-effect-guard.md` (INVOKE_LATER in preview)
- **Root Cause:** Invoking asynchronous EDT dispatch (`ApplicationManager.getApplication().invokeLater(...)`) during intention/quick-fix preview rendering.
- **Escalation Level:** **Level 1 (Single Incident - Resolved)**
- **Enforcement:**
  - Rule codified in `.agents/rules/inspections-annotators.rules.md`.

### Pattern PAT-004: False Positive Inspections on Complex Expressions
- **Category:** Semantic Analysis & Type Inference
- **Occurrences:** 3 incidents
  1. `2026-09-18-inspection-sealed-ledger-module-mutation.md` (Module scoping)
  2. `2026-09-18-inspection-ternary-return-type-mismatch.md` (Ternary expressions)
  3. `2026-12-13-dot-call-type-inference-false-positives.md` (Dot-method calls on Ledger ADTs, `Kernel`, external contracts, and generic type aliases)
- **Root Cause:** Inspecting syntactic leaf nodes without evaluating the enclosing AST container type, receiver expression, or module boundary.
- **Escalation Level:** **Level 3 (Chronic Anti-Pattern)**
- **Enforcement:**
  - Rule codified in `.agents/rules/psi-parser.rules.md`. All inspections must verify enclosing declaration context before flagging errors.
  - Structurally addressed for dot-calls at the PSI/type boundary via `CompactCallExprImpl` dot-call dispatch and `CompactLedgerAdtRegistry` (no hardcoded ADT workarounds in inspections).
  - *Level 3 Proposal (awaiting user approval before editing protected `AGENTS.md`):* Elevate container/receiver-aware expression evaluation invariant to root `AGENTS.md` and add a targeted ArchUnit/Checkstyle guard against raw `findChildOfType` callee/target lookups where generic parameter lists or dot operators can appear.

### Pattern PAT-005: Path Traversal & Unvalidated File Boundaries
- **Category:** File Operations & Security
- **Occurrences:** 2 incidents
  1. `2026-10-01-actions-create-file-safety-and-localization.md` (Directory traversal in file creation)
  2. `2026-10-14-version-manager-decomposition-and-zip-slip-guard.md` (Zip Slip path traversal during toolchain archive extraction)
- **Root Cause:** Trusting user input or zip entry names without canonical path normalization and destination containment validation.
- **Escalation Level:** **Level 2 (Emerging Anti-Pattern)**
- **Enforcement:**
  - All file path construction and archive unpack operations must normalize paths via `toPath().normalize()` and verify `targetPath.startsWith(destDirPath)`.

### Pattern PAT-006: Type Parameter Over-Generalization & Assignability Collapse
- **Category:** Semantic Analysis & Type Inference
- **Occurrences:** 2 incidents
  1. `2026-09-20-inspection-generic-struct-type-and-field-resolution.md` (Uninstantiated generic type assignability)
  2. `2026-10-23-type-hierarchy-variable-assignability.md` (Over-broad regex matching in `isTypeVariable` and loss of base type check in `isGenericAssignable`)
- **Root Cause:** Overly permissive regex matching or unconstrained unification in type parsing (`isTypeVariable`) and generic assignability treating nominal and primitive types as generic type variables, collapsing type distinctness across inspections and completion.
- **Escalation Level:** **Level 2 (Emerging Anti-Pattern)**
- **Enforcement:**
  - Rule codified in `.agents/rules/architecture.rules.md`. Type inference engines must strictly separate builtin primitives, nominal struct/enum types, and generic type parameters with explicit whitelist/exclusion guards.

### Pattern PAT-007: Reference Repository Temporal Drag & Legacy SDK API Bleed
- **Category:** Architecture & Platform SDK Compliance
- **Occurrences:** 1 incident
  1. `2026-10-31-run-console-filter-windows-paths-and-scheme-exceptions.md` (Copying 2017-era `FileUtil` from `intellij-rust`)
- **Root Cause:** Adopting legacy IntelliJ SDK imports from historical reference plugins (authored 2015–2018) without filtering against modern SDK 2025.1+ guidelines or checking internal repository precedent.
- **Escalation Level:** **Level 1 (Single Incident - Resolved & Guarded)**
- **Enforcement:**
  - ArchUnit test `CompactArchitectureTest.testBannedLegacyApiInvariants` enforces zero `FileUtil` dependencies in `run..` at the bytecode level.
  - Pre-flight import check in `scripts/verify-patch.ps1` Gate 1b.
  - "The Reference Age Invariant" and "Peer Grep Precedence" codified in `.agents/rules/architecture.rules.md`.

### Pattern PAT-008: External CLI Process Buffer Desynchronization & Context-Free Path Resolution
- **Category:** External Process & Console Integration
- **Occurrences:** 2 incidents
  1. `2026-09-16-external-annotator-lag-and-stale-underlines.md` (External annotator CLI execution and VFS file mapping)
  2. `2026-11-02-run-hyperlink-resolution-and-document-sync.md` (Run profile state missing `saveAllDocuments()` and console filter failing on bare/subdirectory paths)
- **Root Cause:** External CLI compilers execute against files on disk and emit relative/bare paths according to compiler working directories. Omitting synchronous `saveAllDocuments()` causes coordinate drift between in-memory `Document` buffers and compiler diagnostics, while context-free console filters fail to resolve files located in nested project subdirectories.
- **Escalation Level:** **Level 2 (Emerging Anti-Pattern)**
- **Enforcement:**
  - All run states and actions invoking external tools must flush dirty buffers (`FileDocumentManager.getInstance().saveAllDocuments()`) prior to launching process.
  - Console filters must accept target execution context and implement multi-tier resolution (target-relative, project-relative, and iterative tree fallback).

### Pattern PAT-009: UTF-16 Surrogate Pair Splitting Across Lexer, Highlighter & Indexer Scanners
- **Category:** Lexical Analysis, Highlighting & Indexing
- **Occurrences:** 2 incidents
  1. `2026-12-07-lexer-upstream-parity-and-version-validation.md` (`CompactLexer` UTF-16 `char` identifier predicates truncating supplementary code points)
  2. `2026-12-08-words-scanner-and-escape-lexer-surrogate-handling.md` (`DefaultWordsScanner.stripWords()` dropping non-BMP identifiers from `IdIndex`, and `CompactStringEscapeLexer` splitting surrogate pairs on invalid escapes)
- **Root Cause:** Scanning character streams or token slices using 16-bit `char` predicates (`Character.isLetter(char)`, `Character.isJavaIdentifierStart(char)`) or advancing by `+ 1` without checking `Character.isHighSurrogate` / `Character.isLowSurrogate` within bounded sub-slice limits.
- **Escalation Level:** **Level 2 (Emerging Anti-Pattern)**
- **Enforcement:**
  - All lexers, layered sub-lexers, and word scanners must use bounded `codePointAt(text, index, limit)` helpers and advance by `Character.charCount(cp)`.
  - Fuzz and integration suites (`CompactLexerPhase3Test`, `CompactSyntaxHighlighterTest`, `CompactFindUsagesTest`) require supplementary surrogate pairs (`\uD835\uDC1A`) and split-surrogate sub-slice boundary assertions.

