package dev.verloren.midnight.toolwindow;

import com.intellij.openapi.ui.ComboBox;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.ui.components.JBPanel;
import com.intellij.util.TimeoutUtil;
import dev.verloren.midnight.settings.MidnightProjectSettings;

import javax.swing.JButton;
import javax.swing.JLabel;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public class CompactCompilerPanelTest extends BasePlatformTestCase {

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(null);
  }

  @Override
  protected void tearDown() throws Exception {
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(null);
    super.tearDown();
  }

  public void testTypingSpaceAfterExportDoesNotFreezeOrThrow() {
    myFixture.configureByText("test.compact", "pragma language_version >= 0.23;\n\nexport<caret>");
    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);
    myFixture.type(' ');
    myFixture.checkResult("pragma language_version >= 0.23;\n\nexport <caret>");
    PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
  }

  public void testDropdownPopulatesKnownVersionsAndSyncsSelection() {
    MidnightProjectSettings settings = MidnightProjectSettings.getInstance(getProject());
    settings.selectedCompilerVersion = "0.35.0";

    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    panel.refreshVersions();
    waitForVersions(panel, "0.35.0");

    ComboBox<CompactCompilerPanel.ToolchainItem> combo = panel.getVersionComboBox();
    assertNotNull("ComboBox should not be null", combo);
    assertTrue("ComboBox should contain items", combo.getItemCount() > 0);

    CompactCompilerPanel.ToolchainItem selected = (CompactCompilerPanel.ToolchainItem) combo.getSelectedItem();
    assertNotNull("Selected item should not be null", selected);
    assertEquals("0.35.0", selected.version());
    assertTrue("Display string should mention Ledger 9", selected.display().contains("Midnight Ledger 9"));
  }

  public void testDropdownPopulatesMultipleVersions() {
    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    panel.refreshVersions();
    waitForVersions(panel, "0.34.0");

    ComboBox<CompactCompilerPanel.ToolchainItem> combo = panel.getVersionComboBox();
    assertTrue("ComboBox should contain 0.34.0", combo.getItemCount() > 1);
  }

  public void testDropdownItemTracksInstallationStatus() {
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(
            new LinkedHashMap<>(Map.of("0.35.0", "/dummy/path/compactc"))
    );

    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    panel.refreshVersions();
    waitForVersions(panel, "0.35.0");

    ComboBox<CompactCompilerPanel.ToolchainItem> combo = panel.getVersionComboBox();
    CompactCompilerPanel.ToolchainItem item35 = null;
    CompactCompilerPanel.ToolchainItem item34 = null;
    for (int i = 0; i < combo.getItemCount(); i++) {
      CompactCompilerPanel.ToolchainItem it = combo.getItemAt(i);
      if (it != null && "0.35.0".equals(it.version())) {
        item35 = it;
      }
      if (it != null && "0.34.0".equals(it.version())) {
        item34 = it;
      }
    }

    assertNotNull("0.35.0 must be in dropdown", item35);
    assertTrue("0.35.0 should be marked as installed", item35.isInstalled());

    assertNotNull("0.34.0 must be in dropdown", item34);
    assertFalse("0.34.0 should not be marked as installed", item34.isInstalled());
  }

  public void testRevertToInstalledVersionFallback() {
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(
            new LinkedHashMap<>(Map.of("0.35.0", "/dummy/path/compactc"))
    );

    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    panel.refreshVersions();
    waitForVersions(panel, "0.35.0");

    CompactToolchainSelectionHandler handler = new CompactToolchainSelectionHandler(
            getProject(),
            panel.getVersionComboBox(),
            panel::refreshVersions
    );

    handler.revertToInstalledVersion("0.34.0", Runnable::run);

    CompactCompilerPanel.ToolchainItem selected =
            (CompactCompilerPanel.ToolchainItem) panel.getVersionComboBox().getSelectedItem();
    assertNotNull(selected);
    assertEquals("0.35.0", selected.version());
    assertEquals("0.35.0", MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion);
  }

  public void testInstalledCardsRenderActiveAndInactiveWithDeleteButton() {
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(
            new LinkedHashMap<>(Map.of(
                    "0.35.0", "/dummy/bin/compactc-0.35.0",
                    "0.34.0", "/dummy/bin/compactc-0.34.0"
            ))
    );
    MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion = "0.35.0";

    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    panel.refreshVersions();
    waitForVersions(panel, "0.35.0");
    waitForCards(panel, 2);

    JBPanel<?> container = panel.getCardsContainer();
    CompactInstalledVersionCard card35 = null;
    CompactInstalledVersionCard card34 = null;
    for (Component c : container.getComponents()) {
      if (c instanceof CompactInstalledVersionCard card) {
        if ("0.35.0".equals(card.getVersion())) card35 = card;
        if ("0.34.0".equals(card.getVersion())) card34 = card;
      }
    }

    assertNotNull("0.35.0 card must be rendered", card35);
    assertTrue("0.35.0 card must be active", card35.isActive());

    assertNotNull("0.34.0 card must be rendered", card34);
    assertFalse("0.34.0 card must not be active", card34.isActive());

    // Verify card35 has no delete button (active protection)
    assertFalse("Active card35 must not contain delete JButton", hasDeleteButton(card35));
    // Verify card34 has a delete button
    assertTrue("Inactive card34 must contain delete JButton", hasDeleteButton(card34));
  }

  public void testPanelContainsNoRunButtonOrAdvancedOptions() {
    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    assertNoButtonOrAdvancedControls(panel);
  }

  public void testTopicNotificationImmediatelyRefreshesCardsAfterDownload() {
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(
            new LinkedHashMap<>(Map.of("0.34.0", "/dummy/bin/compactc-0.34.0"))
    );
    MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion = "0.34.0";

    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    panel.refreshVersions();
    waitForCards(panel, 1);

    // Simulate Quick-Fix completing a download of 0.35.0 and publishing TOPIC
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(
            new LinkedHashMap<>(Map.of(
                    "0.35.0", "/dummy/bin/compactc-0.35.0",
                    "0.34.0", "/dummy/bin/compactc-0.34.0"
            ))
    );
    MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion = "0.35.0";
    getProject().getMessageBus().syncPublisher(CompactCompilerEventListener.TOPIC).onCompilerStateChanged();

    waitForCards(panel, 2);
    waitForCardActive(panel, "0.35.0");

    CompactInstalledVersionCard card35 = findCard(panel, "0.35.0");
    assertNotNull("Newly downloaded 0.35.0 card must appear after topic update", card35);
    assertTrue("Newly downloaded 0.35.0 card must be active", card35.isActive());
  }

  public void testDropdownSelectionUpdatesCardsImmediately() {
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(
            new LinkedHashMap<>(Map.of(
                    "0.35.0", "/dummy/bin/compactc-0.35.0",
                    "0.34.0", "/dummy/bin/compactc-0.34.0"
            ))
    );
    MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion = "0.35.0";

    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    panel.refreshVersions();
    waitForCards(panel, 2);

    ComboBox<CompactCompilerPanel.ToolchainItem> combo = panel.getVersionComboBox();
    for (int i = 0; i < combo.getItemCount(); i++) {
      CompactCompilerPanel.ToolchainItem item = combo.getItemAt(i);
      if (item != null && "0.34.0".equals(item.version())) {
        combo.setSelectedIndex(i);
        break;
      }
    }

    waitForCardActive(panel, "0.34.0");
    CompactInstalledVersionCard card34 = findCard(panel, "0.34.0");
    CompactInstalledVersionCard card35 = findCard(panel, "0.35.0");
    assertNotNull(card34);
    assertNotNull(card35);
    assertTrue("Selected 0.34.0 card must become active", card34.isActive());
    assertFalse("Previous 0.35.0 card must become inactive", card35.isActive());
  }

  public void testRapidCardClicksDebounceToLastVersion() {
    dev.verloren.midnight.version.CompactVersionManager.setInstalledVersionsForTesting(
            new LinkedHashMap<>(Map.of(
                    "0.35.0", "/dummy/bin/compactc-0.35.0",
                    "0.34.0", "/dummy/bin/compactc-0.34.0",
                    "0.31.1", "/dummy/bin/compactc-0.31.1"
            ))
    );
    MidnightProjectSettings settings = MidnightProjectSettings.getInstance(getProject());
    settings.selectedCompilerVersion = "0.35.0";

    CompactCompilerPanel panel = new CompactCompilerPanel(getProject());
    Disposer.register(getTestRootDisposable(), panel);

    panel.refreshVersions();
    waitForCards(panel, 3);

    AtomicInteger commitCount = new AtomicInteger(0);
    getProject().getMessageBus().connect(getTestRootDisposable())
            .subscribe(CompactCompilerEventListener.TOPIC, commitCount::incrementAndGet);

    CompactInstalledVersionCard card34 = findCard(panel, "0.34.0");
    CompactInstalledVersionCard card311 = findCard(panel, "0.31.1");
    assertNotNull(card34);
    assertNotNull(card311);

    dispatchClick(card34);
    dispatchClick(card311);

    long deadline = System.currentTimeMillis() + 5000;
    while (System.currentTimeMillis() < deadline && !"0.31.1".equals(settings.selectedCompilerVersion)) {
      PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
      TimeoutUtil.sleep(25);
    }
    PlatformTestUtil.dispatchAllEventsInIdeEventQueue();

    assertEquals("Last clicked version 0.31.1 must be committed", "0.31.1", settings.selectedCompilerVersion);
    assertEquals("Rapid clicks must debounce into a single activation commit", 1, commitCount.get());
  }

  public void testStaleInactiveCardBlocksDeletingLiveActiveCompiler() {
    MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion = "0.34.0";
    AtomicInteger refreshCount = new AtomicInteger(0);

    // Construct card with stale isActive=false even though 0.34.0 is live-active in settings
    CompactInstalledVersionCard staleCard = new CompactInstalledVersionCard(
            getProject(),
            "0.34.0",
            false,
            refreshCount::incrementAndGet
    );

    JButton deleteBtn = findDeleteButton(staleCard);
    assertNotNull("Stale inactive card has a delete button", deleteBtn);
    deleteBtn.doClick();

    assertEquals("Live active guard must block deletion and trigger refresh", 1, refreshCount.get());
    assertEquals("0.34.0", MidnightProjectSettings.getInstance(getProject()).selectedCompilerVersion);
  }

  private void dispatchClick(Component target) {
    target.dispatchEvent(new MouseEvent(target, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0, 5, 5, 1, false));
  }

  private CompactInstalledVersionCard findCard(CompactCompilerPanel panel, String version) {
    for (Component c : panel.getCardsContainer().getComponents()) {
      if (c instanceof CompactInstalledVersionCard card && version.equals(card.getVersion())) {
        return card;
      }
    }
    return null;
  }

  private JButton findDeleteButton(Container container) {
    for (Component comp : container.getComponents()) {
      if (comp instanceof JButton btn) return btn;
      if (comp instanceof Container c) {
        JButton nested = findDeleteButton(c);
        if (nested != null) return nested;
      }
    }
    return null;
  }

  private void waitForCardActive(CompactCompilerPanel panel, String version) {
    long deadline = System.currentTimeMillis() + 5000;
    while (System.currentTimeMillis() < deadline) {
      PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
      CompactInstalledVersionCard card = findCard(panel, version);
      if (card != null && card.isActive()) {
        return;
      }
      TimeoutUtil.sleep(50);
    }
  }

  private boolean hasDeleteButton(Container container) {
    return findDeleteButton(container) != null;
  }

  private void assertNoButtonOrAdvancedControls(Container container) {
    for (Component comp : container.getComponents()) {
      if (comp instanceof CompactInstalledVersionCard) {
        continue;
      }
      if (comp instanceof JButton btn && !(container instanceof ComboBox<?>)) {
        String text = btn.getText();
        assertFalse("Tool window must not contain Run Contract button: " + text,
                text != null && text.contains("Run"));
        assertNull("Tool window must not contain an action button outside JComboBox", btn.getAction());
      }
      if (comp instanceof JLabel label) {
        String text = label.getText();
        if (text != null) {
          assertFalse("Tool window must not contain Advanced Options label",
                  text.contains("Advanced Options"));
          assertFalse("Tool window must not contain Run Contract label",
                  text.contains("Run Contract"));
        }
      }
      if (comp instanceof Container childContainer && !(childContainer instanceof ComboBox<?>)) {
        assertNoButtonOrAdvancedControls(childContainer);
      }
    }
  }

  private void waitForVersions(CompactCompilerPanel panel, String expectedVersion) {
    long deadline = System.currentTimeMillis() + 5000;
    while (System.currentTimeMillis() < deadline) {
      PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
      ComboBox<CompactCompilerPanel.ToolchainItem> combo = panel.getVersionComboBox();
      for (int i = 0; i < combo.getItemCount(); i++) {
        CompactCompilerPanel.ToolchainItem item = combo.getItemAt(i);
        if (item != null && expectedVersion.equals(item.version())) {
          return;
        }
      }
      TimeoutUtil.sleep(50);
    }
  }

  @SuppressWarnings("SameParameterValue")
  private void waitForCards(CompactCompilerPanel panel, int expectedCount) {
    long deadline = System.currentTimeMillis() + 5000;
    while (System.currentTimeMillis() < deadline) {
      PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
      int count = 0;
      for (Component c : panel.getCardsContainer().getComponents()) {
        if (c instanceof CompactInstalledVersionCard) count++;
      }
      if (count >= expectedCount) {
        return;
      }
      TimeoutUtil.sleep(50);
    }
  }
}
