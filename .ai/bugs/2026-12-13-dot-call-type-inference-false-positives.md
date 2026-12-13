# False-Positive Type Mismatch, Recursion, and Rename Captures on Dot-Method Calls

- **Date:** 2026-12-13
- **Feature / Component:** psi / type / inspection / reference
- **Severity:** High
- **Status:** Resolved

## Symptoms

1. **False-Positive `CompactTypeMismatch` Errors on Valid Contracts (`AccessControl.compact`)**:
   - `_operatorRoles.member(disclose(roleId))` (line 177), `_adminRoles.member(disclose(roleId))` (line 240), `return _adminRoles.lookup(disclose(roleId));` (line 241), and `!_operatorRoles.member(disclose(roleId))` (line 391) were flagged as `ERROR`-severity type mismatches where the method return type was reported as the full receiver `Map<...>` type (including raw newlines from multi-line ledger declarations).
2. **External Contract Dot-Calls Untyped / Unresolved**:
   - External contract calls (`token.balanceOf(k)`) returned the receiver's `Token` type or `Unknown` because `CompactCallExprImpl.getCalleeReference()` resolved the receiver (`token`) and `CompactExternalCircuitImpl.getType()` was not overridden.
3. **False Recursion Warnings, Reference/Rename Captures, and Void Return Mismatches**:
   - Unresolved dot-calls sharing an enclosing circuit's name could trigger `CompactRecursiveCircuitInspection`.
   - `CompactReferenceContributor` attached `CompactValueReference` to unresolved dot-call method identifiers (risking accidental local variable capture/rename corruption).
   - Returning a `Void` mutation (`_tokenURIs.insert(...)`) from a `: []` circuit triggered a return type mismatch.
4. **Generic Type Alias & Size Parameter Normalization Bugs**:
   - `CompactParameterizedType.name()` rendered numeric sizes (`Bytes<32>`) as `Bytes<Field>`.
   - `CompactTypeReferenceImpl.getType()` used string splitting on raw `<...>` text (dropping imported/prefixed types and leaving newlines intact).
   - Overriding `CompactGenericParameterImpl.getType()` caused `CompactTypeDefinitionImpl.getTargetTypeElement()` (`PsiTreeUtil.findChildOfType`) to return the leading generic parameter (`A` in `type MyEither<A> = Either<A, Boolean>;`) instead of the RHS target type.

## Context

Triggered after `v1.5.0` shipped return statement type checking and `ERROR`-level promotion (`41635ed`), non-`UNKNOWN` parameterized type resolution (`877dca3`), and strict PascalCase type-variable gating (`ce57f2f`), exposing the broken dot-call typing path on OpenZeppelin's `compact-contracts/contracts/src/access/AccessControl.compact`.

## Root Cause

1. **Receiver-as-Callee Bug in `CompactCallExprImpl`**:
   - `CompactExpressionParser.parseDotExpression` produces `CALL_EXPR(REFERENCE_EXPR(receiver), DOT, IDENTIFIER(method), ARGUMENT_LIST)`.
   - `CompactCallExprImpl.getCalleeReference()` looked up the first `CompactReferenceExprImpl` child — the **receiver** — rather than checking for `CompactTokenTypes.DOT`. Because `CompactLedgerDeclarationImpl` implements `CompactTypeElement`, `CompactCallExprImpl.getType()` returned the ledger field's `Map<...>` type as the method's return type.
2. **Missing Pure Ledger ADT & `Kernel` Registry**:
   - `dev.verloren.midnight.type` had no structured method signature registry mapping `Kernel`, `Cell<T>`, `Counter`, `Set<T>`, `Map<K, V>`, `List<T>`, `MerkleTree<N, T>`, and `HistoricMerkleTree<N, T>` methods to substituted Compact return types.
3. **Descendant vs. Direct Child Lookup in `CompactTypeDefinitionImpl`**:
   - `CompactGenericParameterImpl` extends `CompactNamedElementImpl` (which implements `CompactTypeElement`). Once `CompactGenericParameterImpl` returned `CompactTypeVariable` instead of `UNKNOWN`, `PsiTreeUtil.findChildOfType(this, CompactTypeElement.class)` inside `CompactTypeDefinitionImpl.getTargetTypeElement()` matched the nested `GENERIC_PARAMETER` before `=` instead of the direct RHS `CompactTypeElement` child.

## Investigation

1. Inspected `AccessControl.compact` diagnostics via JetBrains MCP `get_file_problems` and reproduced the exact failures in `CompactTypeInferenceTest` and `CompactDotCallMismatchInspectionTest`.
2. Audited `compact/compiler/midnight-ledger.ss` to verify exact circuit-callable ADT method names, return types, generic type parameters, and constructor flags.
3. Executed an independent red-team & code review pass across the branch diff and resolved identified gaps, including direct-child RHS lookup in `CompactTypeDefinitionImpl.getTargetTypeElement()` discovered via `CompactTypeHierarchyTest`.

## Solution

