# Dot-Method Call Type Inference Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eliminate false-positive `CompactTypeMismatch` errors on Ledger ADT, `Kernel`, and external contract dot-method calls (clearing all 4 false positives in `AccessControl.compact`) while keeping strict error reporting for genuine type mismatches.

**Architecture:** Fix dot-call vs. plain-call dispatch at the PSI/type boundary without polluting `CompactTypeMismatchInspection` with hardcoded ADT rules. Normalize parameterized type references (`Map<Bytes<32>,\n Map<Identifier, Boolean>>`) into structured `CompactParameterizedType` instances in `CompactTypeReferenceImpl`, add a pure Java 25 `CompactLedgerAdtRegistry` in `dev.verloren.midnight.type` grounded in `compact/compiler/midnight-ledger.ss`, expose external circuit return types on `CompactExternalCircuitImpl`, and update `CompactCallExprImpl` so dot-calls (`recv.method(args)`) evaluate their receiver's type instead of falsely resolving `recv` as the callee.

**Tech Stack:** IntelliJ Platform SDK 2026.2 (`PsiElement`, `PsiReference`, `ASTNode`, `RecursionManager`), Java 25 (`record`, switch expressions, immutable collections), JUnit / `BasePlatformTestCase`, Checkstyle, ArchUnit.

**Spec:** [`.ai/future-improvements/p-7-compact-version-updates-and-parity.md`](../../../.ai/future-improvements/p-7-compact-version-updates-and-parity.md) (Section 1), [`ADR-003`](../../../.ai/decisions/ADR-003-lightweight-structural-type-inference.md), [`ADR-009`](../../../.ai/decisions/ADR-009-strict-alignment-with-upstream-compact-type-grammar.md)

## Global Constraints

- Work strictly on dedicated branch `ai/fix-dot-call-type-inference` (never edit `master` directly; leave existing local working-tree edits in `dang.compact` and `CompactPrimaryExpressionParser.java` unstaged/untouched).
- Respect layer direction enforced by `CompactArchitectureTest`: `dev.verloren.midnight.type` and `dev.verloren.midnight.psi` MUST NOT depend on `completion`, `inspection`, `editor`, `intention`, `toolwindow`, or `ui`.
- Keep all Java files `<= 400` lines and all methods `<= 40` lines (enforced by Checkstyle).
- Use modern Java 25 idioms (`record`, pattern-matching switch, `List.of`/`Map.of`, `getFirst()`/`getLast()`).
- Guard every PSI query against `null` and `PsiErrorElement` (tolerance for incomplete code while typing).
- Include a mandatory **User-Defined Mirror** test (`Result<TVal, TErr>`, `Pair<A, B>`) alongside stdlib/built-in generic tests per `.agents/rules/architecture.rules.md`.
- Prioritize JetBrains MCP tools (`get_file_problems`, `lint_files`, `reformat_file`, `execute_run_configuration`) first, then `scripts/verify-patch.ps1`.
- Never commit without explicit user permission.

## Review Focus

1. **Chained dot-calls (`_operatorRoles.lookup(roleId).member(disclose(account))`)**: Receiver is itself a `CompactCallExprImpl` rather than a `CompactReferenceExprImpl`; Task 3 resolves receiver expressions recursively (`getReceiverExpression().getType()`) and tests 2-level nested `Map` chaining.
2. **Multi-line & aliased generic types (`Map<Bytes<32>,\n Map<Identifier, Boolean>>`, `type RoleMap = Map<Bytes<32>, Boolean>`)**: Raw newlines/spaces or type aliases break naive string matching; Task 1 parses parameterized types via `CompactTypeInferenceUtil.parseType` and substitutes parameterized type aliases cleanly.
3. **`CompactCallExprImpl.resolveCallee()` callers (`CompactConstructorRestrictionInspection`, `CompactPureCircuitInspection`, `CompactRecursiveCircuitInspection`, `CompactUndisclosedWitnessInspection`, `CompactInlayHintsProvider`, `CompactParameterInfoHandler`)**: Previously, `recv.method()` resolved to the receiver `CompactLedgerDeclaration`; Task 3 returns `CompactExternalCircuit` only when the receiver is an external contract and `null` for Ledger ADT dot-calls, preventing false callee hits.
4. **Incomplete syntax & unknown methods (`_adminRoles.member(`, `_adminRoles.nonExistent()`)**: Returning `CompactPrimitiveType.UNKNOWN` prevents crashes and cascade false-positive inspections; Task 2 and Task 3 test both incomplete syntax and unknown method names.
5. **External contract dot-calls (`token.transfer(...)`) & real type mismatches**: If `CompactExternalCircuit` returns `UNKNOWN`, mismatches on contract calls go unnoticed; Task 1 exposes `CompactExternalCircuit.getType()` and Task 3 includes negative tests asserting genuine mismatches (`if (_adminRoles.lookup(id))` when `V = Bytes<32>`) ARE still flagged.

