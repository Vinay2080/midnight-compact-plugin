# Static & Semantic Inspections Parity Backlog

- **Status:** Planned
- **Priority:** High (Compiler Parity & Instant In-Editor Diagnostics)
- **Risk:** Medium (requires careful `PsiErrorElement` & `UNKNOWN` type guards to avoid false positives during typing)
- **Target Components:**
  - `src/main/java/dev/verloren/midnight/inspection/*` (extending existing inspections + new `LocalInspectionTool` classes)
  - [`CompactTypeInferenceUtil.java`](../../src/main/java/dev/verloren/midnight/type/CompactTypeInferenceUtil.java)
  - [`CompactResolveUtil.java`](../../src/main/java/dev/verloren/midnight/resolve/CompactResolveUtil.java)
  - [`CompactDeclarationParser.java`](../../src/main/java/dev/verloren/midnight/parser/CompactDeclarationParser.java), [`CompactStatementParser.java`](../../src/main/java/dev/verloren/midnight/parser/CompactStatementParser.java), [`CompactExpressionParser.java`](../../src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java)
  - [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml) (for newly registered `<localInspection>` entries)
- **Related ADRs:** [`ADR-002`](../decisions/ADR-002-multi-file-symbol-resolution-and-split-namespaces.md), [`ADR-003`](../decisions/ADR-003-lightweight-structural-type-inference.md), [`ADR-004`](../decisions/ADR-004-resilient-semantic-inspections-and-quick-fixes.md), [`ADR-009`](../decisions/ADR-009-strict-alignment-with-upstream-compact-type-grammar.md)

---

## 1. Overview & Existing Baseline

Already implemented offline inspections (see [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml)):
- `CompactUnresolvedReferenceInspection` (unbound identifiers, imports, enum variants, struct fields)
- `CompactDuplicateDeclarationInspection` (same-scope redeclarations across `VALUE`/`TYPE` namespaces)
- `CompactTypeMismatchInspection` (`const` initializers, `return` values, `if`/ternary conditions & branches, relational `Uint` checks, binary/unary `Boolean` guards)
- `CompactPureCircuitInspection` (`emit`, `witness`, non-pure calls, `ledger` access in `pure` circuits)
- `CompactSealedFieldMutationInspection` (`sealed ledger` writes outside `constructor`/`module`)
- `CompactRecursiveCircuitInspection` (direct & mutual recursion)
- `CompactConstructorRestrictionInspection` (`emit` & cross-contract calls in `constructor`)
- `CompactUndisclosedWitnessInspection` (1-hop `witness` -> `ledger` assignment without `disclose(...)`)
- `CompactUnusedLocalVariableInspection`, `CompactPragmaVersionInspection`

This document tracks all **uncovered static/semantic compiler errors** from the Compact language specification and Midnight compiler runbooks so they can be implemented one by one.

---

## 2. Planned Items (Pick Up Incrementally)

### Group A: Scope, Mutability & Declaration Placement

#### Item A1: Reassigning Local `const` Variables
- **Rule:** Local `const` bindings are immutable and cannot be reassigned with `=`, `+=`, or `-=`.
- **Target:** New `CompactConstReassignmentInspection` (or in `CompactSealedFieldMutationInspection` refactored into assignment validation).
- **Check:** On `ASSIGN_EXPR`, resolve LHS reference; if it resolves to `CompactConstBindingImpl` or `CompactParameterImpl`, report an error (`Cannot reassign immutable 'const' variable`).
- **Blast Radius:** Low — must still allow `ledger` field assignments (`CompactLedgerDeclaration`).

#### Item A2: Referenced Before Assignment / Declaration
- **Rule:** Local `const` bindings cannot be referenced lexically before their declaration statement in a block.
- **Target:** `CompactResolveUtil` / new `CompactUseBeforeDeclarationInspection`.
- **Check:** For `CompactReferenceExprImpl` resolving to a `CompactConstBindingImpl` within the same enclosing callable, verify `target.getTextOffset() < ref.getTextOffset()` (excluding forward circuit/struct/type declarations which are hoistable).

#### Item A3: Invalid `const` Declaration Placement
- **Rule:**
  1. Top-level `const` bindings outside circuits/constructors are disallowed by the Compact compiler.
  2. Declaring `const` inside a single-statement branch without braces (`if (c) const x = 1;`, `for (...) const x = 1;`) is a static error (`const binding found in a single-statement context`).
- **Target:** `CompactDeclarationParser.parseStateOrRoutineElement` (currently accepts `CONST` at top level), `CompactStatementParser.parseIfStatement` / `parseForStatement`, or a dedicated syntactic/semantic inspection.
- **Note:** Decide whether to flag via inspection (recommended for error recovery) or strict parser error.

---

### Group B: Type System, Casts, `assert`, & Generics

