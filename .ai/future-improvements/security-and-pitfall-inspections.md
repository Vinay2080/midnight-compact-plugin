# Security & Logical Pitfall Inspections Backlog

- **Status:** Planned
- **Priority:** Medium / High (ZK Smart Contract Security & Best-Practice Lints)
- **Risk:** Low–Medium (advisory `WARNING` / `WEAK_WARNING` inspections with opt-in suppression; must avoid noisy false positives on legitimate patterns)
- **Target Components:**
  - `src/main/java/dev/verloren/midnight/inspection/security/*` *(new subpackage)*
  - [`plugin.xml`](../../src/main/resources/META-INF/plugin.xml) (`<localInspection>` registrations under Midnight Compact group)
  - [`CompactStdlibService.java`](../../src/main/java/dev/verloren/midnight/stdlib/CompactStdlibService.java) / `standard-library.compact` symbols
- **Related ADRs:** [`ADR-004`](../decisions/ADR-004-resilient-semantic-inspections-and-quick-fixes.md), [`ADR-017`](../decisions/ADR-017-bundled-compact-standard-library-and-virtual-indexing.md)

---

## 1. Purpose

The items in this backlog do **not** fail `compact` compilation—they compile cleanly, but represent well-documented **Zero-Knowledge security vulnerabilities, privacy leaks, or runtime proof-server failures** from the Midnight security best-practices guides and runbooks.

Surfacing these as non-blocking IDE warnings (`WARNING` / `WEAK_WARNING`) with actionable descriptions (and quick-fixes where safe) gives developers immediate feedback before deployment.

---

## 2. Planned Security & Runtime Pitfall Inspections

### Group A: Authorization & Witness Constraints

#### Item S1: Under-Constrained Witness Inputs
- **Pitfall:** Witness functions run client-side in TypeScript and are untrusted by the verifier. Passing witness output into circuit logic or `ledger` writes without any `assert(...)` or cryptographic constraint allows a malicious prover to supply arbitrary values.
- **Heuristic:** Flag witness call results that are assigned/disclosed without participating in any `assert(...)` condition or commitment verification within the circuit.

#### Item S2: Insecure `ownPublicKey() == owner` Authorization Check
- **Pitfall:** `ownPublicKey()` returns the coin public key supplied by the caller context and is not validated against transaction signers; asserting `ownPublicKey() == owner` can be bypassed by supplying `owner` in the context.
- **Detection:** Flag comparisons (`==` / `!=`) involving `ownPublicKey()` inside `assert(...)` or authorization checks, recommending a secret/pre-image signature or key-derivation proof instead.

---

### Group B: Cryptography, Replay, & Privacy Leaks

#### Item S3: Private Witness Data Embedded in `assert` Error Messages
- **Pitfall:** Concatenating witness-derived values into `assert(cond, "msg" ++ secret)` leaks private data in cleartext on failure.
- **Detection:** Inspect the second argument of `ASSERT_EXPR`; flag non-literal expressions referencing witness-tainted variables.

#### Item S4: Missing `kernel.self()` in Identity Key Derivations
- **Pitfall:** Computing `persistentHash([pad(32, "..."), sk])` without mixing in `kernel.self()` produces identical, linkable public keys across different contracts.
- **Detection:** Warn on `persistentHash` / `persistentCommit` calls on constant domain prefix + single secret-like argument when `kernel.self()` is absent from the circuit/hash input.

#### Item S5: Unsalted Low-Entropy Commitments / Hashes
- **Pitfall:** Calling `persistentHash(...)` or `persistentCommit(...)` on small/low-entropy types (`Boolean`, small `Uint`, `Enum`) without a secret salt/blinding factor allows brute-force pre-image recovery.
- **Detection:** Flag `persistentHash` on single `Boolean` / `Enum` / `Uint<8>`/`Uint<16>` arguments and `persistentCommit(val, salt)` where `salt` is a literal constant.

#### Item S6: Shared Domain Separators / Reused Secret Keys Across Roles
- **Pitfall:**
  1. Reusing identical `pad(32, "...")` domain separator strings across distinct hash/nullifier/commitment call sites enables cross-role hash collisions (linking nullifiers to commitments).
  2. Reusing the same secret witness/key across independent commitment/nullifier roles risks multi-role compromise.
- **Detection:** Within a contract/module, collect `pad(N, "literal")` strings passed into hash/commit calls and warn when the exact same domain string appears in multiple distinct call sites/functions.

