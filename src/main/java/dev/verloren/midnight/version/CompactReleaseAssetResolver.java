package dev.verloren.midnight.version;

import com.intellij.openapi.diagnostic.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves Compact compiler release download URLs from GitHub Releases metadata and known fallback patterns.
 */
public final class CompactReleaseAssetResolver {
  private static final Logger LOG = Logger.getInstance(CompactReleaseAssetResolver.class);
  private static final Pattern DOWNLOAD_URL_PATTERN = Pattern.compile("\"browser_download_url\"\\s*:\\s*\"([^\"]+)\"");

  private CompactReleaseAssetResolver() {
  }

  /**
   * Queries GitHub Releases API for a matching archive asset URL for {@code version}.
   *
   * @return matching download URL, or {@code null} if unreachable or not found
   */
  public static @Nullable String fetchGitHubReleaseAssetUrl(@NotNull HttpClient client, @NotNull String version) {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
    boolean isMac = os.contains("mac") || os.contains("darwin");
    boolean isArm = arch.contains("aarch64") || arch.contains("arm");

    List<String> apiEndpoints = List.of(
        "https://api.github.com/repos/midnightntwrk/compact/releases/tags/compactc-v" + version,
        "https://api.github.com/repos/midnightntwrk/compact/releases/tags/v" + version,
        "https://api.github.com/repos/midnightntwrk/compact/releases/tags/compact-v" + version,
        "https://api.github.com/repos/midnightntwrk/compact/releases?per_page=30"
    );

    for (String endpoint : apiEndpoints) {
      String body = fetchJsonBody(client, endpoint);
      if (body != null) {
        String matched = findMatchingAssetUrl(body, version, isMac, isArm);
        if (matched != null) {
          return matched;
        }
      }
    }
    return null;
  }

  private static @Nullable String fetchJsonBody(@NotNull HttpClient client, @NotNull String endpoint) {
    try {
      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create(endpoint))
          .timeout(Duration.ofSeconds(10))
          .header("Accept", "application/vnd.github+json")
          .header("User-Agent", "midnight-intellij-plugin")
          .GET()
          .build();
      HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() == 200) {
        return response.body();
      }
      LOG.debug("GitHub Releases API returned HTTP " + response.statusCode() + " for " + endpoint);
    } catch (Exception e) {
      LOG.debug("GitHub Releases API lookup failed for " + endpoint + ": " + e.getMessage());
    }
    return null;
  }

  /**
   * Selects the best matching release archive URL from GitHub release JSON for the target OS and CPU.
   */
  public static @Nullable String findMatchingAssetUrl(
      @NotNull String releaseJson,
      @NotNull String version,
      boolean isMac,
      boolean isArm
  ) {
    List<String> urls = new ArrayList<>();
    Matcher matcher = DOWNLOAD_URL_PATTERN.matcher(releaseJson);
    while (matcher.find()) {
      String url = matcher.group(1);
      if (url.contains(version) && isSupportedArchive(url)) {
        urls.add(url);
      }
    }

    String bestTarMatch = null;
    for (String url : urls) {
      String lower = url.toLowerCase(Locale.ROOT);
      if (!matchesPlatform(lower, isMac, isArm)) {
        continue;
      }
      if (lower.endsWith(".zip")) {
        return url;
      }
      if (bestTarMatch == null) {
        bestTarMatch = url;
      }
    }
    return bestTarMatch;
  }

  /**
   * Builds the ordered deduplicated list of candidate asset URLs to try for {@code version}.
   */
  public static @NotNull List<String> buildCandidateUrls(@NotNull String version, @Nullable String apiMatchedUrl) {
    Set<String> urls = new LinkedHashSet<>();
    if (apiMatchedUrl != null && !apiMatchedUrl.isBlank()) {
      urls.add(apiMatchedUrl);
    }
    String assetName = CompactVersionManager.resolveReleaseAssetName(version);
    urls.add("https://github.com/midnightntwrk/compact/releases/download/compactc-v" + version + "/" + assetName);
    urls.add("https://github.com/midnightntwrk/compact/releases/download/v" + version + "/" + assetName);
    urls.add("https://github.com/midnightntwrk/compact/releases/download/compact-v" + version + "/" + assetName);
    return List.copyOf(urls);
  }

  private static boolean isSupportedArchive(@NotNull String url) {
    String lower = url.toLowerCase(Locale.ROOT);
    return lower.endsWith(".zip") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".tar.xz");
  }

  private static boolean matchesPlatform(@NotNull String lowerUrl, boolean isMac, boolean isArm) {
    boolean urlIsMac = lowerUrl.contains("darwin") || lowerUrl.contains("macos") || lowerUrl.contains("apple");
    boolean urlIsLinux = lowerUrl.contains("linux");
    if (isMac && !urlIsMac) {
      return false;
    }
    if (!isMac && !urlIsLinux) {
      return false;
    }
    boolean urlIsArm = lowerUrl.contains("aarch64") || lowerUrl.contains("arm64");
    boolean urlIsX64 = lowerUrl.contains("x86_64") || lowerUrl.contains("amd64");
    return isArm ? urlIsArm : urlIsX64;
  }
}
