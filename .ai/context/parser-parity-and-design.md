# Parser Design, Upstream Comparison & Parity Reference

> **Purpose**: Authoritative reference for human developers and AI agents comparing the upstream Midnight compiler parser ([`compact/compiler/parser.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss)) with the IntelliJ plugin parser ([`CompactParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParser.java)).  
> **Related Decision**: [`ADR-036`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/decisions/ADR-036-parser-strategy-vs-upstream-ez-grammar.md) and [`ADR-001`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/decisions/ADR-001-handwritten-lexer-and-parser.md).

---

## 1. What Kind of Parser Does `compact/compiler/parser.ss` Use?

[`compact/compiler/parser.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss) is **not** a traditional LL(1)/LR table-driven parser or a handwritten imperative recursive-descent parser. It is a **Chez Scheme macro-compiled, non-deterministic monadic parser combinator** powered by [`compact/third_party/compiler/ez-grammar.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/third_party/compiler/ez-grammar.ss) (adapted from Cisco's `ez-grammar-test.ss`, rooted in Hutton & Meijer monadic parser combinators).

### Key Technical Traits of Upstream `parser.ss`
1. **Declarative `define-grammar` Macro (`ez-grammar.ss:329-1140`)**:
   - Grammar rules (`Compact`, `Program-element`, `Type`, `Statement`, `Expression`, etc.) are compiled at Scheme macro-expansion time into mutually recursive parser functions over lazy token streams (`streams.ss`).
2. **Automatic Grammar Rewriting (`ez-grammar.ss:420-587, 1064`)**:
   - `eliminate-left-recursion`: Automatically transforms left-recursive rules (such as `Expression5`, `Expression8`, `Version-expression`) into tail-recursive continuations.
   - `left-factor`: Automatically factors common rule prefixes (such as `if (...) stmt` vs `if (...) stmt else stmt`) to reduce exponential backtracking.
3. **Full Lazy-Stream Backtracking (`(first-match #f)`)**:
   - [`parser.ss:348-349`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L348-L349) sets `(options (html-directory "doc") (first-match #f))`.
   - Alternations compile to `++` (lazy stream append) rather than `+++` (ordered cut), exploring multiple matching branches lazily via backtracking.
4. **Lossy Token Filtering & Fail-Fast Error Model**:
   - [`parse-file/token-stream`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L1033-L1037) strips `whitespace`, `line-comment`, and `block-comment` before parsing.
   - [`parse`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L955-L1007) requires `parse-consumed-all?` and immediately aborts on the first syntax mismatch via `source-errorf` (`last-token-failures`) with **zero error recovery**.
5. **Direct AST/IR Construction + Docs Generation**:
   - Production receivers build Nanopass `Lparser` IR directly (`with-output-language`), and the exact same `define-grammar` specification generates `doc/compact-reference.mdx` and `doc/compact-keywords.mdx` ([`parser.ss:278-313, 1046-1072`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L1046-L1072)).

---

## 2. Did the Plugin Copy `parser.ss` As-Is?

**No.** The plugin did **not** port `ez-grammar.ss` or monadic backtracking combinators. Instead, it **translated the grammar rules and operator precedence** from `parser.ss` into an IntelliJ-native **handwritten deterministic recursive-descent + precedence-climbing parser** built on `PsiBuilder`.

| Dimension | Upstream (`compact/compiler/parser.ss`) | Plugin (`dev.verloren.midnight.parser.*`) |
| :--- | :--- | :--- |
| **Parsing Paradigm** | Macro-compiled monadic parser combinators (`ez-grammar.ss`) | Handwritten recursive descent + precedence climbing (`PsiBuilder`) |
| **Ambiguity Handling** | Global lazy-stream backtracking (`++`, `(first-match #f)`) | Deterministic lookahead (`lookAhead(1..2)`) + isolated `Marker.rollbackTo()` |
| **Whitespace & Comments** | Stripped before parsing (`stream-filter`) | Preserved as lossless CST/PSI tokens with exact byte/char offsets |
| **Incomplete / Broken Code** | Fail-fast (`source-errorf` on first error) | Local `PsiErrorElement` + synchronization (`TOP_LEVEL_RECOVERY`, `sync`, `errorAndAdvance`) |
| **Loop Safety** | N/A (immutable lazy streams) | Explicit `startOffset` advancement guard in `CompactParser` & loop bounds |
| **Output Artifact** | Nanopass `Lparser` -> `Lsrc` compiler IR | IntelliJ `ASTNode` / PSI tree (`CompactElementTypes`) |
| **Authoritative Error Oracle** | Self-contained | Delegates final batch compiler validation to `compactc` via `CompactExternalAnnotator` |

---

## 3. Plugin Parser Architecture Map

[`CompactParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParser.java) wires six focused delegates via [`CompactParserContext`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParserContext.java) to keep every file well under the 400-line modularity budget:

| Plugin Class | Upstream `parser.ss` Nonterminals Covered | Key Techniques |
| :--- | :--- | :--- |
| [`CompactParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParser.java) | `Compact (program)` | Top-level loop, `TOP_LEVEL_RECOVERY`, `startOffset` anti-freeze guard |
| [`CompactPragmaParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactPragmaParser.java) | `Pragma`, `Version-expression*` | `language_version` / `compiler_version` validation, tail recovery to `;` |
| [`CompactImportExportParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactImportExportParser.java) | `Include`, `Import-*`, `Export-declaration` | `import { a as b } from ... <...> prefix ...;`, `export { ... };` |
| [`CompactDeclarationParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactDeclarationParser.java) | `Program-element`, `Module`, `Struct`, `Enum`, `Contract*`, `Ledger`, `Witness`, `Constructor`, `Circuit`, `Type-declaration` | `export` modifier routing, `contract implements` vs `contract Name { ... }` lookahead |
| [`CompactStatementParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactStatementParser.java) | `Block`, `Statement`, `Statement0`, `Const-Binding` | `if/else`, `for (const i of a..b)` vs `for (const i of expr)`, `const`, `return` |
| [`CompactExpressionParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java) | `Expression-sequence`, `Expression`..`Term`, `Function`, `Tuple/Structure-argument` | Precedence climbing (`CompactParserUtil`), bounded `looksLikeLambdaExpression` + `rollbackTo()`, generic `id<...>` `rollbackTo()` |
| [`CompactTypePatternParser`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactTypePatternParser.java) | `Generic-*`, `*-parameter-list`, `Type`, `Type-reference`, `Type-size`, `Pattern*` | Builtin types (`Uint<N..M>`, `Bytes<N>`, `Opaque<"">`, `Vector<N, T>`), tuple/struct patterns |
| [`CompactParserUtil`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParserUtil.java) | Operator precedence (`Expression0`–`Expression6`) | `PREC_*` constants, `expect()`, `at()`, `sync()`, `errorAndAdvance()` |

---

## 4. Pros & Cons of the Plugin's Handwritten `PsiBuilder` Approach

### Advantages for IntelliJ IDEA
1. **Lossless CST & Exact Offsets**: Preserves whitespace and comments inside the PSI tree—mandatory for formatting (`CompactFormattingModelBuilder`), inspections, folding, inlay hints, and refactoring.
2. **Localized Error Recovery**: Syntax errors inside a statement or declaration emit a local `PsiErrorElement` and resynchronize at `;`, `}`, or declaration keywords without destroying downstream PSI symbols.
3. **Predictable Performance on Keystrokes**: Linear-time deterministic parsing with only two tiny, bounded `rollbackTo()` points (lambdas and generic `id<...>` call/struct literals), avoiding combinatorial backtracking stalls on incomplete code.
4. **Anti-Freeze Guarantees**: Explicit `startOffset` progression guards prevent infinite parser loops on arbitrary user input.

### Costs & Trade-offs
1. **Manual Grammar Synchronization**: Changes in upstream `compact/compiler/parser.ss` must be manually mirrored in `CompactTokenTypes`, `CompactLexer`, and the `Compact*Parser` delegates.
2. **Subtle Parity Drift Risk**: Without automated parity tests against `compact/examples/**/*.compact` and `parser.ss`, small differences in associativity, allowed tokens, or pragma syntax can accumulate.
3. **No Auto-Generated Docs/AST**: Unlike `define-grammar` in `parser.ss`, PSI wrappers (`CompactElementTypes`, `psi.impl.*`) and documentation providers are maintained separately.

---

## 5. Known Grammar Parity & Drift Inventory (Verified Snapshot)

Future maintainers and AI agents auditing parser alignment against [`compact/compiler/parser.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss) should account for the following verified differences:

