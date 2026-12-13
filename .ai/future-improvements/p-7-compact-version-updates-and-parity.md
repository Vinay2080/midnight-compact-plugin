# Compact Toolchain Updates & Version Parity Backlog

- **Status:** In Progress (Slices A, B, and core Slice C completed in `63898b9`, `a7fcade`, `ec4e0d9`; nested `Map` taint & destructuring duplicate checks folded into `p-1`)
- **Priority:** High (Resolves active `0.28.0` / `0.29.0` pragma & false-positive `CompactTypeMismatch` diagnostics on modern `compact-contracts` and closes `0.34.0`–`0.35.0` gaps)
- **Risk:** Medium (requires coordinated updates across version mappings, dot-call type inference, bundled stdlib, and semantic inspections)
- **Target Components:**
  - [`CompactCallExprImpl.java`](../../src/main/java/dev/verloren/midnight/psi/CompactCallExprImpl.java) & [`CompactExpressionParser.java`](../../src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java)
  - [`CompactVersionManager.java`](../../src/main/java/dev/verloren/midnight/version/CompactVersionManager.java) & [`CompactVersionDetector.java`](../../src/main/java/dev/verloren/midnight/version/CompactVersionDetector.java)
  - [`CompactHighlightingAnnotator.java`](../../src/main/java/dev/verloren/midnight/highlighter/CompactHighlightingAnnotator.java) & [`CompactKeywordLookup.java`](../../src/main/java/dev/verloren/midnight/lexer/CompactKeywordLookup.java)
  - [`CompactTypeCompletionProvider.java`](../../src/main/java/dev/verloren/midnight/completion/providers/CompactTypeCompletionProvider.java) & [`CompactMemberAccessCompletionProvider.java`](../../src/main/java/dev/verloren/midnight/completion/providers/CompactMemberAccessCompletionProvider.java)
  - [`CompactConstructorRestrictionInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactConstructorRestrictionInspection.java), [`CompactSealedFieldMutationInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactSealedFieldMutationInspection.java), [`CompactTypeMismatchInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactTypeMismatchInspection.java)
  - [`standard-library.compact`](../../src/main/resources/stdlib/standard-library.compact) & [`zkir-v3-library.compact`](../../src/main/resources/stdlib/zkir-v3-library.compact)
  - [`CompactUintType.java`](../../src/main/java/dev/verloren/midnight/type/CompactUintType.java) & [`CompactBuiltinTypeImpl.java`](../../src/main/java/dev/verloren/midnight/psi/CompactBuiltinTypeImpl.java)
- **Related Docs:** [`p-1-semantic-inspections-parity.md`](p-1-semantic-inspections-parity.md), [`c-lexer-optimizations-and-parity.md`](c-lexer-optimizations-and-parity.md), [`ADR-003`](../decisions/ADR-003-lightweight-structural-type-inference.md), [`ADR-009`](../decisions/ADR-009-strict-alignment-with-upstream-compact-type-grammar.md)

---

## 1. Immediate Unblocking Bug: Dot-Method Call Type Inference (`AccessControl.compact` False Positives) — RESOLVED (`2026-12-13`)

> **Status:** Resolved on branch `ai/fix-dot-call-type-inference`. See [`.ai/bugs/2026-12-13-dot-call-type-inference-false-positives.md`](../bugs/2026-12-13-dot-call-type-inference-false-positives.md). Remaining `AccessControl.compact` item is the `pragma language_version >= 0.28.0;` version entry in Section 3.1 (`0.36.0` / `0.36.1`).

### Root Cause
1. [`CompactExpressionParser.parseDotExpression`](../../src/main/java/dev/verloren/midnight/parser/CompactExpressionParser.java#L133-L144) parses chained ledger/member calls like `_operatorRoles.member(...)` or `_adminRoles.lookup(...)` as:
   `CALL_EXPR(REFERENCE_EXPR(receiver), DOT, IDENTIFIER(method), ARGUMENT_LIST)`.
2. [`CompactCallExprImpl.getCalleeReference()`](../../src/main/java/dev/verloren/midnight/psi/CompactCallExprImpl.java#L100-L106) grabs the first `CompactReferenceExprImpl` child — which is the **receiver** (`_operatorRoles` / `_adminRoles`), **not** the method identifier after `DOT`.
3. In [`CompactCallExprImpl.getType()`](../../src/main/java/dev/verloren/midnight/psi/CompactCallExprImpl.java#L65-L90), the resolved receiver (`CompactLedgerDeclarationImpl`) implements `CompactTypeElement`, so `getType()` returns the receiver's `Map<...>` type as the return type of the method call!
4. Combined with three commits shipped in `v1.5.0` (`41635ed` adding `checkReturnStatement` + promoting `CompactTypeMismatch` to `ERROR`, `877dca3` making `<` generic type refs return non-`UNKNOWN`, and `ce57f2f` tightening PascalCase type variables), `CompactTypeMismatchInspection` now flags valid boolean/value calls on `Map` (and other Ledger ADTs) as `ERROR`s.

### Required Fix
- **Guard dot-method calls in `CompactCallExprImpl`**: Detect when `CALL_EXPR` contains a `CompactTokenTypes.DOT` child:
  - Do **not** evaluate `getType()` from the receiver's `CompactTypeElement`.
  - Evaluate the receiver type (`Map<K, V>`, `Set<T>`, `Counter`, `Cell<T>`, `List<T>`, `MerkleTree<N, T>`, `HistoricMerkleTree<N, T>`, `Kernel`, external `contract` reference, or `struct` / `Vector` method if applicable).
  - Dispatch method return typing through a centralized **Ledger ADT & Kernel Method Registry** grounded in `compact/compiler/midnight-ledger.ss` (e.g., `Map.member(...) -> Boolean`, `Map.lookup(...) -> V`, `Map.isEmpty() -> Boolean`, `Map.size() -> Uint<64>`, `Set.member(...) -> Boolean`, `Counter.read() -> Uint<64>`, `Kernel.caller() -> Maybe<PublicAddress>`, `Kernel.self() -> ContractAddress`, mutating methods `-> Void`).
  - Fall back to `CompactPrimitiveType.UNKNOWN` for unknown dot-methods so `CompactTypeMismatchInspection` never produces false positives.
- **Downstream wins**: Reuse the same Ledger ADT/`Kernel` signature registry in [`CompactMemberAccessCompletionProvider`](../../src/main/java/dev/verloren/midnight/completion/providers/CompactMemberAccessCompletionProvider.java) and [`CompactConstructorRestrictionInspection`](../../src/main/java/dev/verloren/midnight/inspection/CompactConstructorRestrictionInspection.java).

---

## 2. Cross-Check Audit of Recently Added Versions (`0.34.0` / `0.26.0` & `0.35.0` / `0.27.0`)

Audited plugin commit `3d7c3af` (`feat(version): add Compact 0.35.0 toolchain and 0.27.0 language support`) and existing `0.34.0` support against upstream `compact/CHANGELOG.md` and `compact/compiler/*` (at `db08780d`):

| Area | Gap / Drift Found in Plugin | Upstream Ground Truth (`compact/compiler/*`) | Action Needed |
| :--- | :--- | :--- | :--- |
| **Native Curve Types (`0.35.0` / `0.27.0`) [Done — `a7fcade`]** | Replaced invalid `Secp256r1`/`Curve25519` with `*Base`/`*Scalar`/`*Point` + `UserAddress` across `CompactPrimitiveType`, `CompactBuiltinTypeImpl`, `CompactTypeReferenceImpl`, `CompactHighlightingAnnotator`, and `CompactTypeCompletionProvider`. | `Secp256r1Base/Scalar/Point`, `Curve25519Base/Scalar/Point`, `JubjubPoint`, `Secp256k1Point`. | Completed. |
| **Divergent `PublicAddress` Definition [Done — `a7fcade`]** | Updated `src/main/resources/stdlib/standard-library.compact` to `export type PublicAddress = Either<ContractAddress, UserAddress>;`. | `export type PublicAddress = Either<ContractAddress, UserAddress>;`. | Completed. |
| **Missing `0.35.0` Stdlib Structs & Circuits [Done — `a7fcade`]** | Added `reverseBytes32`, `Secp256r1EcdsaSignature`, `secp256r1EcdsaVerify`, `Ed25519Signature`, and `ed25519Verify` to `standard-library.compact`. | Exported in `standard-library.compact`. | Completed. |
| **Missing Native Functions (`0.34.0`–`0.35.0`) [Done — `a7fcade`]** | Populated `CompactHighlightingAnnotator.BUILTIN_FUNCTIONS` with all `midnight-natives.ss` and stdlib crypto functions. | Defined in `midnight-natives.ss` and `standard-library.compact`. | Completed. |
| **Missing `Kernel.caller()` & Ledger ADT Ops [Verified — `a7fcade`]** | `CompactLedgerAdtRegistry.kernelDescriptor()` already includes all 17 `Kernel` methods (`caller(): Maybe<PublicAddress>`, unshielded ops, `balance*`, `blockTime*`, `self`). | Defined in `midnight-ledger.ss`. | Completed. |
| **Lexer Built-in Type Token Drift (`0.34.0`)** | [`CompactKeywordLookup.resolveBuiltinType`](../../src/main/java/dev/verloren/midnight/lexer/CompactKeywordLookup.java#L241-L276) still lexes `JubjubScalar`, `Secp256k1Base`, `Secp256k1Scalar` as keyword tokens, while `*r1`/`Curve25519` are `IDENTIFIER`. | Since `0.33.118` (`0.34.0`), only `Boolean`, `Bytes`, `Field`, `Opaque`, `Uint`, `Vector` are keyword data types in [`parser.ss`](../../compact/compiler/parser.ss#L110-L117); all foreign curve types are stdlib-injected identifiers. | Audit parser usages of `JUBJUB_SCALAR_TYPE` / `SECP256K1_*_TYPE` and consider unifying curve types as `IDENTIFIER` resolved via stdlib/builtins for consistent highlighting & renaming. |
| **`Uint<0>` Parsing (`0.34.0` / `0.33.111`) [Done — `63898b9`]** | Fixed `if (bits >= 0)` in `CompactUintType.parse`; verified in `CompactTypeHierarchyTest#testUintZeroBounds`. | `0.33.111` (`0.34.0`) made `Uint<0>` a valid 0-bit type (`max = 0`). | Completed. |
| **`--version` Output Parsing (`0.34.0` / `0.34.107`) [Done — `63898b9`]** | Added `(?:\+[0-9A-Za-z.-]+)?` build-metadata tolerance in `CompactSemVerUtil` (`CompactSemVerUtilTest#testParseAndCompareDevAndBuildMetadataVersions`). | `0.34.107` updated `compactc --version` to include `-dev` and commit hash on dev builds. | Completed. |

---

## 3. Planned Update: Compact Toolchain `0.36.0` / `0.36.1` (Language `0.28.0`)

Release facts (`compact/CHANGELOG.md`): `0.36.0` (`Nov 2, 2026`) and `0.36.1` (`Nov 10, 2026`) target **Language `0.28.0`**, **Runtime `0.21.0`**, **Midnight Ledger 9**.

### 3.1 Version Registry & Templates [Done — `63898b9`]
- Add `0.36.1` (and `0.36.0`) mapped to Language `0.28.0` / `Midnight Ledger 9` in [`CompactVersionManager.java`](../../src/main/java/dev/verloren/midnight/version/CompactVersionManager.java#L41-L63).
- Update unit tests (`CompactVersionManagerTest`, `CompactPragmaVersionInspectionTest`) so `pragma language_version >= 0.28.0;` passes cleanly.

### 3.2 ZKIR v3 Unification & CLI Flag Removal [Verified — `63898b9`]
- **Upstream change**: ZKIR v2 backend and `--feature-zkir-v3` CLI flag were **removed** in `0.36.0` (passing `--feature-zkir-v3` now causes a compiler error!). Features previously gated behind `--feature-zkir-v3` (`sha512`, `secp256r1EcdsaVerify`, `ed25519Verify`, `Secp256k1EcdsaSignature`, `secp256k1EcdsaVerify`, `secp256k1EthereumAddress`, ZKIR v3 circuit generation) are now standard.
- **Plugin changes**:
  - Audit [`CompactRunConfiguration`](../../src/main/java/dev/verloren/midnight/run/) / compiler command builders and UI/templates to ensure `--feature-zkir-v3` is never injected by default (and warn/remove if targeting `>= 0.36.0`).
  - Merge [`zkir-v3-library.compact`](../../src/main/resources/stdlib/zkir-v3-library.compact) declarations into [`standard-library.compact`](../../src/main/resources/stdlib/standard-library.compact) (alongside `Secp256r1EcdsaSignature`, `Ed25519Signature`, `ed25519Verify`, `secp256r1EcdsaVerify`, `sha512`, `reverseBytes32`).

### 3.3 Language & Semantic Rule Changes (Language `0.28.0`) [Done — `ec4e0d9`]
1. **Ban `pure` on `contract` Declarations & `contract implements` (Breaking)**:
   - Upstream `parser.ss` keeps optional `pure` syntax inside `External-contract-circuit` purely for error reporting, while the semantic checker forbids `pure` on circuits declared inside `contract Foo { ... }` and requires cross-contract calls to disclose arguments.
   - **Plugin changes**:
     - Flag `pure` modifiers on circuits inside `CompactExternalContractDeclaration` (new inspection or extension of `CompactPureCircuitInspection` + quick-fix to remove `pure`).
     - Update `CompactTogglePureCircuitIntention` not to offer "Make pure" on external contract circuit declarations.
     - Update `CompactUndisclosedWitnessInspection` / cross-contract call rules to flag undisclosed witness values passed to external contract calls.
2. **Cross-Contract Call Import Relaxation**:
   - Upstream `0.36.0`: Programs declaring a `contract` type no longer require `import CompactStandardLibrary;` solely to compile cross-contract calls. Ensure our inspections don't falsely demand `CompactStandardLibrary` for `contract` declarations.
3. **`assert` Return Type**:
   - Successful `assert(cond, msg)` evaluates to `[]` (empty tuple / `Void`). Update expression typing for `ASSERT_EXPR` (`CompactTypeInferenceUtil` / PSI impl) so `assert(...)` resolves to `Void`/`[]` cleanly.
4. **Stricter Cast Rules**:
   - Foreign field types (`Secp256k1Base`, `Secp256k1Scalar`, `Secp256r1Base`, `Secp256r1Scalar`, `Curve25519Base`, `Curve25519Scalar`) cannot cast to `Uint`.
   - Non-`Field` field types (including `JubjubScalar`) cannot cast to `Enum` or `Boolean`.
   - Incorporate these rules when implementing cast validation (paired with [`p-1-semantic-inspections-parity.md`](p-1-semantic-inspections-parity.md) Item B2).

---

## 4. Planned Update: Compact Toolchain `0.37.0` (Language `0.29.0`)

Release facts (`compact/CHANGELOG.md`): `0.37.0` (`Dec 1, 2026`) targets **Language `0.29.0`**, **Runtime `0.22.0`**, **Midnight Ledger 9** (latest upstream release as of Dec 2026).

### 4.1 Version Registry & File Templates [Done — `63898b9`]
- Registered `"0.37.0"` -> Language `"0.29.0"`, Ledger `"Midnight Ledger 9"` in [`CompactVersionManager.java`](../../src/main/java/dev/verloren/midnight/version/CompactVersionManager.java), and updated all 4 `.ft` file-template fallback pragmas to `0.29.0`.
- *(Awareness note)* `@midnight-ntwrk/compact-runtime` `0.22.0` exports `canonicalContractAddress` on the JS/TS side (no `.compact` grammar change).

### 4.2 Language & Semantic Rule Changes (Language `0.29.0`) [Core Done — `ec4e0d9`; items 4 & 6 folded into `p-1`]
No new lexer keywords or breaking grammar productions were added in `0.37.0`; changes are **semantic / type-checking rules**:

1. **Constructor Forbidden Ops (`reject-constructor-forbidden-ops`, `0.36.111`)**:
   - Constructors now reject calls to `(allowed-in-constructor #f)` kernel/native operations, in addition to `emit` and cross-contract calls:
     - `Kernel` methods: `self`, `blockTimeLessThan`, `blockTimeGreaterThan`, `mintShielded`, `mintUnshielded`, `claimZswapCoinSpend`, `claimZswapCoinReceive`, `claimZswapNullifier`, `claimContractCall`, `claimUnshieldedCoinSpend`, `checkpoint`, `incUnshieldedInputs`, `incUnshieldedOutputs`. *(Allowed in constructor: `caller`, `balance*`? — verify exact `#t`/`#f` flags in [`midnight-ledger.ss`](../../compact/compiler/midnight-ledger.ss) at implementation time).*
     - Natives: `createZswapInput`, `createZswapOutput` (flagged `allowed-in-constructor #f` in `midnight-natives.ss`).
   - **Target:** Extend [`CompactConstructorRestrictionInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactConstructorRestrictionInspection.java).
2. **Stricter `sealed` Mutation Detection (`0.36.106`)**:
   - Upstream compiler now catches `sealed` ledger field modifications inside tuple/vector literals, `map`, `fold`, and `for` loops over computed vectors.
   - **Target:** Audit and expand [`CompactSealedFieldMutationInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactSealedFieldMutationInspection.java) so AST traversal does not miss mutations inside functional comprehensions (`map`/`fold`) or composite expressions.
3. **`sha512` Rejects `Opaque` Inputs (`0.36.110`)**:
   - `sha512(...)` now rejects arguments whose type contains `Opaque<...>` (matching `persistentHash`, `persistentCommit`, and `keccak256`).
   - **Target:** Include `sha512` alongside `persistentHash`/`keccak256` when implementing `Opaque` input checks in `CompactTypeMismatchInspection`.
4. **Nested `Map` Disclosure Tracking (`0.36.113`)**:
   - Witness-derived values passed into nested ADT `Map` lookups/operations must be wrapped in `disclose(...)`.
   - **Target:** Fold into multi-hop `disclose(...)` taint analysis in [`p-1-semantic-inspections-parity.md`](p-1-semantic-inspections-parity.md) (Group C).
5. **Bidirectional `JubjubScalar` <-> `Bytes<32>` Casts (`0.36.109`)**:
   - `JubjubScalar as Bytes<32>` and `Bytes<32> as JubjubScalar` are now valid casts. Allow this pair in future cast validation.
6. **Duplicate Parameter / Pattern Conflicts & Struct Field Evaluation Order (`0.36.113`)**:
   - Ensure `CompactDuplicateDeclarationInspection` checks duplicate names across parameter lists and destructuring patterns; note struct literal evaluation now follows lexical field order (not declaration order).

---

## 5. Verification Checklist (When Implementing)

1. **Pre-Implementation Guard**: Branch off `master` (`ai/<task-slug>`), keep prior unrelated changes clean.
2. **MCP Diagnostics First**:
   - Run `get_file_problems` on [`AccessControl.compact`](../../compact-contracts/contracts/src/access/AccessControl.compact) — confirm all 5 errors (`4` false-positive `CompactTypeMismatch` + `1` `CompactPragmaVersion` `>= 0.28.0`) drop to **0**.
   - Run `get_file_problems` and `lint_files` on every modified Java file.
3. **Targeted Tests**:
   - `CompactTypeInferenceTest`, `CompactTypeMismatchInspectionTest`, `CompactConstructorRestrictionInspectionTest`, `CompactSealedFieldMutationInspectionTest`, `CompactVersionManagerTest`, `CompactPragmaVersionInspectionTest`, `CompactArchitectureTest`.
4. **Full Verification Gate**:
   - Run `.\scripts\verify-patch.ps1 -AllTests` (or `./gradlew test`) cleanly with zero regressions.