#### Item B1: Call-Site Argument & Struct Literal Field Type Checking
- **Rule:** Arguments passed to `circuit` / `witness` calls and field values in `Struct { field: val }` literals must match the expected parameter/field types (including substituted generic type arguments).
- **Target:** [`CompactTypeMismatchInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspection.java).
- **Check:** Visit `CompactCallExprImpl` (arity + per-argument `argType.isAssignableTo(paramType)`) and `CompactStructLiteralExprImpl` (per-field type check + missing required fields when no `...spread` is present).

#### Item B2: Strict Numeric Casts & Unsupported Type Arithmetic
- **Rule:**
  1. Compact performs **no implicit conversions** between `Uint<N>` and `Field` (or mismatched `Bytes<N>` sizes) in arithmetic (`+`, `-`, `*`) or assignments/calls.
  2. Arithmetic is disallowed on unsupported types such as foreign curve scalars (`JubjubScalar`, `Secp256k1Scalar`, `Secp256r1Scalar`, points, `Opaque`, strings).
- **Target:** [`CompactTypeMismatchInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspection.java) & [`CompactTypeInferenceUtil.java`](../../src/main/java/dev/verloren/midnight/type/CompactTypeInferenceUtil.java).
- **Guard:** Ensure `CompactNumericLiteralType` remains assignable to both `Uint` and `Field` within range.

#### Item B3: Non-Boolean `assert` Expressions
- **Rule:** The first argument `e` in `assert(e, msg)` must evaluate to `Boolean` (numeric truthiness is invalid).
- **Target:** [`CompactTypeMismatchInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspection.java).
- **Check:** Visit `CompactElementTypes.ASSERT_EXPR`, extract the condition expression, and flag if `!UNKNOWN && !BOOLEAN`.

#### Item B4: Generic Argument Mismatches & Unspecialized Generic Types
- **Rule:**
  1. Generic calls, structs, types, and modules must receive the exact number and kind (type vs. natural-number size) of generic arguments.
  2. Generic types (e.g., `Either`, `Maybe`, `Vector`, user-defined `struct Box<T>`) cannot be used unspecialized in parameter, ledger, or return type positions.
- **Target:** New `CompactGenericUsageInspection`.

#### Item B5: Disallowed Direct Casts / Property Access on Contract References
- **Rule:** A `contract` reference cannot be cast directly to `ContractAddress` (`as ContractAddress`), nor read via `.bytes` or `.address`.
- **Target:** [`CompactTypeMismatchInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspection.java) / `CompactUnresolvedReferenceInspection`.

---

### Group C: Privacy, `disclose(...)`, & `Opaque` Types

#### Item C1: Full Witness Taint / `disclose(...)` Flow Tracking
- **Rule:** Any value derived from a `witness` (or tainted local) cannot reach a public `ledger` write, public `return` value, branch `if` condition, or cross-contract call argument without being wrapped in `disclose(...)`.
- **Target:** [`CompactUndisclosedWitnessInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactUndisclosedWitnessInspection.java).
- **Implementation:** Build a lightweight intraprocedural taint set within each circuit body (propagating through `const` bindings, arithmetic/expressions, and struct/tuple literals, cleared when wrapped in `DISCLOSE_EXPR`).

#### Item C2: Inspecting `Opaque` Types Inside Circuit Logic
- **Rule:** `Opaque<"...">` values cannot be hashed (`persistentHash`, `transientHash`), equality/relationally compared (`==`, `!=`, `<`, `>`), or unpacked inside circuits.
- **Target:** [`CompactTypeMismatchInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspection.java) or new `CompactOpaqueUsageInspection`.

---

### Group D: Purity, Ledger ADTs, Interfaces, & Exports

#### Item D1: `pure` Circuits in Contract Interfaces & `implements` Compliance
- **Rule:**
  1. Contract interface declarations (`contract Foo { ... }`) cannot declare `pure circuit`.
  2. Under `contract implements T;`, circuits implementing `T` must match `T`'s signature and cannot be `pure` or violate cross-contract ZK proof rules (nor call witnesses silently if mismatched).
- **Target:** [`CompactPureCircuitInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactPureCircuitInspection.java) + new `CompactContractInterfaceInspection`.

#### Item D2: Direct Assignment (`=`) on Ledger ADTs & Invalid ADT Nesting
- **Rule:**
  1. Ledger ADTs (`Map`, `Set`, `Counter`, `MerkleTree`, `HistoricMerkleTree`, `List`) cannot be reassigned with `=` — mutations must use ADT methods (`.insert(...)`, `.increment(...)`, etc.).
  2. Ledger ADTs can only be nested inside `Map` values (not inside `Set`, `List`, `Vector`, `struct`, etc.).
- **Target:** New `CompactLedgerAdtInspection`.

#### Item D3: Restricted & Duplicate Top-Level Exports
- **Rule:**
  1. Standard library native types/circuits (e.g., `JubjubPoint`, `ecAdd`) cannot be re-exported at top level (`export { ... }`).
  2. Exporting multiple circuits with the same name (even with different arity/types) is disallowed at top level.
  3. Exporting two circuits whose names differ only by letter case (`Foo` vs. `foo`) is disallowed to prevent case-insensitive filesystem collisions.
- **Target:** [`CompactDuplicateDeclarationInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactDuplicateDeclarationInspection.java) or new `CompactExportRulesInspection`.

