---
name: narrative-report-writer
description: Author authoritative engineering and academic project reports that tell the complete chronological development story (challenges, architectural turning points, and breakthroughs) and provide foolproof, end-to-end reproducibility references for future users to recreate and verify the project from scratch.
---

# Narrative Report Writer & Reproducibility Skill

## Purpose
This skill guides the authoring, structuring, and enhancement of engineering and academic project reports (such as capstone dissertations, technical research reports, and systems documentation) to ensure they achieve two vital qualities often missing in standard documentation:
1. **The Engineering Narrative ("Telling the Story of What Happened"):** Documenting the authentic journey of discovery, the technical obstacles encountered, the critical architectural decision points (ADRs), and how iterative breakthroughs produced the final system.
2. **The Zero-Ambiguity Recreation Reference ("Future User Reproducibility"):** Providing an exhaustive, step-by-step reproduction guide and reference manual enabling any future engineer, researcher, or evaluator to clone, configure, build, test, and recreate the entire system and its experimental findings from scratch.

---

## 1. The Engineering Narrative Framework

A technical report should not read as a static inventory of classes, methods, and configurations. It must communicate **causality**, **iteration**, and **architectural reasoning**.

### 1.1 The Technical Narrative Arc
Every major subsystem or chapter should follow a five-stage engineering narrative structure:

```
[Context & Baseline] ──> [Roadblock & Conflict] ──> [Deliberation & ADR] ──> [Breakthrough] ──> [Validation]
```

1. **Context & Baseline (The Starting Premise):**
   - What was the initial engineering assumption or standard convention?
   - What baseline technology was evaluated (e.g., standard LSP daemon, Grammar-Kit generated parser, default status bar widget)?
2. **Roadblock & Conflict (What Broke / Why Naive Approaches Failed):**
   - What real-world constraint or edge case emerged?
   - *Example:* "Under IntelliJ Platform SDK 2025.1, the LSP process introduced 140ms IPC round-trip latency and out-of-sync document race conditions during rapid typing."
   - What specific failure modes (EDT thread freezes, memory allocations, PSI contract violations) occurred?
3. **Deliberation & Architectural Decision (The Turning Point):**
   - What alternative strategies were debated?
   - What were the trade-offs (performance vs. implementation complexity vs. long-term maintenance)?
   - Explicitly cite the governing **Architecture Decision Record (ADR)**.
4. **The Breakthrough & Implementation:**
   - How did the engineering team solve the challenge?
   - Detailed technical explanation of the bespoke solution (e.g., transitioning to a 100% handwritten stateless lexer with Pratt precedence climbing).
5. **Empirical Validation:**
   - How was the fix verified?
   - Grounded metrics: test counts, latency reduction percentages, memory profile traces, and ArchUnit verification passes.

### 1.2 Transforming Descriptive Prose into Narrative Storytelling

| Anti-Pattern (Dry & Descriptive) | Narrative Pattern (Causal & Story-Driven) |
| :--- | :--- |
| *"Section 4.2 describes the Compact parser implementation using Pratt parsing."* | *"Early prototyping revealed that standard grammar generator tools failed to handle Compact's hybrid expression-statement syntax without producing excessive lookahead backtracking. In response, the team engineered a hand-crafted Pratt parser using precedence climbing, reducing worst-case parsing latency from $O(N^2)$ to deterministic $O(N)$ linear time."* |
| *"The plugin includes a tool window for compiling contracts."* | *"Initial versions embedded compilation triggers directly in the editor gutter; however, developer testing revealed that background compiler runs competed for UI write locks during active typing. This necessitated a architectural redesign (ADR-035), decoupling compilation into an independent background-managed tool window with asynchronous terminal logging and compiler card management."* |
| *"Ten inspections were written to flag errors."* | *"Zero-knowledge smart contracts present subtle vulnerabilities: accidental witness leaks to public ledger state permanently compromise user privacy. To eliminate this cognitive burden for developers, ten static semantic inspections were developed, continuously auditing PSI trees in real time and providing automated quick-fixes before contracts ever reach the on-chain compiler."* |

---

## 2. The Future-User Recreation & Reproducibility Blueprint

A primary failure of technical reports is lack of reproducibility. A future researcher or developer must have everything required to recreate the project identically.

### 2.1 The Reproducibility Package Structure
Every report must incorporate a dedicated **Recreation and Replication Manual** (either as an explicit chapter or formal Annexure/Appendix):

