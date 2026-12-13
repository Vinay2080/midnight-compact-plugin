package dev.verloren.midnight.version;

import com.intellij.openapi.util.io.FileUtil;
import org.junit.Assert;
import org.junit.Test;

import java.io.File;
import java.io.IOException;

public class CompactVersionManagerTest {

  @Test
  public void testCleanVersion() {
    Assert.assertEquals("0.26.0", CompactVersionManager.cleanVersion("0.26.0"));
    Assert.assertEquals("0.26.0", CompactVersionManager.cleanVersion("v0.26.0"));
    Assert.assertEquals("0.23.1", CompactVersionManager.cleanVersion("  v0.23.1-rc1  "));
    Assert.assertEquals("1.0.0", CompactVersionManager.cleanVersion("1.0.0"));
    Assert.assertEquals("0.23.0", CompactVersionManager.cleanVersion("0.23"));
    Assert.assertEquals("0.26.0", CompactVersionManager.cleanVersion("0.26"));
  }

  @Test
  public void testFindExecutableInVersionDir() throws IOException {
    File tempDir = FileUtil.createTempDirectory("compact-version-test", null, true);
    try {
      // 1. Create node_modules/.bin/compactc
      File binDir = new File(tempDir, "node_modules/.bin");
      Assert.assertTrue(binDir.mkdirs());
      File exe = new File(binDir, "compactc");
      Assert.assertTrue(exe.createNewFile());

      File found = CompactVersionManager.findExecutableInVersionDir(tempDir);
      Assert.assertNotNull(found);
      Assert.assertTrue(found.getAbsolutePath().contains("compactc"));
    } finally {
      FileUtil.delete(tempDir);
    }
  }

  @Test
  public void testKnownVersions() {
    Assert.assertFalse(CompactVersionManager.KNOWN_VERSIONS.isEmpty());
    Assert.assertTrue(CompactVersionManager.KNOWN_VERSIONS.contains("0.35.0"));
    Assert.assertTrue(CompactVersionManager.KNOWN_VERSIONS.contains("0.34.0"));
    Assert.assertTrue(CompactVersionManager.KNOWN_VERSIONS.contains("0.31.1"));
    Assert.assertTrue(CompactVersionManager.KNOWN_VERSIONS.contains("0.26.0"));
    Assert.assertTrue(CompactVersionManager.KNOWN_VERSIONS.contains("0.23.0"));
  }

  @Test
  public void testResolveToolchainVersionForLanguage() {
    Assert.assertEquals("0.35.0", CompactVersionManager.resolveToolchainVersionForLanguage("0.27.0"));
    Assert.assertEquals("0.35.0", CompactVersionManager.resolveToolchainVersionForLanguage("0.27"));
    Assert.assertEquals("0.34.0", CompactVersionManager.resolveToolchainVersionForLanguage("0.26.0"));
    Assert.assertEquals("0.34.0", CompactVersionManager.resolveToolchainVersionForLanguage("0.26"));
    Assert.assertEquals("0.31.1", CompactVersionManager.resolveToolchainVersionForLanguage("0.23.0"));
    Assert.assertEquals("0.31.1", CompactVersionManager.resolveToolchainVersionForLanguage("0.23"));
    Assert.assertEquals("0.30.0", CompactVersionManager.resolveToolchainVersionForLanguage("0.22.0"));
    Assert.assertEquals("0.29.0", CompactVersionManager.resolveToolchainVersionForLanguage("0.21.0"));
    Assert.assertEquals("0.26.0", CompactVersionManager.resolveToolchainVersionForLanguage("0.18.0"));
    Assert.assertEquals("1.0.0", CompactVersionManager.resolveToolchainVersionForLanguage("1.0.0"));
  }

  @Test
  public void testGetLanguageVersionForToolchain() {
    Assert.assertEquals("0.27.0", CompactVersionManager.getLanguageVersionForToolchain("0.35.0"));
    Assert.assertEquals("0.26.0", CompactVersionManager.getLanguageVersionForToolchain("0.34.0"));
    Assert.assertEquals("0.23.0", CompactVersionManager.getLanguageVersionForToolchain("0.31.1"));
    Assert.assertEquals("0.23.0", CompactVersionManager.getLanguageVersionForToolchain("0.31.0"));
    Assert.assertEquals("0.22.0", CompactVersionManager.getLanguageVersionForToolchain("0.30.0"));
    Assert.assertEquals("0.21.0", CompactVersionManager.getLanguageVersionForToolchain("0.29.0"));
    Assert.assertEquals("0.18.0", CompactVersionManager.getLanguageVersionForToolchain("0.26.0"));
    Assert.assertEquals("0.18.0", CompactVersionManager.getLanguageVersionForToolchain("0.26.2"));
  }

