package io.github.chains_project.maven_lockfile.checksum;

import com.google.common.io.BaseEncoding;
import io.github.chains_project.maven_lockfile.data.RepositoryId;
import io.github.chains_project.maven_lockfile.data.ResolvedUrl;
import io.github.chains_project.maven_lockfile.reporting.PluginLogManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.project.ProjectBuildingRequest;

public class RemoteChecksumCalculator extends AbstractChecksumCalculator {

    /** An expression such as {@code ${env.MAVEN_USERNAME}} that Maven left in a settings.xml value. */
    private static final Pattern UNRESOLVED_EXPRESSION = Pattern.compile("\\$\\{[^}]*}");

    private final ProjectBuildingRequest artifactBuildingRequest;
    private final ProjectBuildingRequest pluginBuildingRequest;
    private final HttpClient httpClient;
    private final Map<String, String> checksumCache = new ConcurrentHashMap<>();
    private final Map<String, RepositoryInformation> resolvedCache = new ConcurrentHashMap<>();

    public RemoteChecksumCalculator(
            String checksumAlgorithm,
            ProjectBuildingRequest artifactBuildingRequest,
            ProjectBuildingRequest pluginBuildingRequest) {
        super(checksumAlgorithm);
        if (!(checksumAlgorithm.equals("MD5")
                || checksumAlgorithm.equals("SHA-1")
                || checksumAlgorithm.equals("SHA-256")
                || checksumAlgorithm.equals("SHA-512"))) {
            throw new IllegalArgumentException("Invalid checksum algorithm '" + checksumAlgorithm
                    + "', remote repositories only supports MD5, SHA-1, SHA-256 or SHA-512.");
        }

        this.artifactBuildingRequest = artifactBuildingRequest;
        this.pluginBuildingRequest = pluginBuildingRequest;
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .build();
    }

    private String getCacheKey(Artifact artifact) {
        String classifier = artifact.getClassifier();
        if (classifier == null) {
            classifier = "";
        }
        return artifact.getGroupId() + ":" + artifact.getArtifactId() + ":" + artifact.getVersion() + ":" + classifier
                + ":" + artifact.getType();
    }

