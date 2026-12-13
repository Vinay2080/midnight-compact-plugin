# Toolchain Panel Desync, Stale Active Deletion, Unknown Pragma Download, and Silent Download Failures

- **Date:** 2026-12-13
- **Feature / Component:** toolwindow / version / inspection
- **Severity:** High
- **Status:** Resolved

## Symptoms

1. **Tool Window Desync & Slow Refresh After Download/Switch**:
   - Downloading a compiler via Quick Fix or switching versions in the dropdown left the "Installed compilers:" cards stale (wrong `Active` badge), and `refreshVersions()` scanned `getInstalledVersions()` twice and invoked `getActiveCompilerVersion()` even when `selectedCompilerVersion` was set.
   - Inactive cards only exposed a delete button with no way to switch active version directly from the cards.
2. **Stale Card Allowing Active Compiler Deletion**:
   - Because card `isActive` was captured at construction time, a stale inactive card allowed the user to delete the currently active compiler.
3. **Bogus Download Quick Fix for Unknown Language/Compiler Versions**:
   - Writing `pragma language_version >= 0.28.0;` (unsupported) or `pragma compiler_version 9.9.9;` offered `"Download and switch project compiler..."` for `0.28.0` / `9.9.9` instead of flagging the version as unknown and offering only `"Update pragma to match active compiler"`.
4. **Silent Compiler Download Failures & Non-Login WSL `yarn` Fallback**:
   - Clicking an uninstalled compiler version only tried 3 hardcoded `.zip` URLs and a non-login `bash -c` WSL `yarn` call, then failed silently with zero user notification.

## Context

Surfaced while auditing [`.ai/future-improvements/p-6-toolchain-panel-sync-and-import-validation.md`](../future-improvements/p-6-toolchain-panel-sync-and-import-validation.md) and testing `pragma language_version >= 0.28.0;` and compiler switching in the Compact Compiler sidebar tool window.

## Root Cause

1. **Missing Bus Subscription & Duplicate Scans (`CompactCompilerPanel`)**:
   - `CompactCompilerPanel` never subscribed to `CompactCompilerEventListener.TOPIC`, ran `getInstalledVersions()` twice per refresh, and `CompactToolchainSelectionHandler.handleSelection` did not call `onVersionsRefreshed.run()` or `CompactProblemUtil.clearProblemsAndRestart(...)`.
2. **Static `isActive` Snapshot (`CompactInstalledVersionCard`)**:
   - `onDeleteClicked()` checked only the UI field `isActive` instead of querying live `MidnightProjectSettings.selectedCompilerVersion` / `CompactToolchainUtil.getActiveCompilerVersion(project)`.
3. **Unchecked Fallback in `resolveToolchainVersionForLanguage` (`CompactVersionManager`)**:
   - `CompactVersionManager.resolveToolchainVersionForLanguage("0.28")` returned `"0.28.0"` when not found in `RELEASES`, and `CompactPragmaVersionInspection.buildCompilerQuickFixes` blindly added `CompactSwitchCompilerQuickFix` without checking if the version exists in `RELEASES` / `KNOWN_VERSIONS`. (Coincidentally, toolchain `0.28.0` was an older compiler for Language `0.20.0`.)
4. **Boolean-Only Installer & Non-Login WSL Shell (`CompactVersionInstaller`)**:
   - `installVersion(...)` returned only `boolean` (discarding HTTP status and `yarn` stderr), only checked 3 static `.zip` URLs, and launched `wsl.exe -e bash -c` without login `PATH`.

## Investigation

1. Traced `CompactPragmaFormImpl.getRequiredVersion()` → `CompactPragmaVersionInspection.buildCompilerQuickFixes()` → `CompactVersionManager.resolveToolchainVersionForLanguage()` → `CompactVersionInstaller.downloadOfficialRelease()`.
2. Audited `CompactCompilerPanel.refreshVersions()`, `CompactCompilerEventListener.TOPIC`, and `CompactInstalledVersionCard.onDeleteClicked()`.
3. Followed TDD (Red → Green → Review → Verify) across each slice with JetBrains MCP `lint_files` / `get_file_problems` and `.\scripts\verify-patch.ps1 -AllTests`.