  @Test
  public void testGetVersionDescription() {
    Assert.assertEquals("Language: 0.27.0 | Midnight Ledger 9", CompactVersionManager.getVersionDescription("0.35.0"));
    Assert.assertEquals("Midnight Ledger 9", CompactVersionManager.getLedgerVersionForToolchain("0.35.0"));
    Assert.assertTrue(CompactVersionManager.getVersionDescription("0.35.0").contains("0.27.0"));
    Assert.assertTrue(CompactVersionManager.getVersionDescription("0.35.0").contains("Midnight Ledger 9"));
    Assert.assertTrue(CompactVersionManager.getVersionDescription("0.34.0").contains("0.26.0"));
    Assert.assertTrue(CompactVersionManager.getVersionDescription("0.34.0").contains("Midnight Ledger 9"));
    Assert.assertTrue(CompactVersionManager.getVersionDescription("0.31.1").contains("0.23.0"));
    Assert.assertTrue(CompactVersionManager.getVersionDescription("0.26.0").contains("0.18.0"));
  }

  @Test
  public void testGetReleaseAssetName() {
    String assetName35 = CompactVersionManager.getReleaseAssetName("0.35.0");
    Assert.assertNotNull(assetName35);
    Assert.assertTrue(assetName35.startsWith("compactc_v0.35.0_"));
    Assert.assertTrue(assetName35.endsWith(".zip"));

    String downloadUrl35 = CompactVersionManager.getReleaseDownloadUrl("0.35.0");
    Assert.assertTrue(downloadUrl35.startsWith("https://github.com/midnightntwrk/compact/releases/download/compactc-v0.35.0/compactc_v0.35.0_"));
    Assert.assertTrue(downloadUrl35.endsWith(".zip"));

    String assetName = CompactVersionManager.getReleaseAssetName("0.34.0");
    Assert.assertNotNull(assetName);
    Assert.assertTrue(assetName.startsWith("compactc_v0.34.0_"));
    Assert.assertTrue(assetName.endsWith(".zip"));
  }

