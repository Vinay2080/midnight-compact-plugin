package dev.verloren.midnight.toolwindow;

import com.intellij.icons.AllIcons;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.ComboBox;
import com.intellij.openapi.ui.Messages;
import dev.verloren.midnight.annotator.CompactProblemUtil;
import dev.verloren.midnight.settings.MidnightProjectSettings;
import dev.verloren.midnight.settings.MidnightSettingsState;
import dev.verloren.midnight.toolwindow.CompactCompilerPanel.ToolchainItem;
import dev.verloren.midnight.ui.CompactNotificationUtil;
import dev.verloren.midnight.version.CompactVersionInstaller;
import dev.verloren.midnight.version.CompactVersionManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Handles download confirmation, background installation, and cancellation fallbacks
 * for toolchain items selected in {@link CompactCompilerPanel}.
 */
final class CompactToolchainSelectionHandler {
  private final Project project;
  private final ComboBox<ToolchainItem> versionComboBox;
  private final Runnable onVersionsRefreshed;

  CompactToolchainSelectionHandler(
      @NotNull Project project,
      @NotNull ComboBox<ToolchainItem> versionComboBox,
      @NotNull Runnable onVersionsRefreshed
  ) {
    this.project = project;
    this.versionComboBox = versionComboBox;
    this.onVersionsRefreshed = onVersionsRefreshed;
  }

  void handleSelection(@NotNull ToolchainItem selected, @NotNull SelectionGuard guard) {
    if (selected.isInstalled()) {
      activateInstalledVersion(selected.version());
      return;
    }

    int choice = Messages.showYesNoDialog(
        project,
        "Compact compiler v" + selected.version() + " is not installed locally.\n"
            + "Would you like to download and install it now?",
        "Download Compact Compiler",
        "Download",
        "Cancel",
        AllIcons.Actions.Download
    );

    if (choice == Messages.YES) {
      triggerVersionDownload(selected.version(), guard);
    } else {
      revertToInstalledVersion(selected.version(), guard);
    }
  }

  void revertToInstalledVersion(@NotNull String fallbackVersion, @NotNull SelectionGuard guard) {
    String revertTarget = findFirstInstalledVersion();
    if (revertTarget != null) {
      guard.runWithoutEvents(() -> {
        for (int i = 0; i < versionComboBox.getItemCount(); i++) {
          ToolchainItem it = versionComboBox.getItemAt(i);
          if (it != null && it.version().equals(revertTarget)) {
            versionComboBox.setSelectedIndex(i);
            break;
          }
        }
      });
      applySelectedVersion(revertTarget);
    } else {
      applySelectedVersion(fallbackVersion);
    }
  }

  @Nullable String findFirstInstalledVersion() {
    for (int i = 0; i < versionComboBox.getItemCount(); i++) {
      ToolchainItem it = versionComboBox.getItemAt(i);
      if (it != null && it.isInstalled()) {
        return it.version();
      }
    }
    return null;
  }

  /**
   * Applies the selected installed version, refreshes panel cards, and restarts code analysis.
   */
  void activateInstalledVersion(@NotNull String version) {
    applySelectedVersion(version);
    onVersionsRefreshed.run();
    CompactProblemUtil.clearProblemsAndRestart(project, null);
  }

  void applySelectedVersion(@NotNull String version) {
    MidnightProjectSettings settings = MidnightProjectSettings.getInstance(project);
    if (settings != null) {
      settings.selectedCompilerVersion = version;
    }
    String installedExe = CompactVersionManager.getInstalledExecutable(version);
    if (installedExe != null) {
      MidnightSettingsState state = MidnightSettingsState.getInstance();
      if (state != null) {
        state.compilerPath = installedExe;
      }
    }
  }

  private void triggerVersionDownload(@NotNull String version, @NotNull SelectionGuard guard) {
    ProgressManager.getInstance().run(
        new Task.Backgroundable(project, "Downloading Compact Compiler v" + version, true) {
          @Override
          public void run(@NotNull ProgressIndicator indicator) {
            CompactVersionInstaller.InstallResult result =
                CompactVersionManager.installVersionWithResult(version, project.getBasePath(), indicator);
            ApplicationManager.getApplication().invokeLater(() -> {
              if (!project.isDisposed()) {
                handleDownloadResult(version, result, guard);
              }
            });
          }
        }
    );
  }

  /**
   * Applies the downloaded compiler on success, or reverts the dropdown and notifies the user with the failure reason.
   */
  void handleDownloadResult(
      @NotNull String version,
      @NotNull CompactVersionInstaller.InstallResult result,
      @NotNull SelectionGuard guard
  ) {
    if (result.success()) {
      activateInstalledVersion(version);
      return;
    }
    revertToInstalledVersion(version, guard);
    String reason = result.errorMessage() != null ? result.errorMessage() : "Unknown installation failure";
    CompactNotificationUtil.notifyUser(
        project,
        "Failed to install Compact compiler v" + version + ": " + reason,
        NotificationType.ERROR
    );
  }

  @FunctionalInterface
  interface SelectionGuard {
    void runWithoutEvents(Runnable action);
  }
}
