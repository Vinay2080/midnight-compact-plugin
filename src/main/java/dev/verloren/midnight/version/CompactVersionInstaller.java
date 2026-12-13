package dev.verloren.midnight.version;

import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.CapturingProcessHandler;
import com.intellij.execution.process.ProcessOutput;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.util.io.FileUtil;
import dev.verloren.midnight.run.CompactToolchainUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Handles network downloads, archive extraction, and CLI fetching of Compact compiler releases.
 */
public final class CompactVersionInstaller {
  private static final Logger LOG = Logger.getInstance(CompactVersionInstaller.class);

  /**
   * Outcome of an installation attempt including diagnostic failure context when unsuccessful.
   */
  public record InstallResult(boolean success, @Nullable String errorMessage) {}

  private CompactVersionInstaller() {
  }

  public static boolean installVersion(
      @NotNull String version,
      @Nullable String projectBasePath,
      @Nullable ProgressIndicator indicator
  ) {
    return installVersionWithResult(version, projectBasePath, indicator).success();
  }

  /**
   * Installs {@code version} and returns an {@link InstallResult} carrying any failure reason.
   */
  public static @NotNull InstallResult installVersionWithResult(
      @NotNull String version,
      @Nullable String projectBasePath,
      @Nullable ProgressIndicator indicator
  ) {
    String cleanVer = CompactVersionManager.cleanVersion(version);
    File targetDir = CompactVersionManager.getVersionDirectory(cleanVer);

    if (targetDir.exists() && CompactVersionManager.isVersionInstalled(cleanVer)) {
      LOG.info("Version " + cleanVer + " is already installed at: " + targetDir.getAbsolutePath());
      return new InstallResult(true, null);
    }
    if (!targetDir.exists() && !targetDir.mkdirs()) {
      return new InstallResult(false, "Could not create version directory: " + targetDir.getAbsolutePath());
    }

    if (indicator != null) {
      indicator.setText("Downloading Compact compiler v" + cleanVer + "...");
    }

    InstallResult downloadResult = downloadOfficialReleaseWithResult(cleanVer, targetDir, indicator);
    if (downloadResult.success()) {
      recordInstalledExecutable(targetDir, cleanVer);
      return downloadResult;
    }

    if (indicator != null) {
      indicator.setText("Fetching Compact compiler via yarn fetch-compactc...");
    }
    InstallResult yarnResult = fetchViaYarnCliWithResult(cleanVer, targetDir, projectBasePath, indicator);
    if (yarnResult.success()) {
      recordInstalledExecutable(targetDir, cleanVer);
      return yarnResult;
    }

    File[] files = targetDir.listFiles();
    if (files == null || files.length == 0) {
      FileUtil.delete(targetDir);
    }
    return new InstallResult(false, downloadResult.errorMessage() + "; " + yarnResult.errorMessage());
  }

  public static boolean fetchViaYarnCli(
      @NotNull String cleanVer,
      @NotNull File targetDir,
      @Nullable String projectBasePath,
      @Nullable ProgressIndicator indicator
  ) {
    return fetchViaYarnCliWithResult(cleanVer, targetDir, projectBasePath, indicator).success();
  }

  private static @NotNull InstallResult fetchViaYarnCliWithResult(
      @NotNull String cleanVer,
      @NotNull File targetDir,
      @Nullable String projectBasePath,
      @Nullable ProgressIndicator indicator
  ) {
    try {
      GeneralCommandLine cmd = buildYarnCommand(cleanVer, targetDir, projectBasePath);
      CapturingProcessHandler handler = new CapturingProcessHandler(cmd);
      ProcessOutput output = indicator != null
          ? handler.runProcessWithProgressIndicator(indicator, 60_000)
          : handler.runProcess(60_000);

      if (output.getExitCode() == 0) {
        LOG.info("Successfully fetched via yarn fetch-compactc: " + output.getStdout());
        return new InstallResult(true, null);
      }
      String stderr = output.getStderr().trim();
      String detail = stderr.isEmpty() ? "exit code " + output.getExitCode() : stderr.lines().findFirst().orElse("exit code " + output.getExitCode());
      return new InstallResult(false, "yarn fetch-compactc failed (" + detail + ")");
    } catch (Exception e) {
      return new InstallResult(false, "yarn fetch-compactc unavailable (" + e.getMessage() + ")");
    }
  }

  private static @NotNull GeneralCommandLine buildYarnCommand(
      @NotNull String cleanVer,
      @NotNull File targetDir,
      @Nullable String projectBasePath
  ) {
    if (SystemInfo.isWindows && isWslUncPath(targetDir)) {
      String distro = CompactWslStorageHelper.getWslDistribution();
      String wslPath = CompactToolchainUtil.toWslPath(targetDir.getAbsolutePath());
      GeneralCommandLine cmd = new GeneralCommandLine("wsl.exe");
      if (distro != null) {
        cmd.addParameters("-d", distro);
      }
      return cmd.withParameters("-e", "bash", "-lc", "cd '" + wslPath + "' && yarn fetch-compactc --version=" + cleanVer);
    }
    File workDir = (projectBasePath != null && new File(projectBasePath).isDirectory()) ? new File(projectBasePath) : targetDir;
    return new GeneralCommandLine("yarn", "fetch-compactc", "--version=" + cleanVer).withWorkDirectory(workDir);
  }