    private Optional<String> calculateChecksumInternal(Artifact artifact, ProjectBuildingRequest buildingRequest) {
        String cacheKey = getCacheKey(artifact) + ":" + checksumAlgorithm;
        String cached = checksumCache.get(cacheKey);
        if (cached != null) {
            return cached.isEmpty() ? Optional.empty() : Optional.of(cached);
        }

        try {
            String groupId = artifact.getGroupId().replace(".", "/");
            String artifactId = artifact.getArtifactId();
            String version = artifact.getVersion();
            String baseVersion = artifact.getBaseVersion();
            String classifier = artifact.getClassifier();
            if (classifier != null && !classifier.isEmpty()) {
                classifier = "-" + classifier;
            } else {
                classifier = "";
            }
            String extension = artifact.getArtifactHandler().getExtension();
            String filename = artifactId + "-" + version + classifier + "." + extension;

            BaseEncoding baseEncoding = BaseEncoding.base16();

            for (ArtifactRepository repository : buildingRequest.getRemoteRepositories()) {
                String artifactUrl = repository.getUrl().replaceAll("/$", "") + "/" + groupId + "/" + artifactId + "/"
                        + baseVersion + "/" + filename;
                String checksumUrl =
                        artifactUrl + "." + checksumAlgorithm.toLowerCase().replace("-", "");

                PluginLogManager.getLog().debug(String.format("Checking: %s", checksumUrl));

                HttpRequest checksumRequest = addAuth(HttpRequest.newBuilder().uri(URI.create(checksumUrl)), repository)
                        .build();
                HttpResponse<String> checksumResponse =
                        httpClient.send(checksumRequest, HttpResponse.BodyHandlers.ofString());

                if (checksumResponse.statusCode() >= 200 && checksumResponse.statusCode() < 300) {
                    String checksum = checksumResponse.body().strip();
                    checksumCache.put(cacheKey, checksum);
                    return Optional.of(checksum);
                }

                if (checksumResponse.statusCode() == 404) {
                    HttpRequest artifactRequest = addAuth(
                                    HttpRequest.newBuilder().uri(URI.create(artifactUrl)), repository)
                            .build();
                    HttpResponse<byte[]> artifactResponse =
                            httpClient.send(artifactRequest, HttpResponse.BodyHandlers.ofByteArray());

                    if (artifactResponse.statusCode() < 200 || artifactResponse.statusCode() >= 300) {
                        continue;
                    }

                    // Expected for most artifacts (Maven Central rarely publishes .sha256), so keep it out of
                    // the default output. The download is still verified against SHA-1 below.
                    PluginLogManager.getLog()
                            .debug(String.format(
                                    "Unable to find %s checksum for %s on remote. Downloading and calculating locally.",
                                    checksumAlgorithm, artifact));

                    // Look first in standard repository manager headers as per
                    // https://maven.apache.org/resolver/expected-checksums.html#non-standard-x-headers.
                    // Fallback to verify downloaded artifact with SHA-1.
                    var maybeVerificationChecksum = artifactResponse
                            .headers()
                            // curl -I https://repo1.maven.org/maven2/org/mvnpm/axios/1.15.1/axios-1.15.1.jar
                            // x-checksum-sha1: 8161aecbad5fceb8ce4aca8b557be1a8b77b5cbe
                            .firstValue("x-checksum-sha1")
                            .or(() -> artifactResponse.headers().firstValue("x-goog-meta-checksum-sha1"))
                            // Non-Maven Central or non-GCS hosted packages may not emit these headers
                            // curl -I
                            // https://plugins.gradle.org/m2/org/jmailen/gradle/kotlinter-gradle/5.3.0/kotlinter-gradle-5.3.0.jar
                            .or(() -> {
                                // Fall back to requesting .sha1 file
                                PluginLogManager.getLog()
                                        .debug(String.format(
                                                "Falling back to HTTP to find download integrity sha1 for %s",
                                                artifact.getId()));
                                try {
                                    HttpRequest artifactVerificationRequest = addAuth(
                                                    HttpRequest.newBuilder().uri(URI.create(artifactUrl + ".sha1")),
                                                    repository)
                                            .build();
                                    HttpResponse<String> artifactVerificationResponse = httpClient.send(
                                            artifactVerificationRequest, HttpResponse.BodyHandlers.ofString());

                                    // Extract first part of string to handle sha1sum format, `hash_in_hex
                                    // /path/to/file`.
                                    // For example provided by:
                                    //
                                    // https://repo.maven.apache.org/maven2/com/martiansoftware/jsap/2.1/jsap-2.1.jar.sha1
                                    //
                                    // https://repo.maven.apache.org/maven2/javax/inject/javax.inject/1/javax.inject-1.jar.sha1

                                    if (artifactVerificationResponse.statusCode() >= 200
                                            && artifactVerificationResponse.statusCode() < 300) {
                                        String artifactVerification = artifactVerificationResponse
                                                .body()
                                                .strip();
                                        int spaceIndex = artifactVerification.indexOf(" ");
                                        artifactVerification = spaceIndex == -1
                                                ? artifactVerification
                                                : artifactVerification.substring(0, spaceIndex);
                                        return Optional.of(artifactVerification);
                                    }
                                } catch (Exception ignored) {
                                }
                                return Optional.empty();
                            });

                    if (maybeVerificationChecksum.isPresent()) {
                        var verificationChecksum = maybeVerificationChecksum.get();
                        MessageDigest verificationMessageDigest = MessageDigest.getInstance("SHA-1");
                        String sha1 = baseEncoding
                                .encode(verificationMessageDigest.digest(artifactResponse.body()))
                                .toLowerCase(Locale.ROOT);

                        if (!sha1.equalsIgnoreCase(verificationChecksum)) {
                            PluginLogManager.getLog()
                                    .error(String.format("Invalid SHA-1 checksum for: %s", artifactUrl));
                            throw new RuntimeException("Invalid SHA-1 checksum for '" + artifact
                                    + "'. Checksum found at '" + artifactUrl
                                    + ".sha1' does not match calculated checksum of downloaded file. Remote checksum = '"
                                    + verificationChecksum + "'. Locally calculated checksum = '" + sha1 + "'.");
                        }
                    } else {
                        PluginLogManager.getLog()
                                .warn(String.format("Unable to find SHA-1 to verify download of: %s", artifactUrl));
                    }

                    MessageDigest messageDigest = MessageDigest.getInstance(checksumAlgorithm);
                    String checksum = baseEncoding
                            .encode(messageDigest.digest(artifactResponse.body()))
                            .toLowerCase(Locale.ROOT);
                    checksumCache.put(cacheKey, checksum);
                    return Optional.of(checksum);
                }
                // Non-2xx, non-404: likely an authentication or server error — do not silently skip
                PluginLogManager.getLog()
                        .warn(String.format(
                                "HTTP %d fetching checksum from %s — verify credentials in settings.xml for repository '%s'",
                                checksumResponse.statusCode(), checksumUrl, repository.getId()));
            }

            PluginLogManager.getLog()
                    .warn(String.format(
                            "Artifact checksum `%s.%s` not found in any configured remote repository.",
                            artifact, checksumAlgorithm));
            checksumCache.put(cacheKey, "");
            return Optional.empty();
        } catch (Exception e) {
            PluginLogManager.getLog()
                    .warn(String.format("Could not resolve artifact: %s", artifact.getArtifactId()), e);
            checksumCache.put(cacheKey, "");
            return Optional.empty();
        }
    }