---

### Task 1: Normalize Parameterized Type References & Expose External Circuit Return Types

**Files:**
- Modify: `src/main/java/dev/verloren/midnight/psi/CompactTypeReferenceImpl.java:43-90`
- Modify: `src/main/java/dev/verloren/midnight/psi/CompactExternalCircuit.java:39-47`
- Modify: `src/main/java/dev/verloren/midnight/psi/CompactExternalCircuitImpl.java:31-62`
- Test: `src/test/java/dev/verloren/midnight/type/CompactTypeHierarchyTest.java`

**Interfaces:**
- Consumes: `CompactTypeInferenceUtil.parseType(String)`, `CompactTypeInferenceUtil.buildSubstitutor(PsiElement, List<CompactType>)`, `CompactTypeSubstitutor.substitute(CompactType)`
- Produces:
  - `CompactTypeReferenceImpl.getType()` returning normalized `CompactParameterizedType` (whitespace/newlines stripped) for parameterized references (`Map<...>`, `Either<...>`, `Box<...>`, and parameterized type aliases)
  - `CompactExternalCircuit.getReturnTypeElement()` returning `@Nullable CompactTypeElement` and `CompactExternalCircuitImpl.getType()` returning `@NotNull CompactType`

- [x] **Step 1: Write failing tests in `CompactTypeHierarchyTest`**

Add tests covering:
1. `testMultiLineParameterizedLedgerTypeNormalized()`: configures a `.compact` file with multi-line `ledger _operatorRoles: Map<Bytes<32>,\n                                    Map<Boolean, Field>>;`, resolves `CompactLedgerDeclarationImpl.getType()`, and asserts it is an instance of `CompactParameterizedType` whose `.name()` equals `"Map<Bytes<32>, Map<Boolean, Field>>"` (no newlines/extra spaces) and whose second argument is `CompactParameterizedType("Map", ...)`.
2. `testParameterizedTypeAliasResolution()` & `testUserDefinedMirrorGenericAlias()`: verifies `type MyAlias<TVal, TErr> = Result<TVal, TErr>;` referenced as `MyAlias<Field, Uint<8>>` substitutes cleanly to `Result<Field, Uint<8>>` alongside `type MyEither<A> = Either<A, Boolean>;`.
3. `testExternalCircuitReturnType()`: configures `contract Token { circuit balanceOf(id: Bytes<32>): Uint<64>; circuit reset(): []; }` and asserts `CompactExternalCircuit.getType().name()` equals `"Uint<64>"` for `balanceOf` and `"Void"` for `reset`.

- [x] **Step 2: Run `CompactTypeHierarchyTest` to verify it fails (RED)**

Run via JetBrains MCP `execute_run_configuration` (or `.\scripts\verify-patch.ps1 -TestPattern "dev.verloren.midnight.type.CompactTypeHierarchyTest"`).
Expected: FAIL (`CompactTypeReferenceImpl.getType()` returns unnormalized `CompactPrimitiveType` with `\n`; `CompactExternalCircuit.getType()` returns `Unknown`).

- [x] **Step 3: Update `CompactTypeReferenceImpl.getType()`, `CompactExternalCircuit`, and `CompactExternalCircuitImpl`**

1. In `CompactTypeReferenceImpl`:
   - Guard type evaluation with a `RecursionGuard<PsiElement>` (`TYPE_REF_GUARD`) to prevent stack overflow on cyclic aliases (`type A = A<Field>;`).
   - When `text.contains("<")`: compute `CompactType parsed = CompactTypeInferenceUtil.parseType(text);`. If `parsed instanceof CompactParameterizedType paramType`, inspect `getReference()` -> if it resolves (unwrapping `CompactImportElementImpl`) to a `CompactTypeDefinition` whose underlying `getType()` is not `UNKNOWN`, build a `CompactTypeSubstitutor` via `CompactTypeInferenceUtil.buildSubstitutor(resolved, paramType.typeArguments())` and return `substitutor.substitute(aliasTargetType)`; otherwise return `parsed`.
