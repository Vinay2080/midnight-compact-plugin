# Global Skills Priority & Persisted Paths

Agents working in this repository MUST prioritize global workflow skills in `C:\Users\shaki\.gemini\config\skills\` before defaulting solely to project-local `.gemini/skills/`, and must discuss skill selection with the user before applying them on non-trivial tasks.

## 1. Pre-Task Alignment Protocol

1. **Global First**: Check the relevant global skill(s) below for planning, review, testing, debugging, safety, or output/focus style. Only pair project-local skills (`compact-architecture-guard`, `intellij-sdk-expert`, `safe-class-decomposer`, `verification-harness`, `srs-*`) when the task touches those project domains.
2. **Discuss Before Using**: Before launching non-trivial work, propose the matching skills (e.g., `writing-plans` + `the-fool`, or `review` + `verification-before-completion`, or mode skills `caveman` / `i-have-adhd`) and confirm with the user.
3. **Read Before Acting**: Read each selected skill's `SKILL.md` before following its workflow.

---

## 2. Priority Global Skills Registry

| Category | Skill | Exact Path |
| :--- | :--- | :--- |
| **Mode / Style** | `caveman` | `C:\Users\shaki\.gemini\config\skills\caveman\SKILL.md` |
| **Mode / Style** | `caveman-review` | `C:\Users\shaki\.gemini\config\skills\caveman-review\SKILL.md` |
| **Mode / Style** | `caveman-explore` | `C:\Users\shaki\.gemini\config\skills\caveman-explore\SKILL.md` |
| **Mode / Style** | `caveman-commit` | `C:\Users\shaki\.gemini\config\skills\caveman-commit\SKILL.md` |
| **Mode / Focus** | `i-have-adhd` | `C:\Users\shaki\.gemini\config\skills\i-have-adhd\SKILL.md` |
| **Skill Discipline** | `using-superpowers` | `C:\Users\shaki\.gemini\config\skills\using-superpowers\SKILL.md` |
| **Session State** | `context-save` | `C:\Users\shaki\.gemini\config\skills\context-save\SKILL.md` |
| **Session State** | `context-restore` | `C:\Users\shaki\.gemini\config\skills\context-restore\SKILL.md` |
| **Planning** | `brainstorming` | `C:\Users\shaki\.gemini\config\skills\brainstorming\SKILL.md` |
| **Planning** | `spec` | `C:\Users\shaki\.gemini\config\skills\spec\SKILL.md` |
| **Planning** | `writing-plans` | `C:\Users\shaki\.gemini\config\skills\writing-plans\SKILL.md` |
| **Planning** | `plan-eng-review` | `C:\Users\shaki\.gemini\config\skills\plan-eng-review\SKILL.md` |
| **Planning** | `plan-ceo-review` | `C:\Users\shaki\.gemini\config\skills\plan-ceo-review\SKILL.md` |
| **Planning** | `lean-build` | `C:\Users\shaki\.gemini\config\skills\lean-build\SKILL.md` |
| **Planning** | `gstack-plan` | `C:\Users\shaki\.gemini\config\skills\gstack-plan\SKILL.md` |
| **Review** | `review` | `C:\Users\shaki\.gemini\config\skills\review\SKILL.md` |
| **Review** | `gstack-review` | `C:\Users\shaki\.gemini\config\skills\gstack-review\SKILL.md` |
| **Review** | `code-reviewer` | `C:\Users\shaki\.gemini\config\skills\code-reviewer\SKILL.md` |
| **Red-Team** | `the-fool` | `C:\Users\shaki\.gemini\config\skills\the-fool\SKILL.md` |
| **Review** | `requesting-code-review` | `C:\Users\shaki\.gemini\config\skills\requesting-code-review\SKILL.md` |
| **Review** | `receiving-code-review` | `C:\Users\shaki\.gemini\config\skills\receiving-code-review\SKILL.md` |
| **Security** | `secure-code-guardian` | `C:\Users\shaki\.gemini\config\skills\secure-code-guardian\SKILL.md` |
| **Testing / QA** | `test-driven-development` | `C:\Users\shaki\.gemini\config\skills\test-driven-development\SKILL.md` |
| **Testing / QA** | `test-audit` | `C:\Users\shaki\.gemini\config\skills\test-audit\SKILL.md` |
| **Testing / QA** | `qa` | `C:\Users\shaki\.gemini\config\skills\qa\SKILL.md` |
| **Testing / QA** | `qa-only` | `C:\Users\shaki\.gemini\config\skills\qa-only\SKILL.md` |
| **Verification** | `build-check` | `C:\Users\shaki\.gemini\config\skills\build-check\SKILL.md` |
| **Verification** | `verification-before-completion` | `C:\Users\shaki\.gemini\config\skills\verification-before-completion\SKILL.md` |
| **Verification** | `verify-and-stop` | `C:\Users\shaki\.gemini\config\skills\verify-and-stop\SKILL.md` |
| **Debugging** | `investigate-first` | `C:\Users\shaki\.gemini\config\skills\investigate-first\SKILL.md` |
| **Debugging** | `systematic-debugging` | `C:\Users\shaki\.gemini\config\skills\systematic-debugging\SKILL.md` |
| **Debugging** | `debugging-code` | `C:\Users\shaki\.gemini\config\skills\debugging-code\SKILL.md` |
| **Implementation** | `executing-plans` | `C:\Users\shaki\.gemini\config\skills\executing-plans\SKILL.md` |
| **Implementation** | `surgical-patch` | `C:\Users\shaki\.gemini\config\skills\surgical-patch\SKILL.md` |
| **Implementation** | `safe-refactor` | `C:\Users\shaki\.gemini\config\skills\safe-refactor\SKILL.md` |
| **Git / Isolation** | `using-git-worktrees` | `C:\Users\shaki\.gemini\config\skills\using-git-worktrees\SKILL.md` |
| **Git / Finish** | `finishing-a-development-branch` | `C:\Users\shaki\.gemini\config\skills\finishing-a-development-branch\SKILL.md` |
| **Parallelism** | `dispatching-parallel-agents` | `C:\Users\shaki\.gemini\config\skills\dispatching-parallel-agents\SKILL.md` |
| **Parallelism** | `subagent-driven-development` | `C:\Users\shaki\.gemini\config\skills\subagent-driven-development\SKILL.md` |
| **Safety** | `careful` | `C:\Users\shaki\.gemini\config\skills\careful\SKILL.md` |
| **Safety** | `freeze` | `C:\Users\shaki\.gemini\config\skills\freeze\SKILL.md` |
| **Safety** | `unfreeze` | `C:\Users\shaki\.gemini\config\skills\unfreeze\SKILL.md` |
| **Safety** | `guard` | `C:\Users\shaki\.gemini\config\skills\guard\SKILL.md` |

Full index (including built-in and specialized skills): `C:\Users\shaki\.gemini\config\skills\README.md`