    private Optional<RepositoryInformation> getResolvedFieldInternal(
            Artifact artifact, ProjectBuildingRequest buildingRequest) {
        String cacheKey = getCacheKey(artifact);
        RepositoryInformation cached = resolvedCache.get(cacheKey);
        if (cached != null) {
            return cached.equals(RepositoryInformation.Unresolved()) ? Optional.empty() : Optional.of(cached);
        }

        try {
            String groupId = artifact.getGroupId().replace(".", "/");
            String artifactId = artifact.getArtifactId();
            String version = artifact.getVersion();
            String baseVersion = artifact.getBaseVersion();
            String classifier = artifact.getClassifier();
            if (classifier != null && !classifier.isEmpty()) {
                classifier = "-" + classifier;
            } else {
                classifier = "";
            }
            String extension = artifact.getArtifactHandler().getExtension();
            String filename = artifactId + "-" + version + classifier + "." + extension;

            for (ArtifactRepository repository : buildingRequest.getRemoteRepositories()) {
                String url = repository.getUrl().replaceAll("/$", "") + "/" + groupId + "/" + artifactId + "/"
                        + baseVersion + "/" + filename;

                PluginLogManager.getLog().debug(String.format("Checking: %s", url));

                HttpRequest request = addAuth(
                                HttpRequest.newBuilder()
                                        .uri(URI.create(url))
                                        .method("HEAD", HttpRequest.BodyPublishers.noBody()),
                                repository)
                        .build();
                HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());

                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    RepositoryInformation result =
                            new RepositoryInformation(ResolvedUrl.of(url), RepositoryId.of(repository.getId()));
                    resolvedCache.put(cacheKey, result);
                    return Optional.of(result);
                }
            }