2. In `CompactExternalCircuit` & `CompactExternalCircuitImpl`:
   - Add `@Nullable CompactTypeElement getReturnTypeElement();` selecting the trailing `CompactTypeElement` child after `SIMPLE_PARAMETER_LIST` (matching `CompactCircuitDefinitionImpl#getReturnTypeElement`, guarding against parameter `CompactTypeElement` nodes inside `SIMPLE_PARAMETER_LIST`).
   - Override `getType()` in `CompactExternalCircuitImpl` to return `rt.getType()` when present, or `new CompactPrimitiveType("Void")` when the trailing return node is empty `TUPLE_TYPE` `[]`, else `CompactPrimitiveType.UNKNOWN`.
   - Document threading (`@RequiresReadLock`) and calling pipeline in Javadocs.

- [x] **Step 4: Run `CompactTypeHierarchyTest` + MCP checks to verify it passes (GREEN)**

Run `get_file_problems`, `lint_files`, `reformat_file` on modified files and re-run `CompactTypeHierarchyTest`.
Expected: PASS.

---

### Task 2: Add Centralized Ledger ADT & `Kernel` Method Signature Registry

**Files:**
- Create: `src/main/java/dev/verloren/midnight/type/CompactLedgerAdtRegistry.java`
- Test: `src/test/java/dev/verloren/midnight/type/CompactLedgerAdtRegistryTest.java`

**Interfaces:**
- Consumes: `CompactType`, `CompactParameterizedType`, `CompactPrimitiveType`, `CompactTypeSubstitutor`, `CompactTypeInferenceUtil.parseType`
- Produces:
  - `public record AdtMethodSignature(@NotNull String name, @NotNull String returnTypeExpr, boolean allowedInConstructor)`
  - `public static @NotNull CompactType resolveReturnType(@NotNull CompactType receiverType, @NotNull String methodName)`
  - `public static @NotNull List<AdtMethodSignature> getMethodsForType(@NotNull CompactType receiverType)`
  - `public static @Nullable AdtMethodSignature findMethod(@NotNull CompactType receiverType, @NotNull String methodName)`

- [x] **Step 1: Write failing tests in `CompactLedgerAdtRegistryTest`**

Add tests verifying:
1. `testMapMemberAndNestedLookupSubstitution()`:
   - Receiver `Map<Bytes<32>, Map<Identifier, Boolean>>`: `member` -> `"Boolean"`, `isEmpty` -> `"Boolean"`, `size` -> `"Uint<64>"`, `insert` -> `"Void"`, `remove` -> `"Void"`, `insertDefault` -> `"Void"`, `resetToDefault` -> `"Void"`, and `lookup` -> `CompactParameterizedType("Map", [Identifier, Boolean])`.
   - Passing the nested `lookup` result back into `resolveReturnType`: `member` -> `"Boolean"`, `lookup` -> `"Boolean"`.
2. `testOtherAdtsAndKernelSignatures()`:
   - `Set<Field>`: `member` -> `"Boolean"`, `size` -> `"Uint<64>"`, `insert` -> `"Void"`.
   - `Counter`: `read` -> `"Uint<64>"`, `lessThan` -> `"Boolean"`, `increment` / `decrement` -> `"Void"`.
   - `Cell<Uint<32>>`: `read` -> `"Uint<32>"`, `write` -> `"Void"`.
   - `List<Field>`: `head` -> `"Maybe<Field>"`, `length` -> `"Uint<64>"`, `isEmpty` -> `"Boolean"`, `pushFront`/`popFront` -> `"Void"`.
   - `MerkleTree<20, Bytes<32>>` & `HistoricMerkleTree<20, Bytes<32>>`: `isFull` -> `"Boolean"`, `checkRoot` -> `"Boolean"`, `insert` -> `"Void"`.
   - `Kernel`: `caller` -> `"Maybe<PublicAddress>"`, `self` -> `"ContractAddress"`, `balance` -> `"Uint<128>"`, `balanceLessThan` -> `"Boolean"`, `blockTimeGreaterThan` -> `"Boolean"`, `mintShielded` -> `"Void"`.
   - `findMethod(Kernel, "self").allowedInConstructor()` is `false` while `findMethod(Kernel, "caller").allowedInConstructor()` is `true` (matching `compact/compiler/midnight-ledger.ss`).
