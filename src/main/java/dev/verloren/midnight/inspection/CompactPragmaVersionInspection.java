package dev.verloren.midnight.inspection;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.LocalQuickFix;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import dev.verloren.midnight.annotator.CompactSwitchCompilerQuickFix;
import dev.verloren.midnight.annotator.CompactUpdatePragmaQuickFix;
import dev.verloren.midnight.psi.CompactPragmaForm;
import dev.verloren.midnight.run.CompactToolchainUtil;
import dev.verloren.midnight.version.CompactSemVerUtil;
import dev.verloren.midnight.version.CompactVersionManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Inspection validating that the project's configured Compact compiler satisfies
 * the contract's {@code pragma language_version} (or {@code pragma compiler_version}) directive.
 *
 * <h3>IntelliJ Platform Subsystem Role & Calling Pipeline</h3>
 * <p>
 * Bridges language file directives with toolchain management:
 * <ul>
 *   <li><b>SemVer Evaluation:</b> Uses {@link CompactSemVerUtil#satisfiesConstraint} to compare
 *       the active compiler version against SemVer constraints (e.g. {@code ^0.2.0}, {@code >=0.1.0}).</li>
 *   <li><b>Quick Fixes:</b> Offers two automated quick-fixes:
 *       <ol>
 *         <li>{@link CompactSwitchCompilerQuickFix}: Switches the project SDK / active toolchain to an installed
 *             or downloadable compiler satisfying the pragma.</li>
 *         <li>{@link CompactUpdatePragmaQuickFix}: Updates the pragma directive in the file to match the active compiler.</li>
 *       </ol>
 *   </li>
 * </ul>
 * </p>
 *
 * <h3>Threading Contract</h3>
 * <ul>
 *   <li><b>Inspection Pass:</b> Runs in a Read Action ({@code @RequiresReadLock}) on background worker threads.</li>
 *   <li><b>Toolchain Resolution:</b> Version checks query cached metadata from {@link CompactVersionManager}
 *       and {@link CompactToolchainUtil}.</li>
 * </ul>
 *
 * @see dev.verloren.midnight.version.CompactVersionManager
 * @see dev.verloren.midnight.version.CompactSemVerUtil
 * @see dev.verloren.midnight.annotator.CompactSwitchCompilerQuickFix
 * @see dev.verloren.midnight.annotator.CompactUpdatePragmaQuickFix
 */
public class CompactPragmaVersionInspection extends LocalInspectionTool {

  @Override
  public String getStaticDescription() {
    return "Validates that the active Compact compiler satisfies the contract's pragma language_version requirement.";
  }

  @Override
  public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
    return new PsiElementVisitor() {
      @Override
      public void visitElement(@NotNull PsiElement element) {
        if (element instanceof CompactPragmaForm pragma) {
          checkPragma(pragma, holder);
        }
      }
    };
  }

  /**
   * Validates a pragma form against the project's active Compact compiler version.
   */
  private static void checkPragma(@NotNull CompactPragmaForm pragma, @NotNull ProblemsHolder holder) {
    // Step 1: Extract constraint text from pragma form
    String constraint = pragma.getConstraintText();
    if (constraint == null || constraint.trim().isEmpty()) {
      constraint = pragma.getRequiredVersion();
    }
    if (constraint == null || constraint.trim().isEmpty()) {
      return;
    }

    // Step 2: Differentiate compiler_version vs language_version
    PsiElement id = pragma.getPragmaIdentifier();
    String idText = id != null ? id.getText() : "language_version";
    boolean isCompilerPragma = "compiler_version".equals(idText);

    String activeVer = CompactToolchainUtil.getActiveCompilerVersion(holder.getProject());
    String reqVer = pragma.getRequiredVersion();

    // Step 3: Handle case where no compiler is configured or installed
    if (activeVer == null || activeVer.trim().isEmpty()) {
      List<LocalQuickFix> fixes = buildCompilerQuickFixes(constraint, reqVer, isCompilerPragma, null);
      String desc = buildMissingCompilerDescription(constraint, reqVer, isCompilerPragma, fixes.isEmpty());
      holder.registerProblem(pragma, desc, ProblemHighlightType.GENERIC_ERROR_OR_WARNING, fixes.toArray(LocalQuickFix.EMPTY_ARRAY));
      return;
    }

    // Step 4: Validate active version against SemVer constraint
    String effectiveActiveVer = isCompilerPragma ? activeVer : CompactVersionManager.getLanguageVersionForToolchain(activeVer);
    if (!CompactSemVerUtil.satisfiesConstraint(effectiveActiveVer, constraint)) {
      List<LocalQuickFix> fixes = buildCompilerQuickFixes(constraint, reqVer, isCompilerPragma, activeVer);
      boolean noCompilerFixes = fixes.isEmpty();
      fixes.add(new CompactUpdatePragmaQuickFix(activeVer));
      String desc = buildMismatchDescription(constraint, reqVer, isCompilerPragma, activeVer, effectiveActiveVer, noCompilerFixes);
      holder.registerProblem(pragma, desc, ProblemHighlightType.GENERIC_ERROR_OR_WARNING, fixes.toArray(LocalQuickFix.EMPTY_ARRAY));
    }
  }

  /**
   * Formats the problem description when no active Compact compiler is configured.
   */
  private static @NotNull String buildMissingCompilerDescription(
      @NotNull String constraint,
      @Nullable String reqVer,
      boolean isCompilerPragma,
      boolean noCompilerFixes
  ) {
    if (noCompilerFixes && reqVer != null && !reqVer.isBlank() && !isKnownTargetVersion(reqVer, isCompilerPragma)) {
      return "Unknown or unsupported Compact " + (isCompilerPragma ? "compiler" : "language")
          + " version '" + reqVer + "' — no matching compiler is available to download or switch to.";
    }
    return "No Compact compiler configured or installed satisfying pragma '" + constraint + "'";
  }

  /**
   * Formats the problem description when the active compiler does not satisfy the pragma constraint.
   */
  private static @NotNull String buildMismatchDescription(
      @NotNull String constraint,
      @Nullable String reqVer,
      boolean isCompilerPragma,
      @NotNull String activeVer,
      @NotNull String effectiveActiveVer,
      boolean noCompilerFixes
  ) {
    if (noCompilerFixes && reqVer != null && !reqVer.isBlank() && !isKnownTargetVersion(reqVer, isCompilerPragma)) {
      return isCompilerPragma
          ? "Unknown or unsupported Compact compiler version '" + reqVer + "' (active compiler v" + activeVer + "). Update pragma to match the active compiler."
          : "Unknown or unsupported Compact language version '" + reqVer + "' (active compiler v" + activeVer + ", Language v" + effectiveActiveVer + "). Update pragma to match the active compiler.";
    }
    return isCompilerPragma
        ? "Compact compiler (v" + activeVer + ") does not satisfy pragma constraint '" + constraint + "'"
        : "Compact compiler (v" + activeVer + ", Language v" + effectiveActiveVer + ") does not satisfy pragma constraint '" + constraint + "'";
  }

  /**
   * Returns whether {@code reqVer} is a recognized release version in {@link CompactVersionManager}.
   */
  private static boolean isKnownTargetVersion(@Nullable String reqVer, boolean isCompilerPragma) {
    if (reqVer == null || reqVer.isBlank()) {
      return false;
    }
    return isCompilerPragma
        ? CompactVersionManager.isKnownToolchainVersion(reqVer)
        : CompactVersionManager.isKnownLanguageVersion(reqVer);
  }

  /**
   * Assembles quick-fix options for switching or installing compatible compiler toolchains.
   */
  private static @NotNull List<LocalQuickFix> buildCompilerQuickFixes(
      @NotNull String constraint,
      @Nullable String reqVer,
      boolean isCompilerPragma,
      @Nullable String activeVer
  ) {
    List<LocalQuickFix> fixes = new ArrayList<>();
    Set<String> addedToolchains = new HashSet<>();
    Set<String> addedLanguageVersions = new HashSet<>();

    // 1. Prioritize already downloaded/installed versions that satisfy the constraint, sorted newest first
    SequencedMap<String, String> installed = CompactVersionManager.getInstalledVersions();
    List<String> sortedToolchains = new ArrayList<>(installed.keySet());
    sortedToolchains.sort(CompactSemVerUtil.DESCENDING_COMPARATOR);

    for (String installedToolchain : sortedToolchains) {
      String cleanToolchain = CompactVersionManager.cleanVersion(installedToolchain);
      if (activeVer != null && cleanToolchain.equals(CompactVersionManager.cleanVersion(activeVer))) {
        continue; // Active compiler already failed the constraint
      }

      String targetCheckVer = isCompilerPragma
          ? cleanToolchain
          : CompactVersionManager.getLanguageVersionForToolchain(cleanToolchain);

      // Avoid duplicate suggestions for the same language version if multiple patch toolchains are installed
      if (!isCompilerPragma && !addedLanguageVersions.add(targetCheckVer)) {
        continue;
      }

      if (CompactSemVerUtil.satisfiesConstraint(targetCheckVer, constraint)) {
        fixes.add(new CompactSwitchCompilerQuickFix(targetCheckVer, isCompilerPragma, cleanToolchain));
        addedToolchains.add(cleanToolchain);
      }
    }

    // 2. Offer to download and switch only if the requested version exists in the known release catalog
    if (reqVer != null && !reqVer.isBlank() && isKnownTargetVersion(reqVer, isCompilerPragma)) {
      String reqToolchain = isCompilerPragma
          ? CompactVersionManager.cleanVersion(reqVer)
          : CompactVersionManager.resolveToolchainVersionForLanguage(reqVer);
      if (!addedToolchains.contains(reqToolchain)) {
        fixes.add(new CompactSwitchCompilerQuickFix(reqVer, isCompilerPragma));
      }
    }

    return fixes;
  }
}