1. **Division `/` and Modulo `%` Tokens in Precedence Table**:
   - **Plugin**: [`CompactParserUtil.binaryPrecedence`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactParserUtil.java#L77-L79) assigns `PREC_MULTIPLICATIVE` to `STAR`, `SLASH`, and `PERCENT`.
   - **Upstream**: [`parser.ss:784-786`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L784-L786) (`Expression6`) only accepts `#\*`; [`lexer.ss:300-303`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/lexer.ss#L300-L303) lexes `/` as `'binop`, and `%` is not in `lex` ([`lexer.ss:121-143`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/lexer.ss#L121-L143)).
   - **Impact**: Plugin parses `/` and `%` gracefully in expressions; `CompactExternalAnnotator` (`compactc`) remains the authority for rejecting unsupported operators.
2. **Top-Level `export const`**:
   - **Plugin**: [`CompactDeclarationParser.parseExportedDeclaration`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactDeclarationParser.java#L73-L76) still parses `export const ...;` and `parseStateOrRoutineElement` (lines 129–132) parses top-level `const ...;`.
   - **Upstream**: [`parser.ss:393-408`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L393-L408) (`Program-element`) excludes `const`—`const` is only valid in `Statement0` ([`parser.ss:688-692`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L688-L692)).
   - **Status**: Completion and intentions already forbid `export const` per [`ADR-028`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/.ai/decisions/ADR-028-prohibit-top-level-export-const-and-grammar-alignment.md); parser tolerance allows diagnostics/quick-fixes on malformed user code.
3. **Relational Operator Associativity (`<`, `<=`, `>=`, `>`)**:
   - **Plugin**: [`CompactExpressionParser.parseBinaryExpression`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java#L71-L91) parses relational operators left-associatively (`a < b < c`).
   - **Upstream**: [`parser.ss:768-773`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L768-L773) (`Expression3`) defines `expr4 op expr4` (non-associative).
4. **Unary Minus (`-`)**:
   - **Plugin**: [`CompactExpressionParser.parseUnaryExpression`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java#L94-L103) accepts both `!` and `-`.
   - **Upstream**: [`parser.ss:787-792`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L787-L792) (`Expression7`) only defines unary `#\!`.
5. **Parenthesized Pragma Version Expressions**:
   - **Plugin**: [`CompactPragmaParser.parseVersionExpression`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactPragmaParser.java#L32-L68) parses flat `&&`/`||` chains without grouping parentheses or operator precedence between `&&` and `||`.
   - **Upstream**: [`parser.ss:433-458`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss#L433-L458) defines `Version-expression` (`||`), `Version-expression0` (`&&`), and `version-term-parens` (`( version-expr )`).
6. **Permissive Type / Reference Recovery (`CompactTypePatternParser`)**:
   - **Plugin**: [`expectTypeName`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactDeclarationParser.java#L277-L283) accepts `BUILTIN_TYPE` in `type` alias names (for resilient error nodes), and [`parseType`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/src/main/java/dev/verloren/midnight/parser/CompactTypePatternParser.java#L222-L234) accepts `MAP`, `#id`, `NAT_LITERALS`, and `STRING_LITERAL` in type positions so ledger types like `Map<K, V>` and partial generic arguments parse cleanly without broken PSI trees.

---

## 6. Guidance for Future Changes

1. **Before changing parser behavior**: Check [`compact/compiler/parser.ss`](file:///C:/Users/shaki/IdeaProjects/midnight-plugin/compact/compiler/parser.ss) first to verify upstream grammar rules, then update the relevant `Compact*Parser` delegate.
2. **Keep `PsiBuilder` deterministic**: Never introduce unbounded backtracking or global `rollbackTo()` loops.
3. **Preserve incomplete-code resilience**: Every loop must check `!builder.eof()` and advance at least one token on unexpected input.
4. **Update this document & ADRs**: When resolving any drift item in Section 5 or adding new upstream language syntax (e.g., new Midnight language versions), update this file and record major parser decisions in `.ai/decisions/`.
