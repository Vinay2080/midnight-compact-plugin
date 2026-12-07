  # Project & Personal Agent Skills Guide

Quick-reference guide for the skills available inside **`midnight-plugin`** ([`.gemini/skills/`](./)) and globally (`C:\Users\shaki\.gemini\config\skills\`).

> [!NOTE]
> **Windows Junctions Note:** Global skills in `C:\Users\shaki\.gemini\config\skills\` include 10 regular directories (auto-loaded) and 116 NTFS junctions pointing to `C:\Users\shaki\.agents\skills\*`. If a junctioned skill is not auto-listed in `<skills>`, instruct the agent to read `<skill-name>/SKILL.md` directly by name/path, or materialize it as a regular folder.

---

## 1. The Core Engineering Loop: Concrete -> Break -> Implement -> Verify

Use this 4-stage pipeline for any non-trivial feature, bugfix, or infrastructure change in `midnight-plugin`:

| Stage | Goal | Recommended Skills |
| :--- | :--- | :--- |
| **1. Make It Concrete** | Turn intent into clear requirements, architecture, constraints, and step-by-step tasks. | `spec`, `writing-plans`, `plan-eng-review`, `lean-build` |
| **2. Try to Break It** | Challenge assumptions, run a pre-mortem, hunt edge cases, threading hazards, and regressions. | `the-fool`, `gstack-review` / `review`, `qa`, `test-audit` |
| **3. Implement** | Work in an isolated branch/worktree (`ai/<slug>`) with disciplined tests and minimal blast radius. | `using-git-worktrees`, `test-driven-development`, `surgical-patch`, `safe-refactor`, `executing-plans` |
| **4. Verify** | Prove it works with fresh MCP diagnostics and test output before claiming completion. | `verification-before-completion`, `verify-and-stop`, `verification-harness`, `requesting-code-review` |

---

## 2. Project-Local Skills (`.gemini/skills/`)

These skills live directly in `midnight-plugin` and should be used whenever working on the plugin:

### Architecture, Code & Verification
- **`compact-architecture-guard`** ([`SKILL.md`](./compact-architecture-guard/SKILL.md)) — Enforces plugin layer boundaries, dependency direction, generalization invariants, and modularity rules.
- **`intellij-sdk-expert`** ([`SKILL.md`](./intellij-sdk-expert/SKILL.md)) — Guides IntelliJ Platform SDK 2025.1+ threading (`ReadAction`, EDT `WriteCommandAction`), PSI lifecycles, and indexing.
- **`safe-class-decomposer`** ([`SKILL.md`](./safe-class-decomposer/SKILL.md)) — SOP for decomposing oversized classes into SRP delegates while preserving public APIs and zero regressions.
- **`verification-harness`** ([`SKILL.md`](./verification-harness/SKILL.md)) — Guides running and troubleshooting `verify-patch.ps1` and Gradle test gates (after JetBrains MCP diagnostics).

### Documentation, Reports & SRS
- **`documentation-and-adrs`** ([`SKILL.md`](./documentation-and-adrs/SKILL.md)) — Records ADRs and updates project documentation when changing APIs or shipping features.
- **`docs-architect`** ([`SKILL.md`](./docs-architect/SKILL.md)) — Produces deep technical architecture documentation from the codebase.
- **`environment-setup-guide`** ([`SKILL.md`](./environment-setup-guide/SKILL.md)) — Guides developer environment setup and toolchain configuration.
- **`narrative-report-writer`** ([`SKILL.md`](./narrative-report-writer/SKILL.md)) — Authors chronological engineering/academic project reports with reproducibility steps.
- **`technical-report-writer`** ([`SKILL.md`](./technical-report-writer/SKILL.md)) — Authors technical research reports, benchmarks, and feasibility studies (IEEE/ACM standards).
- **`tutorial-engineer`** ([`SKILL.md`](./tutorial-engineer/SKILL.md)) — Creates step-by-step tutorials and hands-on guides from code.
- **`srs-writer`** / **`srs-reviewer`** / **`srs-updater`** / **`srs-diagram-designer`** — Authors, audits, updates, and diagrams IEEE 29148 Software Requirements Specifications.

---

## 3. Everyday Global Skills (The 20% You'll Use 80% of the Time)

Located in `C:\Users\shaki\.gemini\config\skills\`:

### Clarify & Plan ("Make It Concrete")
- **`brainstorming`** — Explore intent and design options before writing code for new features or behavior changes.
- **`spec`** — Convert vague ideas into a 5-phase executable specification.
- **`writing-plans`** — Create a concrete, step-by-step plan before modifying files.
- **`plan-eng-review`** — Lock down architecture, data flow, edge cases, and test strategy.
- **`lean-build`** — Keep new slices small and prevent overbuilding.

### Red-Team & Review ("Try to Break It")
- **`the-fool`** — Devil's advocate / pre-mortem / red-team audit of plans, assumptions, and evidence.
- **`gstack-review`** (or **`review`** / **`code-reviewer`**) — Diff/PR/branch review focused on real bugs, security, and regressions.
- **`qa`** / **`qa-only`** — Active bug-hunting (`qa` tests & fixes; `qa-only` reports).
- **`test-audit`** — Find weak, duplicate, or low-value tests.

### Investigate & Debug
- **`investigate-first`** — Evidence-ranked hypothesis investigation for unknown causes or flaky behavior before editing.
- **`systematic-debugging`** — Structured root-cause debugging before proposing fixes.
- **`debugging-code`** — Interactive step-through debugging (breakpoints, call stack, live state).

### Implement & Refactor Safely
- **`using-git-worktrees`** — Enforce branch/worktree isolation (aligned with `AGENTS.md` Step 0).
- **`test-driven-development`** — Red-green-refactor cycle for features and bugfixes.
- **`surgical-patch`** — Narrowest-layer fix with regression proof.
- **`safe-refactor`** — Structural cleanup bracketed by verification.
- **`executing-plans`** / **`subagent-driven-development`** — Disciplined execution of multi-step plans.
- **`dispatching-parallel-agents`** — Concurrent execution for 2+ independent tasks.

### Safety Guardrails
- **`careful`** — Warn before destructive commands.
- **`freeze`** / **`unfreeze`** — Restrict edits to a single target directory.
- **`guard`** — Combine destructive-command warnings with directory-scoped edits.

### Verify & Finish
- **`verification-before-completion`** — Require fresh observed verification output before any success claim.
- **`verify-and-stop`** — Validation-only pass without scope creep.
- **`build-check`** — Run checks and tests until green.
- **`requesting-code-review`** / **`receiving-code-review`** — Pre-merge review and rigorous evaluation of review feedback.
- **`finishing-a-development-branch`** — Clean integration/PR/cleanup workflow once checks pass.

---

## 4. Situational Global Skills

| Category | Skills | When to Use |
| :--- | :--- | :--- |
| **Security** | `secure-code-guardian` | Auth, input validation, OWASP Top 10, secrets/JWT/XSS/SQLi hardening. |
| **Migrations** | `migration` | Reversible schema, config, API, or dependency migrations needing rollback proof. |
| **Token / Context** | `caveman`, `caveman-explore`, `caveman-review`, `caveman-commit`, `context-save`, `context-restore` | Terse output, compressed diff reviews, saving/resuming long sessions. |
| **Web / UI** | `browse`, `playwright-skill`, `design-review`, `design-consultation` | Browser automation, E2E verification, or visual UI audits. |
| **Docs & Diagrams** | `document-generate`, `document-release`, `diagram` | Generating missing docs, release doc audits, or Excalidraw/SVG diagrams. |
| **Skill Authoring** | `writing-skills`, `write-skill`, `skill-repair`, `find-skills` | Creating, slimming, repairing, or finding skills. |

---

## 5. Quick Copy-Paste Prompt Recipes

- **Before building a `midnight-plugin` feature:**
  > "Use `spec`, `plan-eng-review`, `compact-architecture-guard`, and `the-fool` to make this concrete and try to break the plan before we touch code."
- **When fixing a bug:**
  > "Use `investigate-first`, `surgical-patch`, and `intellij-sdk-expert`, then verify with `verification-before-completion` and `verification-harness`."
- **When reviewing a branch/diff:**
  > "Run `gstack-review` and `the-fool` to try to break this diff and surface edge cases."
