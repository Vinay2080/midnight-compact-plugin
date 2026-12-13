package dev.verloren.midnight.toolwindow;

import com.intellij.icons.AllIcons;
import com.intellij.ide.HelpTooltipKt;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.util.text.HtmlChunk;
import com.intellij.ui.JBColor;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBPanel;
import com.intellij.util.ui.JBFont;
import com.intellij.util.ui.JBUI;
import dev.verloren.midnight.run.CompactToolchainUtil;
import dev.verloren.midnight.settings.MidnightProjectSettings;
import dev.verloren.midnight.ui.CompactNotificationUtil;
import dev.verloren.midnight.version.CompactVersionManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;

/**
 * Minimalist card representing a single downloaded/installed Compact compiler.
 *
 * <p>Displays compiler version, language version, and ledger information, along with
 * an "Active" badge or an uninstall button (with confirmation) for inactive versions.
 *
 * <h3>Threading Contract</h3>
 * <ul>
 *   <li>Constructed and mutated strictly on the Event Dispatch Thread (EDT).</li>
 *   <li>Uninstall triggers file system operations through {@link CompactVersionManager}.</li>
 * </ul>
 */
public class CompactInstalledVersionCard extends JBPanel<CompactInstalledVersionCard> {
  private static final Color DEFAULT_BG = JBColor.namedColor("Panel.background", new JBColor(0xF2F2F2, 0x2B2D30));
  private static final Color HOVER_BG = JBColor.namedColor("List.hoverBackground", new JBColor(0xE6EAF0, 0x35383D));

  private final Project project;
  private final String version;
  private final boolean isActive;
  private final Runnable onVersionDeleted;
  private final @Nullable Consumer<String> onVersionActivated;

  public CompactInstalledVersionCard(
          @NotNull Project project,
          @NotNull String version,
          boolean isActive,
          @NotNull Runnable onVersionDeleted
  ) {
    this(project, version, isActive, onVersionDeleted, null);
  }

  /**
   * Constructs a compiler card supporting optional click-to-activate handling for inactive versions.
   */
  @SuppressWarnings("this-escape")
  public CompactInstalledVersionCard(
          @NotNull Project project,
          @NotNull String version,
          boolean isActive,
          @NotNull Runnable onVersionDeleted,
          @Nullable Consumer<String> onVersionActivated
  ) {
    super(new BorderLayout());
    this.project = project;
    this.version = version;
    this.isActive = isActive;
    this.onVersionDeleted = onVersionDeleted;
    this.onVersionActivated = onVersionActivated;

    setOpaque(true);
    setBackground(DEFAULT_BG);
    setBorder(JBUI.Borders.compound(
            JBUI.Borders.customLine(JBColor.border(), 1),
            JBUI.Borders.empty(8, 12)
    ));

    initCardUI();
  }

  private void initCardUI() {
    JBPanel<?> textPanel = createTextPanel();
    add(textPanel, BorderLayout.CENTER);
    add(createActionPanel(), BorderLayout.EAST);
    if (!isActive && onVersionActivated != null) {
      installClickToActivate(textPanel, onVersionActivated);
    }
  }

  private void installClickToActivate(@NotNull JBPanel<?> textPanel, @NotNull Consumer<String> activationHandler) {
    Cursor hand = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
    setCursor(hand);
    textPanel.setCursor(hand);
    HelpTooltipKt.setToolTipText(this, HtmlChunk.text("Click to set Compact v" + version + " as active"));
    HelpTooltipKt.setToolTipText(textPanel, HtmlChunk.text("Click to set Compact v" + version + " as active"));

    MouseAdapter clickHandler = new MouseAdapter() {
      @Override
      public void mouseClicked(MouseEvent e) {
        if (e.getButton() == MouseEvent.BUTTON1 || e.getButton() == MouseEvent.NOBUTTON) {
          activationHandler.accept(version);
        }
      }

      @Override
      public void mouseEntered(MouseEvent e) {
        setBackground(HOVER_BG);
      }

      @Override
      public void mouseExited(MouseEvent e) {
        setBackground(DEFAULT_BG);
      }
    };
    addMouseListener(clickHandler);
    textPanel.addMouseListener(clickHandler);
    for (java.awt.Component child : textPanel.getComponents()) {
      child.addMouseListener(clickHandler);
    }
  }

