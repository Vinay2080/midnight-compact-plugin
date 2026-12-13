package dev.verloren.midnight.toolwindow;

import com.intellij.notification.Notification;
import com.intellij.notification.NotificationType;
import com.intellij.notification.Notifications;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import dev.verloren.midnight.settings.MidnightProjectSettings;
import dev.verloren.midnight.version.CompactVersionInstaller;
import dev.verloren.midnight.version.CompactVersionManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CompactToolchainSelectionHandlerTest extends BasePlatformTestCase {

  @Override
  protected void tearDown() throws Exception {
    CompactVersionManager.setInstalledVersionsForTesting(null);
    super.tearDown();
  }

  public void testFailedDownloadRevertsDropdownAndEmitsErrorNotification() {
    CompactVersionManager.setInstalledVersionsForTesting(
        new LinkedHashMap<>(Map.of("0.35.0", "/dummy/bin/compactc-0.35.0"))
    );
    MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion = "0.35.0";

    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);
    waitForComboItem(panel, "0.35.0");

    List<Notification> captured = new ArrayList<>();
    getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(
        Notifications.TOPIC,
        new Notifications() {
          @Override
          public void notify(@org.jetbrains.annotations.NotNull Notification notification) {
            captured.add(notification);
          }
        }
    );

    CompactToolchainSelectionHandler handler = new CompactToolchainSelectionHandler(
        getProject(),
        panel.getVersionComboBox(),
        panel::refreshVersions
    );

    handler.handleDownloadResult(
        "0.34.0",
        new CompactVersionInstaller.InstallResult(false, "HTTP 404 from GitHub"),
        Runnable::run
    );
    PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

    assertEquals("0.35.0", MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion);
    boolean hasErrorNotification = captured.stream().anyMatch(n ->
        n.getType() == NotificationType.ERROR
            && n.getContent().contains("0.34.0")
            && n.getContent().contains("HTTP 404 from GitHub"));
    assertTrue("Expected error notification with failure reason, got: " + captured, hasErrorNotification);
  }

  @SuppressWarnings("SameParameterValue")
  private void waitForComboItem(CompactCompilerPanel panel, String version) {
    long deadline = System.currentTimeMillis() + 5000;
    while (System.currentTimeMillis() < deadline) {
      PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
      for (int i = 0; i < panel.getVersionComboBox().getItemCount(); i++) {
        CompactCompilerPanel.ToolchainItem item = panel.getVersionComboBox().getItemAt(i);
        if (item != null && version.equals(item.version())) {
          return;
        }
      }
      com.intellij.util.TimeoutUtil.sleep(50);
    }
  }
}