            PluginLogManager.getLog().warn(String.format("Artifact resolved url `%s` not found.", artifact));
            resolvedCache.put(cacheKey, RepositoryInformation.Unresolved());
            return Optional.empty();
        } catch (Exception e) {
            PluginLogManager.getLog()
                    .warn(String.format("Could not resolve url for artifact: %s", artifact.getArtifactId()), e);
            resolvedCache.put(cacheKey, RepositoryInformation.Unresolved());
            return Optional.empty();
        }
    }

    /**
     * Adds HTTP Basic authentication credentials to the request builder if the repository has
     * authentication configured. Maven decrypts settings.xml server passwords before plugin
     * execution, so {@code repository.getAuthentication()} already contains plaintext credentials.
     * Maven also replaces {@code ${env.X}} expressions when it reads settings.xml, so a credential that still
     * contains an expression belongs to an unset variable and is not sent.
     *
     * @throws IllegalStateException if credentials are configured but the repository URL does not
     *     use HTTPS, to prevent credential exposure over an unencrypted connection.
     */
    private HttpRequest.Builder addAuth(HttpRequest.Builder builder, ArtifactRepository repository) {
        var auth = repository.getAuthentication();
        if (auth != null && auth.getUsername() != null && !auth.getUsername().isEmpty()) {
            if (hasUnresolvedExpression(auth.getUsername()) || hasUnresolvedExpression(auth.getPassword())) {
                PluginLogManager.getLog()
                        .debug(String.format(
                                "Not sending credentials for repository %s: they contain an unresolved ${...} expression",
                                repository.getId()));
                return builder;
            }
            if (!repository.getUrl().toLowerCase(Locale.ROOT).startsWith("https://")) {
                throw new IllegalStateException(
                        "Repository '" + repository.getId() + "' has credentials configured but uses a plain HTTP URL ("
                                + repository.getUrl()
                                + "). Refusing to send credentials over an unencrypted connection. "
                                + "Change the repository URL to HTTPS.");
            }
            String password = auth.getPassword() != null ? auth.getPassword() : "";
            String encoded = Base64.getEncoder()
                    .encodeToString((auth.getUsername() + ":" + password).getBytes(StandardCharsets.UTF_8));
            PluginLogManager.getLog()
                    .debug(String.format("Using Basic auth credentials for repository: %s", repository.getId()));
            return builder.header("Authorization", "Basic " + encoded);
        }
        return builder;
    }

    private static boolean hasUnresolvedExpression(String credential) {
        return credential != null && UNRESOLVED_EXPRESSION.matcher(credential).find();
    }

    @Override
    public void prewarmArtifactCache(Collection<Artifact> artifacts) {
        prewarm(artifacts, artifactBuildingRequest);
    }

    @Override
    public void prewarmPluginCache(Collection<Artifact> artifacts) {
        prewarm(artifacts, pluginBuildingRequest);
    }

    private void prewarm(Collection<Artifact> artifacts, ProjectBuildingRequest buildingRequest) {
        if (artifacts.isEmpty()) {
            return;
        }
        int poolSize = Math.min(16, Math.max(4, Runtime.getRuntime().availableProcessors() * 2));
        PluginLogManager.getLog()
                .info(String.format(
                        "Pre-warming checksum cache for %d unique artifacts with %d threads",
                        artifacts.size(), poolSize));
        ExecutorService executor = Executors.newFixedThreadPool(poolSize);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (var artifact : artifacts) {
                futures.add(executor.submit(() -> {
                    calculateChecksumInternal(artifact, buildingRequest);
                    getResolvedFieldInternal(artifact, buildingRequest);
                }));
            }
            for (var future : futures) {
                try {
                    future.get();
                } catch (Exception e) {
                    PluginLogManager.getLog().debug("Pre-warm task failed: " + e.getMessage());
                }
            }
        } finally {
            executor.shutdown();
        }
    }

    @Override
    public String calculateArtifactChecksum(Artifact artifact) {
        return calculateChecksumInternal(artifact, artifactBuildingRequest).orElse("");
    }

    @Override
    public String calculatePluginChecksum(Artifact artifact) {
        return calculateChecksumInternal(artifact, pluginBuildingRequest).orElse("");
    }

    @Override
    public String getDefaultChecksumAlgorithm() {
        return "SHA-256";
    }

    @Override
    public RepositoryInformation getArtifactResolvedField(Artifact artifact) {
        return getResolvedFieldInternal(artifact, artifactBuildingRequest).orElse(RepositoryInformation.Unresolved());
    }

    @Override
    public RepositoryInformation getPluginResolvedField(Artifact artifact) {
        return getResolvedFieldInternal(artifact, pluginBuildingRequest).orElse(RepositoryInformation.Unresolved());
    }
}