1. **Hardware & Operating Environment Specification:**
   - Tested host architectures: CPU architecture (x86_64, ARM64/Apple Silicon), physical RAM requirements, tested OS distributions (Windows 11, macOS Sequoia, Ubuntu Linux 24.04 LTS).
2. **Prerequisites & Toolchain Dependency Matrix:**
   - Exact JDK vendor and version (e.g., Eclipse Temurin JDK 21.0.4 or Amazon Corretto 21).
   - Gradle wrapper version (e.g., Gradle 8.10.2).
   - Target IntelliJ Platform SDK version (e.g., 2025.1.1 EAP / Community).
   - Node.js runtime and Compact compiler CLI versions (`@midnight-ntwrk/compactc`).
   - Git CLI version and line-ending requirements (`core.autocrlf`).
3. **Step-by-Step Reconstruction Runbook (Terminal Commands):**
   - Clean repository clone and directory navigation.
   - Environment verification commands (`java -version`, `javac -version`, `./gradlew --version`).
   - Compilation and packaging (`./gradlew build -x test`).
   - Automated unit and integration test suite execution (`./gradlew test`).
   - Static analysis and architectural enforcement check (`./gradlew checkstyleMain archUnitTest`).
   - Isolated sandbox runtime execution (`./gradlew runIde`).
4. **Sample Project Recreation Walkthrough:**
   - Step-by-step instructions for creating a test project, configuring a sample `.compact` contract, triggering compiler downloads in the tool window, executing compilation, and observing real-time inspection highlights and quick-fixes.
5. **Troubleshooting Matrix (Known Pitfalls & Resolutions):**
   - Explicit table mapping common replication errors (e.g., Gradle daemon locks, JDK version mismatches, Coroutine dispatch errors, Compact CLI binary execution permissions) to their verified resolution commands.

---

## 3. Standard LaTeX / Markdown Chapter Integration

### 3.1 Chapter Architecture
To seamlessly blend narrative depth with rigorous reproducibility, structure the document as follows:

- **Chapter 1: Introduction & Genesis:** The real-world problem, privacy in decentralized ledgers, the genesis of Midnight and Compact, why existing IDE ecosystems failed developers.
- **Chapter 2: Literature & Tooling Evolution:** The chronological evolution of smart contract development environments (Remix $\to$ Truffle/Hardhat $\to$ VSCode LSP $\to$ native JetBrains PSI engines); identifying the native IDE integration gap.
- **Chapter 3: Architectural Methodology & Design Decisions:** The overarching system architecture, accompanied by the rationale behind key architectural decision records (ADRs), Data Flow Diagrams (DFDs), and UML design artifacts.
- **Chapter 4: Implementation Journey & Subsystem Breakthroughs:** The chronological story of engineering each subsystem (Lexer $\to$ Parser $\to$ PSI Tree $\to$ Semantic Inspections $\to$ Compiler Virtualization Tool Window), emphasizing obstacles encountered and breakthroughs achieved.
- **Chapter 5: Empirical Results, Validation & Comparative Evaluation:** Empirical test results across the test harness (e.g., 717 test cases), memory and latency benchmarks, and comparative developer productivity evaluations.
- **Chapter 6: Lessons Learned, Conclusions & Future Scope:** Frank retrospective on architectural choices, technical debt addressed, and future expansion directions.
- **Annexure / Appendix (Recreation & Reproduction Manual):** Complete, executable, zero-ambiguity guide for future developers to set up, build, test, and recreate the entire environment.

---

## 4. The Report Quality & Narrative Audit Checklist

Before finalizing any report or chapter, run the following verification audit:

- [ ] **Chronological Coherence:** Does the chapter explain *how* and *why* the solution evolved into its current state, rather than just stating what exists?
- [ ] **Problem-Solution Pairing:** Is every major technical component introduced as a direct response to a concrete technical obstacle or failure mode?
- [ ] **Architectural Decision Tracing:** Are key decisions explicitly tied to ADRs and architectural rationale?
- [ ] **Zero-Ambiguity Reproduction:** Can a user with a fresh laptop follow the reproduction guide word-for-word and achieve a 100% clean build and test pass without asking for external help?
- [ ] **Exact Toolchain Versions:** Are all dependencies, runtimes, and libraries pinned with exact versions rather than generic labels?
- [ ] **Troubleshooting Coverage:** Are edge cases, OS-specific quirks (e.g., Windows pathing vs. POSIX), and failure recovery paths clearly documented?
- [ ] **Empirical Integrity:** Are all claims of performance, test counts, and latency supported by exact numbers and test telemetry?