  @Test
  public void testZipSlipPrevention() throws IOException {
    File tempDir = FileUtil.createTempDirectory("compact-zip-slip-test", null, true);
    File zipFile = new File(tempDir, "malicious.zip");
    File destDir = new File(tempDir, "dest");
    Assert.assertTrue(destDir.mkdirs());

    try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(zipFile))) {
      java.util.zip.ZipEntry entry = new java.util.zip.ZipEntry("../escaped.txt");
      zos.putNextEntry(entry);
      zos.write("malicious payload".getBytes(java.nio.charset.StandardCharsets.UTF_8));
      zos.closeEntry();
    }

    try {
      CompactVersionInstaller.extractZip(zipFile, destDir);
      Assert.fail("Expected IOException due to Zip Slip vulnerability prevention");
    } catch (IOException e) {
      Assert.assertTrue(e.getMessage().contains("Zip entry is outside target directory"));
    } finally {
      FileUtil.delete(tempDir);
    }
  }

  @Test
  public void testFindExecutableInSubdirectoriesArchitecture() throws IOException {
    File tempDir = FileUtil.createTempDirectory("compact-arch-test", null, true);
    try {
      File archDir = new File(tempDir, "x86_64-unknown-linux-musl");
      Assert.assertTrue(archDir.mkdirs());
      File exe = new File(archDir, "compactc");
      Assert.assertTrue(exe.createNewFile());

      File found = CompactVersionManager.findExecutableInVersionDir(tempDir);
      Assert.assertNotNull(found);
      Assert.assertTrue(found.getAbsolutePath().contains("x86_64-unknown-linux-musl"));
    } finally {
      FileUtil.delete(tempDir);
    }
  }

  @Test
  public void testDetectVersionFromExecutableFastPath() {
    String path = "/home/user/.compact/versions/0.34.0/bin/compactc";
    String version = CompactVersionManager.detectVersionFromExecutable(path);
    Assert.assertEquals("0.34.0", version);

    String path35 = "/home/user/.compact/versions/0.35.0/bin/compactc";
    Assert.assertEquals("0.35.0", CompactVersionManager.detectVersionFromExecutable(path35));
  }

  @Test
  public void testCleanVersionEdgeCases() {
    Assert.assertEquals("", CompactVersionManager.cleanVersion(""));
    Assert.assertEquals("", CompactVersionManager.cleanVersion("   "));
    Assert.assertEquals("0.22.0", CompactVersionManager.cleanVersion("0.22"));
    Assert.assertEquals("0.34.0", CompactVersionManager.cleanVersion("v0.34.0"));
  }

  @Test
  public void testIsVersionInstalledGraceful() {
    Assert.assertFalse(CompactVersionManager.isVersionInstalled("999.999.999"));
  }

  @Test
  public void testIsKnownLanguageAndToolchainVersions() {
    Assert.assertTrue(CompactVersionManager.isKnownLanguageVersion("0.27.0"));
    Assert.assertTrue(CompactVersionManager.isKnownLanguageVersion("0.27"));
    Assert.assertTrue(CompactVersionManager.isKnownLanguageVersion("0.20.0"));
    Assert.assertTrue(CompactVersionManager.isKnownLanguageVersion("0.28.0"));
    Assert.assertTrue(CompactVersionManager.isKnownLanguageVersion("0.29.0"));
    Assert.assertFalse(CompactVersionManager.isKnownLanguageVersion("0.99.0"));
    Assert.assertFalse(CompactVersionManager.isKnownLanguageVersion("9.9.9"));
    Assert.assertFalse(CompactVersionManager.isKnownLanguageVersion(""));
    Assert.assertFalse(CompactVersionManager.isKnownLanguageVersion(null));

    Assert.assertTrue(CompactVersionManager.isKnownToolchainVersion("0.37.0"));
    Assert.assertTrue(CompactVersionManager.isKnownToolchainVersion("0.36.1"));
    Assert.assertTrue(CompactVersionManager.isKnownToolchainVersion("0.36.0"));
    Assert.assertTrue(CompactVersionManager.isKnownToolchainVersion("0.35.0"));
    Assert.assertTrue(CompactVersionManager.isKnownToolchainVersion("0.26.2"));
    Assert.assertFalse(CompactVersionManager.isKnownToolchainVersion("0.99.0"));
    Assert.assertFalse(CompactVersionManager.isKnownToolchainVersion("9.9.9"));
    Assert.assertFalse(CompactVersionManager.isKnownToolchainVersion(""));
    Assert.assertFalse(CompactVersionManager.isKnownToolchainVersion(null));
  }

  @Test
  public void testLatestReleases036And037Mappings() {
    Assert.assertTrue(CompactVersionManager.KNOWN_VERSIONS.contains("0.37.0"));
    Assert.assertTrue(CompactVersionManager.KNOWN_VERSIONS.contains("0.36.1"));
    Assert.assertTrue(CompactVersionManager.KNOWN_VERSIONS.contains("0.36.0"));
    Assert.assertEquals("0.37.0", CompactVersionManager.resolveToolchainVersionForLanguage("0.29.0"));
    Assert.assertEquals("0.36.1", CompactVersionManager.resolveToolchainVersionForLanguage("0.28.0"));
    Assert.assertEquals("0.29.0", CompactVersionManager.getLanguageVersionForToolchain("0.37.0"));
    Assert.assertEquals("0.28.0", CompactVersionManager.getLanguageVersionForToolchain("0.36.1"));
    Assert.assertEquals("0.28.0", CompactVersionManager.getLanguageVersionForToolchain("0.36.0"));
    Assert.assertEquals("Midnight Ledger 9", CompactVersionManager.getLedgerVersionForToolchain("0.37.0"));
    Assert.assertEquals("Midnight Ledger 9", CompactVersionManager.getLedgerVersionForToolchain("0.36.1"));
  }

  @Test
  public void testResolveMatchingAssetUrlFromGitHubReleaseJson() {
    String releaseJson = """
        {
          "tag_name": "compactc-v0.35.0",
          "assets": [
            {
              "name": "compactc_v0.35.0_aarch64-darwin.zip",
              "browser_download_url": "https://github.com/midnightntwrk/compact/releases/download/compactc-v0.35.0/compactc_v0.35.0_aarch64-darwin.zip"
            },
            {
              "name": "compactc_v0.35.0_x86_64-unknown-linux-musl.tar.gz",
              "browser_download_url": "https://github.com/midnightntwrk/compact/releases/download/compactc-v0.35.0/compactc_v0.35.0_x86_64-unknown-linux-musl.tar.gz"
            }
          ]
        }
        """;

    String linuxUrl = CompactReleaseAssetResolver.findMatchingAssetUrl(releaseJson, "0.35.0", false, false);
    Assert.assertEquals(
        "https://github.com/midnightntwrk/compact/releases/download/compactc-v0.35.0/compactc_v0.35.0_x86_64-unknown-linux-musl.tar.gz",
        linuxUrl
    );

    String macArmUrl = CompactReleaseAssetResolver.findMatchingAssetUrl(releaseJson, "0.35.0", true, true);
    Assert.assertEquals(
        "https://github.com/midnightntwrk/compact/releases/download/compactc-v0.35.0/compactc_v0.35.0_aarch64-darwin.zip",
        macArmUrl
    );
  }

  @Test
  public void testDownloadCandidatesIncludeErrorReasonWhenServerReturns404() throws IOException {
    com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
        new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/missing.zip", exchange -> {
      exchange.sendResponseHeaders(404, -1);
      exchange.close();
    });
    server.start();
    File tempDir = FileUtil.createTempDirectory("compact-download-404-test", null, true);
    try {
      String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/missing.zip";
      CompactVersionInstaller.InstallResult result = CompactVersionInstaller.downloadFromCandidates(
          java.util.List.of(url), "0.99.0", tempDir, null);
      Assert.assertFalse(result.success());
      Assert.assertNotNull(result.errorMessage());
      Assert.assertTrue("Expected HTTP 404 in error message, got: " + result.errorMessage(),
          result.errorMessage().contains("404"));
    } finally {
      server.stop(0);
      FileUtil.delete(tempDir);
    }
  }
}

