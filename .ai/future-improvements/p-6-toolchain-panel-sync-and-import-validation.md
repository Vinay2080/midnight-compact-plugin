# Toolchain Panel Sync, Pragma Mismatch Detection & Unresolved Import Path Validation

- **Status:** In Progress (Items 2.1, 2.2 unknown-version guard, and 2.4 completed in `dfea0c6`, `759d4de`, `68734c6`; bare-pragma SemVer parity and `import`/`include` path checks remaining)
- **Priority:** High (Fixes active UI desync, accidental active-compiler deletion, missed pragma mismatches, and silent broken imports)
- **Risk:** Low–Medium (localized to `toolwindow`, `version`, `inspection`, `psi`, and `DaemonCodeAnalyzer` refresh triggers)
- **Reported:** 2026-12-13 (via live testing on `untitled1/compact-contracts/.../AccessControl.compact`)
- **Target Components:**
  - [`CompactToolchainSelectionHandler.java`](../../src/main/java/dev/verloren/midnight/toolwindow/CompactToolchainSelectionHandler.java)
  - [`CompactCompilerPanel.java`](../../src/main/java/dev/verloren/midnight/toolwindow/CompactCompilerPanel.java)
  - [`CompactInstalledVersionCard.java`](../../src/main/java/dev/verloren/midnight/toolwindow/CompactInstalledVersionCard.java)
  - [`CompactPragmaVersionInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactPragmaVersionInspection.java) & [`CompactSemVerUtil.java`](../../src/main/java/dev/verloren/midnight/version/CompactSemVerUtil.java)
  - [`CompactToolchainUtil.java`](../../src/main/java/dev/verloren/midnight/run/CompactToolchainUtil.java) & [`CompactVersionManager.java`](../../src/main/java/dev/verloren/midnight/version/CompactVersionManager.java)
  - [`CompactVersionInstaller.java`](../../src/main/java/dev/verloren/midnight/version/CompactVersionInstaller.java)
  - [`CompactUnresolvedReferenceInspection.java`](../../src/main/java/dev/verloren/midnight/inspection/CompactUnresolvedReferenceInspection.java) & [`CompactPsiUtil.java`](../../src/main/java/dev/verloren/midnight/psi/CompactPsiUtil.java)

---

## 1. Identified Bugs & Root Causes

### 1.1 Selecting an Installed Compiler Does Not Update Cards or Re-Highlight Editors
- **Symptom:** Selecting `Compact v0.34.0` in the **Compact Compiler** dropdown updates the dropdown and `.idea/midnight.xml` (`compactc` runs with `0.34.0`), **but the "Installed compilers:" list below still displays `v0.35.0 Active`** and shows a delete (trash) icon next to `v0.34.0`. Open editors also keep stale pragma highlights.
- **Root Cause:** In [`CompactToolchainSelectionHandler.java#L36-L40,L87-L92`](../../src/main/java/dev/verloren/midnight/toolwindow/CompactToolchainSelectionHandler.java#L36-L40), `handleSelection(...)` calls `applySelectedVersion(selected.version())` for already-installed versions and returns immediately **without calling `onVersionsRefreshed.run()`** and **without restarting `DaemonCodeAnalyzer.getInstance(project)`**.

### 1.2 Currently Active Compiler Can Be Deleted When Panel Is Stale (or Directly)
- **Symptom:** Because the card list was not refreshed after switching to `v0.34.0`, `v0.34.0` still showed its uninstall button and allowed the user to delete the active compiler.
- **Root Cause:** [`CompactInstalledVersionCard.onDeleteClicked()`](../../src/main/java/dev/verloren/midnight/toolwindow/CompactInstalledVersionCard.java#L113-L133) relies solely on the UI field `isActive` captured at card construction time instead of checking the live active/selected version (`MidnightProjectSettings.selectedCompilerVersion` / `CompactToolchainUtil.getActiveCompilerVersion(project)`) before uninstalling.

### 1.3 Missed Pragma Version Mismatches (`pragma language_version 0.20.0;` and `>= 0.28.0;`)
- **Symptom:**
  1. Writing `pragma language_version 0.20.0;` while running `v0.34.0` (`Lang 0.26.0`) shows **0** pragma errors (`✓ 7`) in the editor even though running `compactc` fails immediately with `Exception: AccessControl.compact line 4 char 1: language version 0.26.0 mismatch`.
  2. Writing `pragma language_version >= 0.28.0;` in `untitled1/compact-contracts/.../AccessControl.compact` also failed to surface a live `CompactPragmaVersion` error (`✓ 7` in editor), and other files showed similar missed version mismatch diagnostics.
- **Root Causes (Verified + Investigation Targets):**
  - **Bare Version Operator Bug (`>=` vs exact/semver):** [`CompactSemVerUtil.satisfiesAndClauses`](../../src/main/java/dev/verloren/midnight/version/CompactSemVerUtil.java#L141-L145) treats a bare pragma version without an operator (`pragma language_version 0.20.0;`) as `>= 0.20.0`, so newer compilers (`0.26.0`, `0.27.0`) wrongly satisfy `0.20.0`. Needs verification against upstream `compact/compiler/compiler.ss` / `version.ss` exact comparison rules.
  - **Missing Daemon Restart / `getActiveCompilerVersion` Fallbacks:** Switching versions does not call `DaemonCodeAnalyzer.getInstance(project).restart()`, and [`CompactToolchainUtil.getActiveCompilerVersion`](../../src/main/java/dev/verloren/midnight/run/CompactToolchainUtil.java#L244-L264) / [`CompactVersionManager.getLanguageVersionForToolchain`](../../src/main/java/dev/verloren/midnight/version/CompactVersionManager.java#L116-L124) must be audited for why `>= 0.28.0;` was suppressed across files in `untitled1` (also check leading-zero versions like `>= 027.0;` and IDE inspection/profile behavior).
  - **Bogus Download Quick Fix for Non-Existent / Unsupported Versions:** [`CompactVersionManager.resolveToolchainVersionForLanguage`](../../src/main/java/dev/verloren/midnight/version/CompactVersionManager.java#L106-L114) falls back to returning the raw language version string (`return clean;`) when a language version (e.g. `0.28.0` or `9.9.9`) is not in `RELEASES`. [`CompactPragmaVersionInspection.buildCompilerQuickFixes`](../../src/main/java/dev/verloren/midnight/inspection/CompactPragmaVersionInspection.java#L164-L172) then blindly creates a `"Download and switch project compiler..."` quick fix for that non-existent (or mismatched historical) toolchain version instead of rejecting it and offering only to update the pragma to the existing compiler.

### 1.4 Non-Existent `import` & `include` Paths Not Flagged in Editor
- **Symptom:** Imports targeting missing files (e.g., `import { Caller, IdentifierKind } from "../identifier/Identifier";`, `import "../identifier/Identifier" prefix Identifier_;`, `import "../utils/Utils" prefix Utils_;`) show no missing-file error/warning in the editor until `compactc` crashes at run time with `failed to locate file "../identifier/Identifier.compact"`.
- **Root Cause:**
  - [`CompactUnresolvedReferenceInspection`](../../src/main/java/dev/verloren/midnight/inspection/CompactUnresolvedReferenceInspection.java#L76-L130) visits `CompactReferenceExprImpl`, `CompactImportElementImpl` (only symbol names inside `{ ... }`), and `CompactMemberExprImpl`, **completely omitting `CompactImportDeclarationImpl` and `CompactIncludeDeclarationImpl`**.
  - Additionally, [`CompactPsiUtil.resolveRelativeCompactFile`](../../src/main/java/dev/verloren/midnight/psi/CompactPsiUtil.java#L284-L334) falls back to project content roots even when paths explicitly begin with `./` or `../`.

### 1.5 Compiler Version Download Failing Silently / Unable to Install Releases
- **Symptom:** Choosing an uninstalled compiler version from the **Compact Compiler** dropdown and confirming download fails to install the compiler (dropdown reverts with no clear error shown to the user).
- **Root Cause & Audit Targets:**
  - **Hardcoded Release URLs & Asset Names:** [`CompactVersionInstaller.downloadOfficialRelease`](../../src/main/java/dev/verloren/midnight/version/CompactVersionInstaller.java#L116-L142) and [`CompactVersionManager.resolveReleaseAssetName`](../../src/main/java/dev/verloren/midnight/version/CompactVersionManager.java#L277-L295) only try 3 fixed GitHub URLs with hardcoded `compactc_v<ver>_<arch>-unknown-linux-musl.zip` / `darwin.zip` names; upstream release tag/asset naming or archive formats (e.g., `.tar.gz`/`.tar.xz` or updated GitHub release endpoints / `compact` CLI installer) fail with HTTP 404 or zip extraction failure.
  - **WSL Non-Interactive `yarn` PATH / Fallback:** [`CompactVersionInstaller.fetchViaYarnCli`](../../src/main/java/dev/verloren/midnight/version/CompactVersionInstaller.java#L78-L114) runs `wsl.exe ... -e bash -c "cd ... && yarn fetch-compactc ..."` (non-login shell misses `nvm`/user `PATH`, and fails if the workspace lacks a `fetch-compactc` script).
  - **Silent Failure UX:** [`CompactToolchainSelectionHandler.triggerVersionDownload`](../../src/main/java/dev/verloren/midnight/toolwindow/CompactToolchainSelectionHandler.java#L100-L110) calls `revertToInstalledVersion(...)` when `installVersion` returns `false` without displaying any `NotificationType.ERROR` balloon or diagnostic reason (HTTP status, TLS/proxy error, or CLI stderr).

---

## 2. Planned Fixes

1. **[Done — `759d4de`] Tool Window Sync & Active Deletion Protection**:
   - Trigger `onVersionsRefreshed.run()` on every installed-version selection in `CompactToolchainSelectionHandler.handleSelection`.
   - Call `DaemonCodeAnalyzer.getInstance(project).restart()` whenever `selectedCompilerVersion` changes (or a version is installed/uninstalled).
   - Add a live guard in `CompactInstalledVersionCard.onDeleteClicked()` (and/or `CompactVersionManager`) checking `CompactToolchainUtil.getActiveCompilerVersion(project)` and `MidnightProjectSettings.selectedCompilerVersion`, blocking deletion of the currently active compiler with a clear notification and refreshing the panel.
   - *(Added)* Subscribed `CompactCompilerPanel` to `CompactCompilerEventListener.TOPIC` and added clickable card activation with 250 ms `Alarm` debouncing.
2. **[Partial — unknown-version guard done in `dfea0c6`; bare SemVer & `>= 0.28.0` remaining] Pragma Version Inspection, SemVer Parity & Unknown-Version Fallback**:
   - Audit upstream `compact/compiler/*` version matching rules and fix bare-version pragmas (`0.20.0`) in `CompactSemVerUtil.satisfiesAndClauses` (not treating bare versions as `>=`).
   - Reproduce and fix why `>= 0.28.0;` failed to highlight on `untitled1` files, ensure `getLanguageVersionForToolchain` does not misinterpret unknown toolchain versions as language versions, and check `CompactPragmaVersionInspection` across unsaved/modified buffers.
   - **[Done — `dfea0c6`] Unknown / Non-Existent Version Guard & Pragma-Only Quick Fix:** Check whether the pragma's requested version actually exists in our known/supported release catalog (`CompactVersionManager`, e.g., `RELEASES` / `KNOWN_VERSIONS`) before offering any download action. When the version does not exist in our codebase/catalog:
     - Report clearly in the inspection error message that the requested version is unknown/unsupported (does not exist).
     - Omit the `"Download and switch project compiler..."` quick fix and **only** offer [`CompactUpdatePragmaQuickFix`](../../src/main/java/dev/verloren/midnight/annotator/CompactUpdatePragmaQuickFix.java) to update the pragma to match the existing/active compiler version (when an active compiler is configured).
3. **Missing `import` / `include` File Inspection**:
   - Extend `CompactUnresolvedReferenceInspection` (or split helper methods) to validate `CompactImportDeclarationImpl` (both `FILE` path strings and bare `MODULE` imports) and `CompactIncludeDeclarationImpl` target resolution (`resolveImportedFile()` / `resolveIncludedFile()`, while exempting `CompactStandardLibrary` / `standard-library`).
   - Restrict explicit `./` and `../` paths in `CompactPsiUtil.resolveRelativeCompactFile` so they do not falsely match unrelated content-root files.
4. **[Done — `68734c6`] Reliable Compiler Downloads & Actionable Failure Feedback (`CompactVersionInstaller`)**:
   - Query live GitHub Releases metadata (or support the official `compact` CLI / updated asset formats alongside verified candidate URLs) rather than relying solely on hardcoded `.zip` URLs.
   - Support login-shell/user PATH resolution when falling back in WSL and verify permissions/extraction cleanly under `~/.compact/versions/<ver>/`.
   - Surface detailed error notifications (HTTP status, asset URL tried, or WSL/CLI stderr) in `CompactToolchainSelectionHandler.triggerVersionDownload` instead of failing silently on revert.

---

## 3. Verification Plan

- Add unit/UI tests in `CompactCompilerPanelTest` (verifying card `Active` badge updates immediately on dropdown switch, `DaemonCodeAnalyzer` restart hook, and active-version deletion refusal).
- Add tests in `CompactPragmaVersionInspectionTest` & `CompactSemVerUtilTest` covering bare `0.20.0` mismatches, `>= 0.28.0` vs `0.34.0`/`0.35.0`, and unknown/non-existent pragma versions (verifying clear unsupported-version error text and that only `CompactUpdatePragmaQuickFix` is offered without a bogus download quick fix).
- Add tests in `CompactUnresolvedReferenceInspectionTest` (or `CompactInspectionTest`) for missing `import` paths, missing prefixed `import "..." prefix P_;`, missing `import Module;`, and missing `include "...";`.
- Add unit tests in `CompactVersionManagerTest` / `CompactCompilerPanelTest` covering release asset resolution, download failure result propagation, and visible error notification when installation fails.
- Verify via JetBrains MCP (`get_file_problems`, `lint_files`) and `.\scripts\verify-patch.ps1 -AllTests`.
