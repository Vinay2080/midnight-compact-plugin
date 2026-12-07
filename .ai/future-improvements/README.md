# Future Improvements Backlog

> **Purpose**: Lightweight backlog of planned, non-urgent optimizations, parity refinements, and architectural improvements identified during code exploration and review.  
> **Scope**: Safe, self-contained ideas to pick up when time permits—each document records **what** to change, **why** it helps, **blast radius / downstream impact**, and **verification steps**.

---

## Index

| Topic | Subsystem | Priority | Risk | Document |
| :--- | :--- | :--- | :--- | :--- |
| **Lexer Performance & Upstream Parity** *(Completed)* | `dev.verloren.midnight.lexer` | Low / Medium | Low (if token stream is unchanged) | [`lexer-optimizations-and-parity.md`](lexer-optimizations-and-parity.md) |

---

## Guidelines When Picking Up an Item

1. **Follow [`AGENTS.md`](../../AGENTS.md) Step 0**: Work on a dedicated `ai/<task-slug>` branch or worktree—never directly on `master`.
2. **Check Downstream Consumers First**: Verify which subsystems (parser, highlighter, Find Usages `DefaultWordsScanner`, rename validator) consume the changed API or behavior.
3. **Verify Before & After**: Run JetBrains MCP inspections (`get_file_problems`, `lint_files`) and targeted tests (`LexerTest`, `CompactArchitectureTest`, etc.) before considering an item done.