1. **Pure Type Registry (`CompactLedgerAdtRegistry`) & `CompactParameterizedType` Fixes**:
   - Created `src/main/java/dev/verloren/midnight/type/CompactLedgerAdtRegistry.java` encoding all 8 circuit-callable ADTs (`Kernel`, `Cell<T>`, `Counter`, `Set<T>`, `Map<K, V>`, `List<T>`, `MerkleTree<N, T>`, `HistoricMerkleTree<N, T>`) with uppercase single-letter type variables (`T`, `K`, `V`, `N`), missing-arity `UNKNOWN` binding, and `UNKNOWN` fallback for unknown methods or user-defined types.
   - Updated `CompactParameterizedType` to preserve numeric `rawText()` (`Bytes<32>`) and enforce exact numeric size compatibility.
2. **PSI Type & External Contract Support**:
   - Updated `CompactTypeReferenceImpl` with `RecursionGuard` (`TYPE_REF_GUARD`), PSI-based `GENERIC_ARGUMENT` child resolution (`buildPsiParameterizedType`, `resolveGenericArgument`), and `resolveTargetDeclaration()`.
   - Updated `CompactTypeDefinitionImpl` (`TYPE_DEF_GUARD`) and changed `getTargetTypeElement()` to select the last direct `CompactTypeElement` child via `PsiTreeUtil.getChildrenOfType`, skipping `GENERIC_PARAMETER_LIST`.
   - Overrode `getType()` in `CompactGenericParameterImpl`, `CompactExternalContractDeclarationImpl`, and `CompactExternalCircuitImpl` (plus `getReturnTypeElement()`).
3. **Dot-Call Dispatch & Inspection / Reference Guards**:
   - Updated `CompactCallExprImpl` with `CALL_TYPE_GUARD`, `isDotCall()`, `getReceiverExpression()`, `getMethodIdentifier()`, receiver-first dot-call return typing, aliased/prefixed external contract circuit resolution, and a non-capturing `PsiReferenceBase` with `handleElementRename(...)`.
   - Guarded `CompactReferenceContributor` on `CompactCallExprImpl` dot-calls (no false local-variable reference capture on ADT methods), guarded `CompactRecursiveCircuitInspection` with `!call.isDotCall()`, and allowed `Void` actual return types in `[]`-returning circuits in `CompactTypeMismatchInspection`.

## Verification

1. **JetBrains MCP Inspection (`get_file_problems`, `lint_files`)**:
   - `0` errors across all modified/created Java files; `execute_run_configuration --configurationName CompactArchitectureTest` passed. *(Note: the live host IDE's `get_file_problems` on `AccessControl.compact` runs the previously installed plugin binary until rebuilt/reloaded; the branch fix is verified against the `AccessControl` patterns in `CompactDotCallMismatchInspectionTest.testAccessControlContractPatternsNoTypeMismatchFalsePositives`).*
2. **Targeted & Full Multi-Gate Verification (`verify-patch.ps1 -AllTests`)**:
   - `overall_status: "PASSED"` (`build/verification-report.json`: `compilation`, `git_boundary`, `static_analysis`, `plugin_structure`, `tests: ALL` all `passed: true`).
   - Full suite totals: **829 tests across 91 suites**, **0 failures**, **0 errors**, **0 skipped**, including `CompactTypeHierarchyTest` (14), `CompactLedgerAdtRegistryTest` (3), `CompactTypeInferenceTest` (20), `CompactTypeMismatchInspectionTest` (25), `CompactDotCallMismatchInspectionTest` (8), `CompactRenameTest` (13), and `CompactArchitectureTest` (4).

## Prevention / Lesson

Never treat syntactic first-child references as callees without checking whether a call expression contains `DOT`, and never use recursive `PsiTreeUtil.findChildOfType` when an optional `GENERIC_PARAMETER_LIST` whose items implement the same marker interface precedes the target child element.

## Related Files

- `src/main/java/dev/verloren/midnight/type/CompactLedgerAdtRegistry.java`
- `src/main/java/dev/verloren/midnight/type/CompactParameterizedType.java`
- `src/main/java/dev/verloren/midnight/psi/CompactCallExprImpl.java`
- `src/main/java/dev/verloren/midnight/psi/CompactTypeReferenceImpl.java`
- `src/main/java/dev/verloren/midnight/psi/CompactTypeDefinitionImpl.java`
- `src/main/java/dev/verloren/midnight/psi/CompactGenericParameterImpl.java`
- `src/main/java/dev/verloren/midnight/psi/CompactExternalCircuit.java`
- `src/main/java/dev/verloren/midnight/psi/CompactExternalCircuitImpl.java`
- `src/main/java/dev/verloren/midnight/psi/CompactExternalContractDeclarationImpl.java`
- `src/main/java/dev/verloren/midnight/reference/CompactReferenceContributor.java`
- `src/main/java/dev/verloren/midnight/inspection/CompactRecursiveCircuitInspection.java`
- `src/main/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspection.java`

## Related ADRs / Context

- `ADR-003-lightweight-structural-type-inference.md`
- `ADR-009-strict-alignment-with-upstream-compact-type-grammar.md`
