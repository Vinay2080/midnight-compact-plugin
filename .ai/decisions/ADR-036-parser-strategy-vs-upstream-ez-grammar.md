# ADR-036: Parser Strategy Evaluation vs. Upstream `ez-grammar` Combinators

- **Status**: Accepted
- **Date**: 2026-11-29
- **Subsystem**: Lexer, Parser & PSI Core
- **Preceding ADRs**: [`ADR-001`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/decisions/ADR-001-handwritten-lexer-and-parser.md) (Handwritten Lexer & Recursive-Descent Parser Engine), [`ADR-009`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/decisions/ADR-009-compact-type-system-grammar-alignment.md) (Strict Alignment with Upstream Compact Type Grammar), [`ADR-028`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/decisions/ADR-028-prohibit-top-level-export-const-and-grammar-alignment.md) (Prohibit Top-Level Export Const & Strict Compact Grammar Alignment)

---

## 1. Context & Problem Statement

[`ADR-001`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/decisions/ADR-001-handwritten-lexer-and-parser.md) established why the plugin uses a handwritten recursive-descent parser instead of generated parsers (`Grammar-Kit` / `JFlex`). However, it did not document the nature of the **upstream Midnight compiler parser** ([`compact/compiler/parser.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss)) or evaluate whether the plugin should directly mirror or port the upstream parser's architecture.

Inspection of [`compact/compiler/parser.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss) and [`compact/third_party/compiler/ez-grammar.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/third_party/compiler/ez-grammar.ss) shows that the upstream compiler parser is a **Chez Scheme macro-compiled, non-deterministic monadic parser combinator** (`define-grammar`) with:
1. Compile-time `eliminate-left-recursion` and `left-factor` grammar transformations (`ez-grammar.ss:420-587`).
2. Full lazy-stream backtracking across alternatives (`++` enabled by `(first-match #f)` at `parser.ss:349`).
3. Pre-parse stripping of all `whitespace`, `line-comment`, and `block-comment` tokens (`parser.ss:1033-1037`).
4. Fail-fast termination on the first syntax error (`source-errorf`) with no recovery and direct Nanopass `Lparser` IR construction (`parser.ss:955-1007`).

Cross-checking the plugin codebase confirms that the plugin did **not** copy `parser.ss`'s `ez-grammar` combinator model; instead, it translated the grammar productions into a **handwritten `PsiBuilder` recursive-descent + precedence-climbing parser** ([`CompactParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParser.java)). This ADR formally records why porting `ez-grammar`-style backtracking combinators is unsuitable for an IntelliJ IDE plugin and codifies the long-term parser strategy and parity governance.

---

## 2. Decision Drivers & Constraints

1. **Lossless Concrete Syntax Tree (CST)**: IntelliJ PSI requires exact character offsets, whitespace, and comment nodes for formatting (`CompactFormattingModelBuilder`), folding, inlay hints, doc comments, and rename refactoring.
2. **Resilient Live-Keystroke Error Recovery**: Users edit incomplete files continuously (`circuit foo(`, `if (x`, missing `;`). Parsing must produce a usable PSI tree with localized `PsiErrorElement` markers so downstream declarations remain navigable.
3. **Zero UI/Background Thread Stalls**: Every parser loop must guarantee forward token progression (`startOffset` invariant) and predictable near-linear latency without exponential backtracking on malformed input.
4. **Compiler-Authoritative Semantics**: Batch compilation diagnostics are already provided asynchronously by `compactc` via [`CompactExternalAnnotator`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/annotator/CompactExternalAnnotator.java) (`ADR-016`), so the in-IDE parser does not need to duplicate compiler-grade Nanopass IR lowering.
5. **Modularity Budget**: All parser classes must stay within the $\le 400$-line / $\le 40$-line architectural budget ([`.agents/rules/architecture.rules.md`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.agents/rules/architecture.rules.md)).

---

## 3. Evaluated Options & Trade-Offs

### Option 1: Port `ez-grammar.ss` Monadic Backtracking Combinators to Java (Rejected)
Re-implement `ez-grammar.ss` combinators (`++`, `bind`, lazy streams, macro/DSL grammar rules) in Java to mirror `compact/compiler/parser.ss` structurally.
- **Pros**:
  - Close 1:1 structural correspondence with `parser.ss` productions.
  - Handles arbitrary syntactic ambiguity naturally via multi-branch backtracking.
- **Cons**:
  - **No error recovery**: Monadic `++` / `zero` combinators either succeed on a full parse (`parse-consumed-all?`) or collapse to an empty stream and report a single deepest failure token—unusable when half a file is mid-edit.
  - **Lossy vs. `PsiBuilder` mismatch**: `PsiBuilder` operates as an imperative cursor with paired `mark()` / `done()` / `rollbackTo()` frames; wrapping lazy backtracking streams around `PsiBuilder` creates high marker-allocation churn and backtracking overhead on invalid code.
  - **Difficult debugging & IntelliJ idioms**: Stack traces and loop-safety invariants become opaque compared to standard `PsiBuilder` delegates.

### Option 2: Generated Parser via Grammar-Kit (`.bnf`) or ANTLR (Rejected — Reaffirms ADR-001)
Generate the lexer/parser from a declarative `.bnf` or `.g4` grammar.
- **Pros**:
  - Single declarative grammar file; auto-generated PSI/element types.
- **Cons**:
  - Struggles with Compact's context-sensitive and lookahead-heavy constructs (`Bytes[...]` literal vs `Bytes<N>` type, `id<N>(...)` vs `id < N`, `(...) =>` lambdas vs parenthesized `expr-seq`, `for (const i of a..b)` vs `expr-seq`).
  - Brittle `recoverWhile` / `pin` tuning and build-time codegen complexity; explicitly prohibited by `AGENTS.md` Core Invariants and `ADR-001`.

### Option 3: Handwritten `PsiBuilder` Recursive Descent + Precedence Climbing + Targeted Rollback (Selected)
Maintain and evolve [`CompactParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParser.java) and its modular delegates, using `parser.ss` as the **grammar specification** while keeping `compactc` (`CompactExternalAnnotator`) as the authoritative semantic/syntax oracle.
- **Pros**:
  - Native lossless CST/PSI construction preserving comments, whitespace, and exact spans.
  - Granular local recovery (`TOP_LEVEL_RECOVERY`, `sync()`, `errorAndAdvance()`, `;` / `}` synchronization) keeps the rest of the file valid during typing.
  - Fast, deterministic linear-time execution with only bounded, isolated `rollbackTo()` speculation (`tryParseLambdaExpression` and generic `id<...>` call/struct literals in `CompactExpressionParser`).
  - Enforces mathematical anti-freeze loop guards (`builder.getCurrentOffset() == startOffset` checks).
- **Cons**:
  - Upstream grammar updates in `compact/compiler/parser.ss` must be translated manually into Java delegates.
  - Susceptible to subtle grammar/precedence drift (e.g., operator associativity or disallowed top-level constructs) unless tracked explicitly via parity audits.

---

## 4. Decision Outcome & Architecture

1. **Retain the Handwritten `PsiBuilder` Recursive-Descent Engine**: Do **not** port `ez-grammar` monadic backtracking combinators or switch to generated parsers.
2. **Treat `compact/compiler/parser.ss` as Grammar Ground Truth, Not Implementation Template**:
   - Production rules, keyword groups, and operator precedence levels are derived from `parser.ss`.
   - Runtime execution uses modular `PsiBuilder` delegates coordinated by [`CompactParserContext`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParserContext.java).
3. **Restrict Speculative Backtracking to Isolated Ambiguities**:
   - Only `tryParseLambdaExpression` ([`CompactExpressionParser.java:235-257`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java#L235-L257)) and `id<...>` generic arguments in `parseReferenceLikeExpression` ([`CompactExpressionParser.java:263-272`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java#L263-L272)) may use `PsiBuilder.Marker.rollbackTo()`.
4. **Track Parity & Known Divergences in `.ai/context/`**:
   - Maintain [`parser-parity-and-design.md`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/context/parser-parity-and-design.md) as the living map of delegate coverage and known parity differences (such as `/` and `%` in `CompactParserUtil`, `export const` parser tolerance vs `ADR-028`, relational associativity, unary `-`, and parenthesized pragma version expressions).

---

## 5. Compiler Ground Truth & Implementation Map

- **Upstream Compiler Sources**:
  - [`compact/compiler/parser.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss): `define-grammar Compact` (lines 348–953), `parse` (lines 955–1007), `parse-file/token-stream` (lines 1009–1037).
  - [`compact/third_party/compiler/ez-grammar.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/third_party/compiler/ez-grammar.ss): `eliminate-left-recursion` (lines 420–468), `left-factor` (lines 469–587), combinator runtime (`++`, `+++`, `bind`, `define-grammar`).
  - [`compact/compiler/lexer.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/lexer.ss): Token rules (lines 121–343).
- **Plugin Implementation**:
  - [`CompactParser.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParser.java) & [`CompactParserContext.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParserContext.java)
  - [`CompactDeclarationParser.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactDeclarationParser.java)
  - [`CompactStatementParser.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactStatementParser.java)
  - [`CompactExpressionParser.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java)
  - [`CompactTypePatternParser.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactTypePatternParser.java)
  - [`CompactPragmaParser.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactPragmaParser.java)
  - [`CompactImportExportParser.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactImportExportParser.java)
  - [`CompactParserUtil.java`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParserUtil.java)
- **Living Context Reference**:
  - [`.ai/context/parser-parity-and-design.md`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/context/parser-parity-and-design.md)

---

## 6. Consequences & Future Maintenance

- **Zero Breaking Changes**: Preserves all existing `CompactElementTypes`, PSI classes, and 775+ plugin tests.
- **Clear AI & Contributor Guidance**: Prevents future agents from attempting to rewrite `CompactParser` into a monadic combinator engine or `.bnf` generator.
- **Explicit Parity Discipline**: When upstream `compact/compiler/parser.ss` introduces new grammar forms or tightens syntax rules, changes must be audited against [`parser-parity-and-design.md`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/context/parser-parity-and-design.md) and covered by `ParsingTestCase` suites.