#### Item S7: Missing Nullifier / Replay Protection Hint
- **Pitfall:** Circuits accepting private secret proofs and mutating ledger state without inserting/checking a nullifier set (`Set<Bytes<32>>`) can be replayed.
- **Priority:** Low (`WEAK_WARNING` / opt-in) — carefully scope to avoid noisy false positives on public admin circuits.

---

### Group C: Arithmetic & Ledger Runtime Traps

#### Item S8: Unchecked `Uint` Subtraction Underflow & Narrowing Casts
- **Pitfall:**
  1. `Uint` subtraction `a - b` does **not** wrap and aborts at runtime if `b > a`; developers should guard with `assert(b <= a, ...)` (or `a >= b`).
  2. Narrowing casts like `(a + b) as Uint<64>` abort at runtime if the value exceeds `2^64 - 1`.
- **Detection:** Warn on `Uint` `a - b` where no dominating `assert(a >= b)` / `assert(b <= a)` / `if` guard exists in the enclosing block; provide a quick-fix to insert an `assert` guard.

#### Item S9: Incomplete Division / Modulo Verification (`q * d + r == n`)
- **Pitfall:** Because Compact lacks `/` and `%`, witness-assisted division must assert `r < divisor` and must use `Uint` arithmetic rather than `Field` (which wraps modulo the field prime).
- **Detection:** Flag equality checks of the form `q * d + r == n` without a matching `r < d` assertion, or when operands have type `Field`.

#### Item S10: Unbound Merkle Tree Path & Ignored `checkRoot`
- **Pitfall:**
  1. Calling `merkleTreePathRoot(path)` / verifying a Merkle root without `assert(path.leaf == expectedCommitment, ...)` allows reusing another member's path.
  2. Writing `if (tree.checkRoot(root))` without asserting/handling failure can behave as a silent no-op.
- **Detection:** Check circuits using `MerkleTreePath` / `checkRoot` for leaf binding assertions and non-ignored `checkRoot` checks.

#### Item S11: Unchecked `Map.lookup` (Null Cell Panic) & `unshieldedBalance()` Equality
- **Pitfall:**
  1. Calling `map.lookup(key)` without guarding with `map.member(key)` throws `expected a cell, received null` at runtime on missing keys.
  2. Comparing `unshieldedBalance(...) == ...` records exact user balances in the public transcript (prefer relational checks).
- **Detection:** Flag `Map.lookup(k)` when `map.member(k)` is absent in the enclosing function/branch, and `==` checks directly on `unshieldedBalance(...)`.

#### Item S12: Self-Mint Double Counting (`receiveUnshielded` After Mint)
- **Pitfall:** Calling `receiveUnshielded` immediately after minting unshielded tokens to the contract itself double-counts the minted balance.
- **Detection:** Flag circuits containing both `mintUnshieldedToken` (or mint helpers) and `receiveUnshielded` in the same execution path.

---

### Group D: Proving & Transaction Generation Pitfalls

#### Item S13: Exported Circuit With Zero Ledger Reads/Writes (`proof: false`)
- **Pitfall:** An `export circuit` that never reads or writes any `ledger` state compiles with `proof: false` (no prover/verifier keys) and cannot be submitted via `submitCallTx`.
- **Detection:** Warn (`WEAK_WARNING`) on `export circuit` (non-`pure`) that contains zero references to `ledger` declarations and no calls to ledger-touching circuits.

#### Item S14: Excessive Unrolled Loop Bounds
- **Pitfall:** Since `for (const i of 0..N)` unrolls at compile time, huge constant bounds `N` (e.g., `> 10_000`) can cause proof-server timeouts or out-of-memory failures.
- **Detection:** Flag `FOR_STATEMENT` with large numeric literal upper bounds above a configurable threshold.

---

## 3. Verification Plan When Implementing

1. Register each security inspection with an appropriate non-error default severity (`WARNING` or `WEAK_WARNING`) so valid contracts remain buildable.
2. Include `SideEffectGuard` / preview-safe quick-fixes where applicable (e.g., inserting `assert(b <= a, ...)`).
3. Test both **vulnerable** and **properly guarded** Compact contract snippets in `src/test/java/dev/verloren/midnight/inspection/security/`.
4. Verify zero regressions with JetBrains MCP (`get_file_problems`, `lint_files`) and `.\scripts\verify-patch.ps1 -AllTests`.