#### Item D4: Exporting Generic Circuits
- **Rule:** Generic circuits (`circuit foo<T>(...)`) cannot be marked `export`.
- **Target:** `CompactExportRulesInspection` (with quick-fix to remove `export`).

---

### Group E: Control Flow, Constructors, & Constant-Context Rules

#### Item E1: Missing Return Paths in Returning Circuits
- **Rule:** Circuits whose return type is not `[]` (or legacy `Void`) must return a value along every execution path (checking `if`/`else` branch coverage and fallthrough).
- **Target:** New `CompactControlFlowInspection`.

#### Item E2: `return` Statements Inside `for` Loops
- **Rule:** `return` is forbidden inside `for (...)` loops because loops are unrolled into static circuit constraints.
- **Target:** `CompactControlFlowInspection`.

#### Item E3: Constructor Return Type & Disallowed Ledger ADT Operations
- **Rule:**
  1. Returning a non-empty value from `constructor` is illegal (constructors must return `[]`).
  2. Flag ledger ADT operations inside `constructor` that require already-initialized on-chain state (beyond `emit` and external calls already handled).
- **Target:** [`CompactConstructorRestrictionInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactConstructorRestrictionInspection.java).

#### Item E4: Non-Constant Loop Bounds & Sequence Indexing / Static Bounds
- **Rule:**
  1. `for (const i of a..b)` bounds must reduce to compile-time constants / generic size parameters (not runtime variables).
  2. Tuple, `Vector`, and `Bytes` indexing (`arr[idx]`) and `slice<n>(...)` lengths must use compile-time constants / generic size parameters; constant indices `>= length` are static out-of-bounds errors.
- **Target:** New `CompactConstEvalAndBoundsInspection`.

#### Item E5: Literal, Range, & Type-Bound Violations
- **Rule:**
  1. `Uint<0..m>` + `Uint<0..n>` arithmetic whose resulting upper bound exceeds `2^248` is a static error.
  2. `Uint<min..max>` type bounds must satisfy `min == 0`, `max >= min`, and `max <= 2^248`.
  3. `MerkleTree<depth, T>` / `HistoricMerkleTree<depth, T>` depth must be between `2` and `32`.
  4. Numeric literals exceeding the Midnight field modulus (`Field` range) are static errors.
- **Target:** `CompactConstEvalAndBoundsInspection`.

#### Item E6: Struct Spread Operator Ordering
- **Rule:** In struct literals (`S { ...base, a: 1 }`), the `...spread` initializer must appear first; placing `...other` after named/positional fields is an error.
- **Target:** [`CompactExpressionParser.java`](../../src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java) or semantic inspection on `STRUCT_LITERAL_EXPR`.

---

### Group F: Optional Parser/Lexer Strictness Alignment

- **`%` Modulo Operator** ([`CompactLexer.java`](../../src/main/java/dev/verloren/midnight/lexer/CompactLexer.java#L202), [`CompactTypeMismatchInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspection.java#L313)): Compact does not support `%`; consider flagging `PERCENT` via inspection (or `BAD_CHARACTER`) instead of silently accepting it.
- **`0b` / `0o` Invalid Digit Diagnostics** ([`CompactNumberScanner.java`](../../src/main/java/dev/verloren/midnight/lexer/CompactNumberScanner.java#L63-L83)): Consume trailing out-of-range digits (`0b12`, `0o89`) into an invalid token or inspection warning for clearer error highlighting.
- **Structs Called Like Functions (`MyStruct(...)`)**: Flag `CALL_EXPR` whose callee resolves to `CompactStructDefinition` (suggesting `MyStruct { ... }`).

---

## 3. Verification Plan When Implementing Any Item

1. **Error-Tolerant AST Guard:** Every new inspection visitor must bail out on `PsiErrorElement` / `PsiErrorElement` ancestors and `CompactPrimitiveType.UNKNOWN`.
2. **Architecture & Size Check:** Keep each inspection class $\le 400$ lines and follow downward layer rules (`inspection -> type/resolve -> psi`).
3. **MCP + Full Regression:**
   - Run `get_file_problems` and `lint_files` via JetBrains MCP on all touched files.
   - Add positive + negative + incomplete-code tests in `src/test/java/dev/verloren/midnight/inspection/`.
   - Verify with `execute_run_configuration` and `.\scripts\verify-patch.ps1 -TestPattern "dev.verloren.midnight.inspection.*"`.