  public static boolean downloadOfficialRelease(
      @NotNull String version,
      @NotNull File targetDir,
      @Nullable ProgressIndicator indicator
  ) {
    return downloadOfficialReleaseWithResult(version, targetDir, indicator).success();
  }

  private static @NotNull InstallResult downloadOfficialReleaseWithResult(
      @NotNull String version,
      @NotNull File targetDir,
      @Nullable ProgressIndicator indicator
  ) {
    try (HttpClient client = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.ALWAYS)
        .connectTimeout(Duration.ofSeconds(15))
        .build()) {
      String apiUrl = CompactReleaseAssetResolver.fetchGitHubReleaseAssetUrl(client, version);
      List<String> candidates = CompactReleaseAssetResolver.buildCandidateUrls(version, apiUrl);
      return downloadFromCandidates(client, candidates, version, targetDir, indicator);
    } catch (Exception e) {
      LOG.warn("Failed to download or extract Compact compiler v" + version + ": " + e.getMessage(), e);
      return new InstallResult(false, "GitHub download error: " + e.getMessage());
    }
  }

  /**
   * Attempts downloading from each candidate URL in order and reports the failure reason if all fail.
   */
  public static @NotNull InstallResult downloadFromCandidates(
      @NotNull List<String> candidateUrls,
      @NotNull String version,
      @NotNull File targetDir,
      @Nullable ProgressIndicator indicator
  ) {
    try (HttpClient client = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.ALWAYS)
        .connectTimeout(Duration.ofSeconds(15))
        .build()) {
      return downloadFromCandidates(client, candidateUrls, version, targetDir, indicator);
    }
  }

  private static @NotNull InstallResult downloadFromCandidates(
      @NotNull HttpClient client,
      @NotNull List<String> candidateUrls,
      @NotNull String version,
      @NotNull File targetDir,
      @Nullable ProgressIndicator indicator
  ) {
    String lastError = "No release asset URLs succeeded";
    for (String url : candidateUrls) {
      String error = tryDownloadCandidate(client, url, version, targetDir, indicator);
      if (error == null) {
        return new InstallResult(true, null);
      }
      lastError = error;
    }
    return new InstallResult(false, lastError);
  }

  private static @Nullable String tryDownloadCandidate(
      @NotNull HttpClient client,
      @NotNull String url,
      @NotNull String version,
      @NotNull File targetDir,
      @Nullable ProgressIndicator indicator
  ) {
    LOG.info("Attempting to download Compact compiler from: " + url);
    try {
      HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofMinutes(3)).GET().build();
      HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
      if (response.statusCode() != 200) {
        return "HTTP " + response.statusCode() + " from " + url;
      }

      String archiveName = extractArchiveName(url, version);
      File archiveFile = new File(targetDir, archiveName);
      if (!downloadToFile(response, archiveFile, indicator)) {
        return "Download canceled";
      }
      if (indicator != null) {
        indicator.setText("Extracting compiler archive...");
      }
      extractArchive(archiveFile, targetDir);
      FileUtil.delete(archiveFile);
      setExecutablePermissions(targetDir);

      File exe = CompactVersionManager.findExecutableInVersionDir(targetDir);
      if (exe != null) {
        LOG.info("Successfully installed Compact compiler v" + version + " to: " + exe.getAbsolutePath());
        return null;
      }
      return "Archive extracted but compiler binary not found";
    } catch (Exception e) {
      return "Download failed from " + url + ": " + e.getMessage();
    }
  }

  private static @NotNull String extractArchiveName(@NotNull String url, @NotNull String version) {
    int slash = url.lastIndexOf('/');
    String name = slash >= 0 && slash + 1 < url.length() ? url.substring(slash + 1) : "";
    return name.isBlank() ? CompactVersionManager.resolveReleaseAssetName(version) : name;
  }

  private static void extractArchive(@NotNull File archiveFile, @NotNull File targetDir) throws IOException {
    String lower = archiveFile.getName().toLowerCase(java.util.Locale.ROOT);
    if (lower.endsWith(".zip")) {
      extractZip(archiveFile, targetDir);
      return;
    }
    GeneralCommandLine cmd = (SystemInfo.isWindows && isWslUncPath(targetDir))
        ? new GeneralCommandLine("wsl.exe", "-e", "tar", "-xf",
            CompactToolchainUtil.toWslPath(archiveFile.getAbsolutePath()),
            "-C", CompactToolchainUtil.toWslPath(targetDir.getAbsolutePath()))
        : new GeneralCommandLine("tar", "-xf", archiveFile.getAbsolutePath(), "-C", targetDir.getAbsolutePath());
    try {
      ProcessOutput out = new CapturingProcessHandler(cmd).runProcess(60_000);
      if (out.getExitCode() != 0) {
        throw new IOException("tar extraction failed: " + out.getStderr().trim());
      }
    } catch (com.intellij.execution.ExecutionException e) {
      throw new IOException("tar extraction failed: " + e.getMessage(), e);
    }
  }

  private static boolean isWslUncPath(@NotNull File dir) {
    String path = dir.getAbsolutePath();
    return path.startsWith("\\\\wsl") || path.startsWith("//wsl");
  }

  private static boolean downloadToFile(
      @NotNull HttpResponse<InputStream> response,
      @NotNull File zipFile,
      @Nullable ProgressIndicator indicator
  ) throws IOException {
    boolean canceled = false;
    try (InputStream in = response.body();
         OutputStream out = new BufferedOutputStream(new FileOutputStream(zipFile))) {
      byte[] buffer = new byte[8192];
      int read;
      while ((read = in.read(buffer)) != -1) {
        if (indicator != null && indicator.isCanceled()) {
          canceled = true;
          break;
        }
        out.write(buffer, 0, read);
      }
    }
    if (canceled) {
      FileUtil.delete(zipFile);
      return false;
    }
    return true;
  }

  public static void extractZip(@NotNull File zipFile, @NotNull File destDir) throws IOException {
    java.nio.file.Path destDirPath = destDir.toPath().normalize();
    try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
      ZipEntry entry;
      while ((entry = zis.getNextEntry()) != null) {
        File file = new File(destDir, entry.getName());
        java.nio.file.Path targetPath = file.toPath().normalize();
        if (!targetPath.startsWith(destDirPath)) {
          throw new IOException("Zip entry is outside target directory: " + entry.getName());
        }
        if (entry.isDirectory()) {
          if (!file.isDirectory() && !file.mkdirs()) {
            LOG.debug("Could not create directory from zip entry: " + file.getAbsolutePath());
          }
        } else {
          File parent = file.getParentFile();
          if (parent != null && !parent.exists() && !parent.mkdirs()) {
            LOG.debug("Could not create parent directory for zip entry: " + parent.getAbsolutePath());
          }
          try (OutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = zis.read(buffer)) != -1) {
              out.write(buffer, 0, len);
            }
          }
          if (!file.setExecutable(true, false)) {
            LOG.debug("Could not set executable flag on extracted zip entry: " + file.getAbsolutePath());
          }
        }
        zis.closeEntry();
      }
    }
  }

  public static void setExecutablePermissions(@NotNull File dir) {
    File[] files = dir.listFiles();
    if (files != null) {
      for (File f : files) {
        if (f.isDirectory()) {
          setExecutablePermissions(f);
        } else if (!f.setExecutable(true, false)) {
          LOG.debug("Could not set executable flag during recursive directory scan on: " + f.getAbsolutePath());
        }
      }
    }
  }

  /**
   * Ensures {@code toolchainVer} is installed (downloading in background if missing) and activates it.
   */
  public static void ensureAndSwitchVersion(
      @NotNull com.intellij.openapi.project.Project project,
      @NotNull String toolchainVer,
      @Nullable com.intellij.openapi.vfs.VirtualFile vFile
  ) {
    String cleanToolchain = CompactVersionManager.cleanVersion(toolchainVer);
    if (CompactVersionManager.isVersionInstalled(cleanToolchain)) {
      CompactVersionManager.switchAndApplyVersion(project, cleanToolchain, vFile);
      return;
    }
    com.intellij.openapi.progress.ProgressManager.getInstance().run(
        new com.intellij.openapi.progress.Task.Backgroundable(project, "Downloading Compact Compiler v" + cleanToolchain, true) {
          @Override
          public void run(@NotNull ProgressIndicator indicator) {
            InstallResult result = installVersionWithResult(cleanToolchain, project.getBasePath(), indicator);
            if (result.success()) {
              CompactVersionManager.switchAndApplyVersion(project, cleanToolchain, vFile);
            } else {
              String reason = result.errorMessage() != null ? result.errorMessage() : "Unknown installation failure";
              com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                if (!project.isDisposed()) {
                  dev.verloren.midnight.ui.CompactNotificationUtil.notifyUser(
                      project, "Failed to install Compact compiler v" + cleanToolchain + ": " + reason,
                      com.intellij.notification.NotificationType.ERROR);
                }
              });
            }
          }
        });
  }

  private static void recordInstalledExecutable(@NotNull File targetDir, @NotNull String cleanVer) {
    CompactWslStorageHelper.chmodWslDirectory();
    File exe = CompactVersionManager.findExecutableInVersionDir(targetDir);
    if (exe != null) {
      CompactVersionManager.cacheExecutableVersion(exe.getAbsolutePath(), cleanVer);
      if (SystemInfo.isWindows && exe.getAbsolutePath().startsWith("\\\\wsl")) {
        CompactVersionManager.cacheExecutableVersion(CompactToolchainUtil.toWslPath(exe.getAbsolutePath()), cleanVer);
      }
    }
  }
}