3. `testUnknownReceiverOrMethodReturnsUnknown()` & `testUserDefinedStructMirrorNotIntercepted()`:
   - User-defined generic struct `Result<Field, Boolean>`: `resolveReturnType(..., "member")` returns `CompactPrimitiveType.UNKNOWN` and `getMethodsForType(...)` returns `List.of()`.
   - Receiver `Map<Bytes<32>, Field>` calling `.nonExistent` returns `CompactPrimitiveType.UNKNOWN`.

- [x] **Step 2: Run `CompactLedgerAdtRegistryTest` to verify it fails (RED)**

Expected: FAIL (`CompactLedgerAdtRegistry` does not exist yet).

- [x] **Step 3: Implement `CompactLedgerAdtRegistry` in `src/main/java/dev/verloren/midnight/type/CompactLedgerAdtRegistry.java`**

- Encode all 8 circuit-callable ledger ADTs grounded in `compact/compiler/midnight-ledger.ss` using single-letter uppercase type parameters (`"T"`, `"K"`, `"V"`, `"N"`) so `CompactTypeInferenceUtil.parseType(...)` produces `CompactTypeVariable` nodes (note `CompactTypeInferenceUtil.isTypeVariable` rejects lowercase names like `value_type`):
  - `Kernel` (no params)
  - `Cell<T>` (`read -> "T"`, `write -> "Void"`, `resetToDefault -> "Void"`, `writeCoin -> "Void"`)
  - `Counter` (no params)
  - `Set<T>` (`member -> "Boolean"`, `isEmpty -> "Boolean"`, `size -> "Uint<64>"`, `insert`/`remove`/`insertCoin`/`resetToDefault -> "Void"`)
  - `Map<K, V>` (`lookup -> "V"`, `member -> "Boolean"`, `isEmpty -> "Boolean"`, `size -> "Uint<64>"`, `insert`/`insertDefault`/`remove`/`insertCoin`/`resetToDefault -> "Void"`)
  - `List<T>` (`head -> "Maybe<T>"`, `length -> "Uint<64>"`, `isEmpty -> "Boolean"`, `pushFront`/`popFront`/`pushFrontCoin`/`resetToDefault -> "Void"`)
  - `MerkleTree<N, T>` & `HistoricMerkleTree<N, T>` (`isFull`/`checkRoot -> "Boolean"`, `insert`/`insertIndex`/`insertHash`/`insertHashIndex`/`insertIndexDefault`/`resetToDefault`/`resetHistory -> "Void"`)
- Use valid Compact return-type strings (`"Uint<64>"`, `"Uint<128>"`, `"Bytes<32>"`, `"Void"`, `"Boolean"`, `"Maybe<PublicAddress>"`, `"Maybe<T>"`, `"T"`, `"V"`, `"ContractAddress"` — NOT raw Scheme IR names like `Uint64`/`Uint128`/`Bytes32`).
- Omit JS-only witness/TS methods (`iter`, `root`, `first_free`, `path_for_leaf`, `find_path_for_leaf`, `history`).
- Implement `resolveReturnType` using `AdtDescriptor(List<String> typeParams, List<AdtMethodSignature> methods)`: parse `returnTypeExpr` via `CompactTypeInferenceUtil.parseType`, bind `typeParams` to `CompactParameterizedType.typeArguments()`, and substitute with `CompactTypeSubstitutor`.
- Keep class concise (`<= 400` lines) with small pure methods (`<= 40` lines) and complete Javadocs.

- [x] **Step 4: Run `CompactLedgerAdtRegistryTest` + MCP checks to verify it passes (GREEN)**

Run `get_file_problems`, `lint_files`, `reformat_file` on `CompactLedgerAdtRegistry.java` and its test, then run `CompactLedgerAdtRegistryTest`.
Expected: PASS.

---