## Solution

1. **Unknown-Version Catalog Guard (`dfea0c6`)**:
   - Added `CompactVersionManager.isKnownLanguageVersion(...)` and `isKnownToolchainVersion(...)`.
   - Updated `CompactPragmaVersionInspection` to skip `"Download and switch"` when the requested version is not in the catalog, emit a clear unsupported-version message, and keep only `CompactUpdatePragmaQuickFix` (while still offering local custom-installed compilers if present).
2. **Fast Tool-Window Sync, Debounced Card Activation & Live Delete Guard (`759d4de`)**:
   - Subscribed `CompactCompilerPanel` to `CompactCompilerEventListener.TOPIC`, eliminated the duplicate `getInstalledVersions()` scan, skipped `getActiveCompilerVersion()` when `selectedCompilerVersion` is set, and added `refreshGeneration` ordering.
   - Added clickable card activation on `CompactInstalledVersionCard` with optimistic UI updates and a 250 ms `Alarm` (`SWING_THREAD`) debounce in `CompactCompilerPanel`.
   - Added `isLiveActiveVersion()` guard in `CompactInstalledVersionCard.onDeleteClicked()` to block deleting the active compiler and trigger panel refresh.
   - Updated `CompactToolchainSelectionHandler.activateInstalledVersion(...)` to refresh cards, update `compilerPath`, and restart `DaemonCodeAnalyzer`.
3. **Live GitHub Release Lookup, Archive Support & Error Feedback (`68734c6`)**:
   - Added `CompactReleaseAssetResolver` to query GitHub Releases API for matching OS/arch `.zip`/`.tar.gz`/`.tgz`/`.tar.xz` assets before falling back to static URLs.
   - Added `CompactVersionInstaller.InstallResult`, `tar` extraction support, `bash -lc` in WSL for `yarn fetch-compactc`, and `NotificationType.ERROR` balloons in `CompactVersionInstaller.ensureAndSwitchVersion` and `CompactToolchainSelectionHandler.handleDownloadResult`.

## Verification

- **JetBrains MCP (`get_file_problems`, `lint_files`)**: 0 errors and 0 lint warnings across all touched production and test files.
- **Verification Harness (`.\scripts\verify-patch.ps1 -AllTests`)**:
  - Compilation, Checkstyle (`FileLength <= 400`, `MethodLength <= 40`), and Plugin Verification: **PASSED**
  - Full Test Suite: **840 tests, 0 failures, 0 skipped** (including `CompactPragmaVersionInspectionTest` 11/11, `CompactCompilerPanelTest` 11/11, `CompactVersionManagerTest` 15/15, `CompactToolchainSelectionHandlerTest` 1/1).

## Prevention / Lesson

- Never fall back silently on network/CLI toolchain operations or let language-to-toolchain resolution treat unknown versions as valid download targets without validating against the release catalog.
- Never rely on cached Swing UI flags (`isActive`) for destructive operations; always re-verify live project settings before deleting resources.

## Related Files

- `src/main/java/dev/verloren/midnight/version/CompactVersionManager.java`
- `src/main/java/dev/verloren/midnight/version/CompactVersionInstaller.java`
- `src/main/java/dev/verloren/midnight/version/CompactReleaseAssetResolver.java`
- `src/main/java/dev/verloren/midnight/inspection/CompactPragmaVersionInspection.java`
- `src/main/java/dev/verloren/midnight/toolwindow/CompactCompilerPanel.java`
- `src/main/java/dev/verloren/midnight/toolwindow/CompactInstalledVersionCard.java`
- `src/main/java/dev/verloren/midnight/toolwindow/CompactToolchainSelectionHandler.java`
- `src/test/java/dev/verloren/midnight/inspection/CompactPragmaVersionInspectionTest.java`
- `src/test/java/dev/verloren/midnight/toolwindow/CompactCompilerPanelTest.java`
- `src/test/java/dev/verloren/midnight/toolwindow/CompactToolchainSelectionHandlerTest.java`
- `src/test/java/dev/verloren/midnight/version/CompactVersionManagerTest.java`