  private @NotNull JBPanel<?> createTextPanel() {
    String langVer = CompactVersionManager.getLanguageVersionForToolchain(version);
    String ledger = CompactVersionManager.getLedgerVersionForToolchain(version);

    JBLabel titleLabel = new JBLabel("v" + version, AllIcons.Actions.Checked, JBLabel.LEFT);
    titleLabel.setFont(JBFont.label().asBold());

    String desc = "Lang " + langVer + (ledger != null ? " • " + ledger : "");
    JBLabel descLabel = new JBLabel(desc);
    descLabel.setFont(JBFont.small());
    descLabel.setForeground(JBColor.namedColor("Label.infoForeground", JBColor.GRAY));

    JBPanel<?> textPanel = new JBPanel<>(new BorderLayout(0, JBUI.scale(2)));
    textPanel.setOpaque(false);
    textPanel.add(titleLabel, BorderLayout.NORTH);
    textPanel.add(descLabel, BorderLayout.SOUTH);
    return textPanel;
  }

  private @NotNull JBPanel<?> createActionPanel() {
    JBPanel<?> actionPanel = new JBPanel<>(new FlowLayout(FlowLayout.RIGHT, 0, 0));
    actionPanel.setOpaque(false);

    if (isActive) {
      JBLabel activeBadge = new JBLabel("Active");
      activeBadge.setFont(JBFont.small().asBold());
      activeBadge.setForeground(JBColor.namedColor("Label.infoForeground", new JBColor(0x2E7D32, 0x4CAF50)));
      activeBadge.setBorder(JBUI.Borders.empty(2, 6));
      HelpTooltipKt.setToolTipText(activeBadge, HtmlChunk.text("Currently active project toolchain (protected against deletion)"));
      actionPanel.add(activeBadge);
    } else {
      JButton deleteButton = new JButton(AllIcons.Actions.GC);
      deleteButton.setPreferredSize(new Dimension(JBUI.scale(28), JBUI.scale(28)));
      deleteButton.setContentAreaFilled(false);
      deleteButton.setBorderPainted(false);
      deleteButton.setFocusPainted(false);
      deleteButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      HelpTooltipKt.setToolTipText(deleteButton, HtmlChunk.text("Uninstall Compact compiler v" + version));
      deleteButton.addActionListener(_ -> onDeleteClicked());
      actionPanel.add(deleteButton);
    }
    return actionPanel;
  }

  private void onDeleteClicked() {
    if (isLiveActiveVersion()) {
      CompactNotificationUtil.notifyUser(
              project,
              "Cannot uninstall Compact compiler v" + version + " because it is currently active.",
              NotificationType.WARNING
      );
      onVersionDeleted.run();
      return;
    }

    int confirm = Messages.showYesNoDialog(
            project,
            "Are you sure you want to uninstall Compact compiler v" + version + "?",
            "Uninstall Compact Compiler",
            "Uninstall",
            "Cancel",
            Messages.getWarningIcon()
    );
    if (confirm != Messages.YES) {
      return;
    }

    CompactVersionManager.uninstallVersion(version);
    CompactNotificationUtil.notifyUser(
            project,
            "Compact Compiler v" + version + " has been uninstalled.",
            NotificationType.INFORMATION
    );
    onVersionDeleted.run();
  }

  private boolean isLiveActiveVersion() {
    MidnightProjectSettings settings = MidnightProjectSettings.getInstance(project);
    String selected = settings != null && settings.selectedCompilerVersion != null
            ? settings.selectedCompilerVersion.trim()
            : "";
    if (version.equals(selected)) {
      return true;
    }
    String active = CompactToolchainUtil.getActiveCompilerVersion(project);
    return version.equals(active);
  }

  public @NotNull String getVersion() {
    return version;
  }

  public boolean isActive() {
    return isActive;
  }
}