### Task 3: Fix Dot-Call Resolution and Return Typing in `CompactCallExprImpl`

**Files:**
- Modify: `src/main/java/dev/verloren/midnight/psi/CompactCallExprImpl.java:13-139`
- Test: `src/test/java/dev/verloren/midnight/type/CompactTypeInferenceTest.java`
- Test: `src/test/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspectionTest.java`

**Interfaces:**
- Consumes: `CompactLedgerAdtRegistry.resolveReturnType(CompactType, String)`, `CompactExternalCircuit.getType()`, `CompactResolveUtil.resolveType(String, PsiElement)`
- Produces:
  - `CompactCallExprImpl.isDotCall()` (`boolean`)
  - `CompactCallExprImpl.getReceiverExpression()` (`@Nullable CompactExpression`)
  - `CompactCallExprImpl.getMethodIdentifier()` (`@Nullable PsiElement`)
  - Accurate `getType()`, `getCalleeReference()`, `resolveCallee()`, and `getReference()` separating dot-method calls from plain calls

- [x] **Step 1: Write failing tests in `CompactTypeInferenceTest` and `CompactTypeMismatchInspectionTest`**

In `CompactTypeInferenceTest`:
1. `testLedgerMapDotMethodAndChainedCallTypeInference()`:
   - `_adminRoles.member(id)` -> `"Boolean"`
   - `_operatorRoles.lookup(id)` -> `"Map<Boolean, Uint<8>>"`
   - `_operatorRoles.lookup(id).member(true)` -> `"Boolean"`
   - `_operatorRoles.lookup(id).lookup(true)` -> `"Uint<8>"`
2. `testCounterAndKernelDotCallTypeInference()`:
   - `_counter.read()` -> `"Uint<64>"`
   - `_counter.increment(1)` -> `"Void"`
   - `ledger kernel: Kernel; kernel.caller()` -> `"Maybe<PublicAddress>"`
3. `testExternalContractDotCallTypeInference()`:
   - `contract Token { circuit balanceOf(id: Bytes<32>): Uint<64>; } ledger token: Token; token.balanceOf(k)` -> `"Uint<64>"`
   - `call.resolveCallee()` returns `CompactExternalCircuit` (`balanceOf`), NOT `token`.
4. `testTypeAliasLedgerAndUserDefinedMirrorStruct()`:
   - `type RoleMap = Map<Bytes<32>, Boolean>; ledger roles: RoleMap; roles.member(k)` -> `"Boolean"`
   - User-defined mirror: `struct Result<TVal, TErr> { ok: Boolean, val: TVal, err: TErr }`, `circuit makeResult<A, B>(a: A, b: B): Result<A, B>`, calling `makeResult<Field, Uint<8>>(1, 2)` and `.err` continues to resolve `"Result<Field, Uint<8>>"` and `"Uint<8>"`.

In `CompactTypeMismatchInspectionTest`:
1. `testLedgerMapCallsNoFalsePositives()`: verifies `if (_operatorRoles.member(id) && _operatorRoles.lookup(id).member(flag)) { return _operatorRoles.lookup(id).lookup(flag); }` produces **0** warnings/errors.
2. `testLedgerMapLookupActualTypeMismatchStillFlagged()`: verifies `if (_adminRoles.lookup(id))` (where `_adminRoles: Map<Bytes<32>, Bytes<32>>`) STILL flags `"Boolean expected in 'if' condition, got 'Bytes<32>'"`, and `return _adminRoles.lookup(id);` in a `Boolean` circuit STILL flags `"Type mismatch: expected 'Boolean', got 'Bytes<32>'"`.
3. `testIncompleteAndUnknownDotCallNoErrorsOrCrash()`: `_adminRoles.member(` and `_adminRoles.unknownMethod(id)` produce zero crashes and zero false-positive `CompactTypeMismatch` warnings.

- [x] **Step 2: Run `CompactTypeInferenceTest` and `CompactTypeMismatchInspectionTest` to verify failures (RED)**

Expected: FAIL (valid `Map.member` / chained `Map.lookup().member()` reported as `Map<...>` mismatch errors; external contract dot-call resolves `token` instead of `balanceOf`).

- [x] **Step 3: Implement dot-call dispatch in `CompactCallExprImpl.java`**

1. Add clean helper methods (each `<= 40` lines):
   - `public boolean isDotCall()`: checks `getNode().findChildByType(CompactTokenTypes.DOT) != null`.
   - `public @Nullable CompactExpression getReceiverExpression()`: finds the `CompactExpression` child occurring before the `DOT` AST node (or `null`).
   - `public @Nullable PsiElement getMethodIdentifier()`: finds the `IDENTIFIER` leaf child after `DOT` (`null` if absent).
2. Fix `getCalleeReference()` & `getReference()`:
   - If `isDotCall()`: resolve `resolveExternalContractCircuitReference()` ONLY when the receiver type resolves (via `CompactResolveUtil.resolveType(rawTypeName, this)`) to a `CompactExternalContractDeclaration` containing a circuit matching `methodId.getText()` (wrapped in a `PsiReferenceBase` anchored to `getMethodIdentifier()`'s relative `TextRange`); otherwise return `null` so Ledger ADT/`Kernel` dot-calls never falsely resolve to the receiver declaration.
   - If NOT `isDotCall()`: keep existing plain-call behavior (`CompactReferenceExprImpl` -> `createIdentifierValueReference(this)`).
3. Fix `getType()`:
   - If `isDotCall()`:
     1. Obtain `receiver = getReceiverExpression()` and `methodId = getMethodIdentifier()`. If either is `null`, return `CompactPrimitiveType.UNKNOWN`.
     2. Compute `CompactType receiverType = receiver.getType()`. If `CompactPrimitiveType.UNKNOWN.equals(receiverType)`, return `UNKNOWN`.
     3. If `resolveExternalContractCircuit(receiverType, methodId.getText())` finds a `CompactExternalCircuit`, return `circuit.getType()`.
     4. Otherwise return `CompactLedgerAdtRegistry.resolveReturnType(receiverType, methodId.getText())`.
   - If NOT `isDotCall()`: preserve existing plain-call return typing + generic substitution.
4. Update `CompactCallExprImpl` Javadocs documenting dot-call vs. plain-call branches and `@RequiresReadLock`.

- [x] **Step 4: Run tests + MCP checks to verify they pass (GREEN)**

Run `get_file_problems`, `lint_files`, `reformat_file` on `CompactCallExprImpl.java` and tests; execute `CompactTypeInferenceTest`, `CompactTypeMismatchInspectionTest`, `CompactArchitectureTest`.
Expected: PASS.

---

### Task 4: Live `AccessControl.compact` Verification, Full Regression & Documentation Sync

**Files:**
- Create: `.ai/bugs/2026-12-13-dot-call-type-inference-false-positives.md`
- Modify: `.ai/bugs/README.md`, `.ai/bugs/recurring-patterns.md` (PAT-004), `.ai/context/current-state.md`, `.ai/project-state.yaml`, `.ai/handoff.md`, `CHANGELOG.md`

- [x] **Step 1: Verify `AccessControl.compact` live in IDE via JetBrains MCP**

Run: `get_file_problems --filePath "C:/Users/shaki/IdeaProjects/midnight-plugin/compact-contracts/contracts/src/access/AccessControl.compact"`
Expected: All **4** `CompactTypeMismatch` false positives (lines 177, 240, 241, 391) are **0**; only line 4 `CompactPragmaVersion` (`>= 0.28.0`) remains until Compact `0.36.x` version support is added.

- [x] **Step 2: Run full multi-gate verification harness**

Run: `powershell -ExecutionPolicy Bypass -File .\scripts\verify-patch.ps1 -AllTests`
Expected: `build/verification-report.json` shows `"overall_status": "PASSED"` across all gates (`compilation`, `static_analysis`, `plugin_structure`, `tests: ALL`), with `0` failures and `0` skipped.

- [x] **Step 3: Record bug & update state/backlog docs**

Create `.ai/bugs/2026-12-13-dot-call-type-inference-false-positives.md`, update `.ai/bugs/README.md`, `.ai/bugs/recurring-patterns.md` (incident #3 under PAT-004), `CHANGELOG.md` (`[Unreleased] -> Fixed`), `.ai/future-improvements/p-7-compact-version-updates-and-parity.md` (mark Section 1 resolved), `current-state.md`, `project-state.yaml`, and `handoff.md`, then re-read every modified doc per `.ai/workflow.md`.
