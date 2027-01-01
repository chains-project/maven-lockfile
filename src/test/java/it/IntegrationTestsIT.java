package it;

import static com.soebes.itf.extension.assertj.MavenITAssertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.common.collect.Ordering;
import com.google.common.io.BaseEncoding;
import com.soebes.itf.jupiter.extension.MavenGoal;
import com.soebes.itf.jupiter.extension.MavenJupiterExtension;
import com.soebes.itf.jupiter.extension.MavenTest;
import com.soebes.itf.jupiter.extension.SystemProperty;
import com.soebes.itf.jupiter.maven.MavenExecutionResult;
import io.github.chains_project.maven_lockfile.checksum.ChecksumModes;
import io.github.chains_project.maven_lockfile.data.*;
import io.github.chains_project.maven_lockfile.graph.DependencyNode;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.commons.io.FileUtils;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Model;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;
import org.junit.jupiter.api.Nested;

@MavenJupiterExtension
public class IntegrationTestsIT {
    @MavenTest
    public void simpleProject(MavenExecutionResult result) throws Exception {
        // contract: an empty project generates a lockfile without dependencies, and by default without plugins.
        System.out.println("Running 'simpleProject' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getDependencies()).isEmpty();
        assertThat(lockFile.getConfig().mavenPlugins().isIncluded()).isFalse();
        assertThat(lockFile.getMavenPlugins()).isEmpty();
        assertThat(lockFile.getConfig().isReduced()).isTrue();
    }

    @MavenTest
    public void singleDependency(MavenExecutionResult result) throws Exception {
        // contract: an empty project should generate an empty lock file
        System.out.println("Running 'singleDependency' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getEnvironment()).isNotNull();
        assertThat(lockFile.getDependencies()).hasSize(1);
        var junitDep = lockFile.getDependencies().toArray(DependencyNode[]::new)[0];
        assertThat(junitDep.getArtifactId()).extracting(ArtifactId::getValue).isEqualTo("spoon-core");
        assertThat(junitDep.getGroupId()).extracting(GroupId::getValue).isEqualTo("fr.inria.gforge.spoon");
        assertThat(junitDep.getVersion()).extracting(VersionNumber::getValue).isEqualTo("10.3.0");
        assertThat(junitDep.getChecksum())
                .isEqualTo("37a43de039cf9a6701777106e3c5921e7131e5417fa707709abf791d3d8d9174");
    }

    @MavenTest
    public void singleDependencyCheckCorrect(MavenExecutionResult result) throws Exception {
        // contract: an empty project should generate an empty lock file
        System.out.println("Running 'singleDependencyCheckCorrect' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getDependencies()).hasSize(1);
        var junitDep = lockFile.getDependencies().toArray(DependencyNode[]::new)[0];
        assertThat(junitDep.getArtifactId()).extracting(ArtifactId::getValue).isEqualTo("junit-jupiter-api");
        assertThat(junitDep.getGroupId()).extracting(GroupId::getValue).isEqualTo("org.junit.jupiter");
        assertThat(junitDep.getVersion()).extracting(VersionNumber::getValue).isEqualTo("5.9.2");
        assertThat(junitDep.getChecksum())
                .isEqualTo("f767a170f97127b0ad3582bf3358eabbbbe981d9f96411853e629d9276926fd5");
    }

    @MavenTest
    public void wrongGoalParameterShouldFail(MavenExecutionResult result) throws Exception {
        // contract: validate fails when it is given a parameter that only generate declares.
        System.out.println("Running 'wrongGoalParameterShouldFail' integration test.");
        assertThat(result).isFailure();
        assertThat(Files.readString(result.getMavenLog().getStdout()))
                .contains("Parameter 'includeMavenPlugins' belongs to the 'generate' goal, not 'validate'.");
    }

    @MavenTest
    @SystemProperty(value = "reduced", content = "true")
    public void wrongGoalUserPropertyShouldFail(MavenExecutionResult result) throws Exception {
        // contract: validate fails when a parameter that only generate declares is passed with -D.
        System.out.println("Running 'wrongGoalUserPropertyShouldFail' integration test.");
        assertThat(result).isFailure();
        assertThat(Files.readString(result.getMavenLog().getStdout()))
                .contains("Parameter 'reduced' belongs to the 'generate' goal, not 'validate'.");
    }

    @MavenTest
    public void singleDependencyCheckMustFail(MavenExecutionResult result) throws Exception {
        // contract: a changed dependency should fail the build.
        // we changed the group id of "groupId": "org.opentest4j", to "groupId": "org.opentest4j5",
        System.out.println("Running 'singleDependencyCheckMustFail' integration test.");
        assertThat(result).isFailure();
    }

    @MavenTest
    public void lockfileV2CheckCorrect(MavenExecutionResult result) throws Exception {
        // contract: validate reads a lockFileVersion 2 lockfile (the singleDependencyCheckCorrect lockfile in v2).
        assertThat(result).isSuccessful();
        assertThat(Files.readString(result.getMavenLog().getStdout())).contains("Lockfile successfully validated.");
    }

    @MavenTest
    public void lockfileV2StaysV2OnGenerate(MavenExecutionResult result) throws Exception {
        // contract: the fixture's existing lockfile is v2, so without -DlockfileVersion generate infers v2 from it.
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(Files.readString(lockFilePath))
                .contains(
                        "\"lockFileVersion\": 2",
                        "\"artifact\": \"pkg:maven/org.junit.jupiter/junit-jupiter-api@5.9.2\"");
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getLockfileVersion()).isEqualTo(2);
        var junitDep = lockFile.getDependencies().toArray(DependencyNode[]::new)[0];
        assertThat(junitDep.getArtifactId()).extracting(ArtifactId::getValue).isEqualTo("junit-jupiter-api");
        assertThat(junitDep.getChecksum())
                .isEqualTo("f767a170f97127b0ad3582bf3358eabbbbe981d9f96411853e629d9276926fd5");
    }

    @MavenTest
    public void newerLockfileVersionShouldFail(MavenExecutionResult result) throws Exception {
        // contract: a lockfile in a format newer than this release fails with a clear error.
        assertThat(result).isFailure();
        assertThat(Files.readString(result.getMavenLog().getStdout()))
                .contains("lockfile.json has lockFileVersion 99", "Upgrade maven-lockfile");
    }

    @MavenTest
    public void reactorSnapshotSiblingShouldSucceed(MavenExecutionResult result) throws Exception {
        // contract: a reactor-local sibling -SNAPSHOT (module-b) is rebuilt every run, so
        // its checksum drifts and can't be pinned. maven-lockfile leaves its checksum
        // empty, so validation succeeds instead of failing on the drift. See #1610.
        System.out.println("Running 'reactorSnapshotSiblingShouldSucceed' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        var moduleB = lockFile.getDependencies().stream()
                .filter(d -> d.getArtifactId().getValue().equals("module-b"))
                .findFirst()
                .orElseThrow();
        // every reactor-local SNAPSHOT is recorded with an empty checksum: the sibling
        // dependency, the module's own pom, and its parent pom.
        assertThat(moduleB.getChecksum()).isEmpty();
        assertThat(lockFile.getPom().getChecksum()).isEmpty();
        assertThat(lockFile.getPom().getParent().getChecksum()).isEmpty();
    }

    @MavenTest
    public void reactorReleaseSiblingShouldSucceed(MavenExecutionResult result) throws Exception {
        // contract: a release-versioned reactor sibling (module-b 1.0.0) drifts like a SNAPSHOT, so
        // its dependency checksum is skipped, while the release poms keep a real checksum. See #1650.
        System.out.println("Running 'reactorReleaseSiblingShouldSucceed' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        var moduleB = lockFile.getDependencies().stream()
                .filter(d -> d.getArtifactId().getValue().equals("module-b"))
                .findFirst()
                .orElseThrow();
        assertThat(moduleB.getChecksum()).isEmpty();
        assertThat(lockFile.getPom().getChecksum()).isNotBlank();
        assertThat(lockFile.getPom().getParent().getChecksum()).isNotBlank();
    }

    @MavenTest
    public void singleModuleSnapshotShouldKeepOwnPomChecksum(MavenExecutionResult result) throws Exception {
        // contract: reactor-local snapshot detection must not treat the project's own pom
        // as a sibling reactor module. In a single-module build the project is the only
        // member of session.getProjects(), so a SNAPSHOT version must not blank out its
        // own pom checksum the way a genuine sibling reactor dependency's would. See #1616.
        System.out.println("Running 'singleModuleSnapshotShouldKeepOwnPomChecksum' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getPom().getChecksum()).isNotEmpty();
    }

    @MavenTest
    // OW2 takes 14-17 s to finish the TLS handshake, longer than Maven's 10 s default.
    @SystemProperty(value = "aether.connector.connectTimeout", content = "60000")
    public void pinnedSnapshotDependencyShouldSucceed(MavenExecutionResult result) throws Exception {
        // contract: a dependency pinned to a timestamped snapshot build is locked with that version and its checksum.
        System.out.println("Running 'pinnedSnapshotDependencyShouldSucceed' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        var lockFile = LockFile.readLockFile(lockFilePath);
        var spoonCore = lockFile.getDependencies().stream()
                .filter(d -> d.getArtifactId().getValue().equals("spoon-core"))
                .findFirst()
                .orElseThrow();
        assertThat(spoonCore.getGroupId().getValue()).isEqualTo("fr.inria.gforge.spoon");
        assertThat(spoonCore.getArtifactId().getValue()).isEqualTo("spoon-core");
        assertThat(spoonCore.getVersion().getValue()).isEqualTo("10.4.0-20230706.181106-217");
        assertThat(spoonCore.getChecksum())
                .isEqualTo("904d1b1f1b2055f4379b54e9d50a38fed4bdf65f1ba6120bed805d6127a21fce");
    }

    @MavenTest
    @MavenGoal("${project.groupId}:${project.artifactId}:${project.version}:generate")
    public void aarOnlyDependencyShouldSucceed(MavenExecutionResult result) throws Exception {
        // contract: a dependency without a jar (here an aar) must not fail the build. See #1552.
        System.out.println("Running 'aarOnlyDependencyShouldSucceed' integration test.");
        assertThat(result).isSuccessful();
        var lockFile = LockFile.readLockFile(findFile(result, "lockfile.json"));
        assertThat(lockFile.getDependencies())
                .extracting(
                        d -> d.getGroupId().getValue(),
                        d -> d.getArtifactId().getValue(),
                        d -> d.getVersion().getValue())
                .containsExactly(tuple("com.lorentzos.swipecards", "library", "1.0.9"));
    }

    @Nested
    class SpecialVersionDependencyResolution {
        @MavenTest
        void dependencyReleaseVersion(MavenExecutionResult result) throws Exception {
            assertSpecialVersionDependencyIsResolved(result, "RELEASE");
        }

        @MavenTest
        void dependencyLatestVersion(MavenExecutionResult result) throws Exception {
            assertSpecialVersionDependencyIsResolved(result, "LATEST");
        }

        private void assertSpecialVersionDependencyIsResolved(MavenExecutionResult result, String specialVersion)
                throws Exception {
            System.out.printf("Running '%s' version resolution integration test.%n", specialVersion);
            assertThat(result).isSuccessful();
            Path lockFilePath = findFile(result, "lockfile.json");
            var lockFile = LockFile.readLockFile(lockFilePath);
            assertThat(lockFile.getDependencies()).hasSize(1);

            var dependency = lockFile.getDependencies().stream()
                    .filter(dep -> dep.getGroupId().getValue().equals("fr.inria.gforge.spoon")
                            && dep.getArtifactId().getValue().equals("spoon-core"))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Expected dependency fr.inria.gforge.spoon:spoon-core"));
            assertThat(dependency.getVersion().getValue()).isNotEqualTo(specialVersion);
            assertThat(dependency.getChecksum()).isNotBlank();
        }
    }

    @MavenTest
    @SuppressWarnings("null")
    public void pluginProject(MavenExecutionResult result) throws Exception {
        // contract: if including maven plugins the lockfile should contain these and be able to calculate checksums for
        // them. Plugin dependencies should also be resolved and recorded.
        // Note that remote does not work as the maven-lockfile plugin with SNAPSHOT version is not available on remote.
        System.out.println("Running 'pluginProject' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getMavenPlugins()).isNotEmpty();
        assertThat(lockFile.getMavenPlugins())
                .allMatch(v -> !v.getChecksum().isBlank()
                        && v.getChecksumAlgorithm().equals(lockFile.getConfig().getChecksumAlgorithm()));

        // This uses the Maven lockfile plugin itself as a plugin in the test project's build lifecycle.
        // All dependencies of this plugin should be recorded.
        assertThat(lockFile.getMavenPlugins())
                .allMatch(
                        p -> p.getDependencies() != null && !p.getDependencies().isEmpty());

        lockFile.getMavenPlugins().forEach(plugin -> {
            plugin.getDependencies().forEach(dep -> {
                var scope = dep.getScope();
                if (scope == null) {
                    fail(String.format(
                            "scope is null for dependency %s:%s:%s",
                            dep.getGroupId().getValue(),
                            dep.getArtifactId().getValue(),
                            dep.getVersion().getValue()));
                    return;
                }
                // Log the offending plugin that includes the unexpected scope.
                // Null check warnings are suppressed because the .as() method always generates such a warning.
                assertThat(scope)
                        .as(
                                "Scope of plugin dependency %s:%s:%s",
                                dep.getGroupId().getValue(),
                                dep.getArtifactId().getValue(),
                                dep.getVersion().getValue())
                        .isNotEqualTo(MavenScope.TEST);
            });
        });
    }

    @MavenTest
    @SuppressWarnings("null")
    public void pluginUserDependency(MavenExecutionResult result) throws Exception {
        // contract: if including maven plugins the lockfile should contain these and be able to calculate checksums for
        // them. Plugin dependencies should also be resolved and recorded.
        // Note that remote does not work as the maven-lockfile plugin with SNAPSHOT version is not available on remote.
        System.out.println("Running 'pluginUserDependency' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getMavenPlugins()).isNotEmpty();
        assertThat(lockFile.getMavenPlugins())
                .allMatch(v -> !v.getChecksum().isBlank()
                        && v.getChecksumAlgorithm().equals(lockFile.getConfig().getChecksumAlgorithm()));

        // This uses the Maven lockfile plugin itself as a plugin in the test project's build lifecycle.
        // All dependencies of this plugin should be recorded.
        assertThat(lockFile.getMavenPlugins())
                .allMatch(
                        p -> p.getDependencies() != null && !p.getDependencies().isEmpty());

        lockFile.getMavenPlugins().forEach(plugin -> {
            plugin.getDependencies().forEach(dep -> {
                var scope = dep.getScope();
                if (scope == null) {
                    fail(String.format(
                            "scope is null for dependency %s:%s:%s",
                            dep.getGroupId().getValue(),
                            dep.getArtifactId().getValue(),
                            dep.getVersion().getValue()));
                    return;
                }
                // Log the offending plugin that includes the unexpected scope.
                // Null check warnings are suppressed because the .as() method always generates such a warning.
                assertThat(scope)
                        .as(
                                "Scope of plugin dependency %s:%s:%s",
                                dep.getGroupId().getValue(),
                                dep.getArtifactId().getValue(),
                                dep.getVersion().getValue())
                        .isNotEqualTo(MavenScope.TEST);
                // Test that we can override the `maven-plugin-api` dependency scope from `provided` to `compile` for
                // the maven-lockfile plugin only.
                if (plugin.getGroupId().getValue().equals("io.github.chains-project")
                        && plugin.getArtifactId().getValue().equals("maven-lockfile")
                        && dep.getGroupId().getValue().equals("org.apache.maven")
                        && dep.getArtifactId().getValue().equals("maven-plugin-api")) {
                    assertThat(scope)
                            .as("maven-lockifle org.apache.maven:maven-plugin-api scope")
                            .isEqualTo(MavenScope.COMPILE);
                }
            });
        });
    }

    @MavenTest
    @MavenGoal("${project.groupId}:${project.artifactId}:${project.version}:generate")
    public void pluginProvidedDependencyExcluded(MavenExecutionResult result) throws Exception {
        // contract: Maven never resolves a plugin's own provided dependencies, so they must not win
        // version conflicts in the recorded graph. maven-lockfile:5.18.3 declares maven-core:3.9.11
        // as provided; Maven instead loads maven-core:3.0 (via maven-artifact-transfer) and its
        // transitive dependencies, which must be recorded for a hermetic build to resolve the plugin.
        System.out.println("Running 'pluginProvidedDependencyExcluded' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        var lockfilePlugin = lockFile.getMavenPlugins().stream()
                .filter(plugin -> "maven-lockfile".equals(plugin.getArtifactId().getValue())
                        && "5.18.3".equals(plugin.getVersion().getValue()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("maven-lockfile:5.18.3 not found in lockfile"));

        List<String> gavs = new ArrayList<>();
        List<DependencyNode> queue = new ArrayList<>(lockfilePlugin.getDependencies());
        while (!queue.isEmpty()) {
            DependencyNode node = queue.remove(0);
            gavs.add(node.getGroupId().getValue() + ":"
                    + node.getArtifactId().getValue() + ":"
                    + node.getVersion().getValue());
            queue.addAll(node.getChildren());
        }

        assertThat(gavs)
                .contains(
                        "org.apache.maven:maven-core:3.0",
                        "org.sonatype.aether:aether-util:1.7",
                        "org.codehaus.plexus:plexus-interpolation:1.14",
                        "commons-io:commons-io:2.5")
                .doesNotContain("org.apache.maven:maven-core:3.9.11");
    }

    @MavenTest
    public void freezeJunit(MavenExecutionResult result) throws Exception {
        System.out.println("Running 'freezeJunit' integration test.");
        assertThat(result).isSuccessful();
        Path path = findFile(result, "pom.xml");
        var pom = Files.readString(path);
        assertThat(pom).contains("<groupId>org.junit.jupiter</groupId>");
        assertThat(pom).contains("<artifactId>junit-jupiter-api</artifactId>");
        assertThat(pom).contains("<version>5.9.2</version>");
    }

    @MavenTest
    public void freezeWithoutDepManagement(MavenExecutionResult result) throws Exception {
        System.out.println("Running 'freezeWithoutDepManagement' integration test.");
        checkFreeze(result);
    }

    @MavenTest
    public void freezeWithDepManagement(MavenExecutionResult result) throws Exception {
        System.out.println("Running 'freezeWithDepManagement' integration test.");
        checkFreeze(result);
    }

    private void checkFreeze(MavenExecutionResult result) throws Exception {
        assertThat(result).isSuccessful();

        Path actualPomPath = findFile(result, "pom.xml");
        Path expectedPomPath = findFile(result, "pom.original.xml");
        Path actualLockfilePomPath = findFile(result, "pom.lockfile.xml");
        Path expectedLockfilePomPath = findFile(result, "pom.lockfile.expected.xml");

        Model expectedLockfilePom = readPom(expectedLockfilePomPath);
        Model actualLockfilePom = readPom(actualLockfilePomPath);

        // ensure pom.xml is similar to the lockfile pom after applying freeze
        List<String> expectedLockfileDepKeys = getDependencyKeys(expectedLockfilePom.getDependencies());
        List<String> actualLockfileDepKeys = getDependencyKeys(actualLockfilePom.getDependencies());
        assertThat(actualLockfileDepKeys)
                .hasSameSizeAs(expectedLockfileDepKeys)
                .containsExactlyInAnyOrderElementsOf(expectedLockfileDepKeys);

        List<String> expectedLockfileDepManKeys =
                getDependencyKeys(expectedLockfilePom.getDependencyManagement().getDependencies());
        List<String> actualPomDepManKeys =
                getDependencyKeys(actualLockfilePom.getDependencyManagement().getDependencies());
        assertThat(actualPomDepManKeys)
                .hasSameSizeAs(expectedLockfileDepManKeys)
                .containsExactlyInAnyOrderElementsOf(expectedLockfileDepManKeys);

        // assert that the original pom file has not changed
        assertTrue(
                FileUtils.contentEquals(actualPomPath.toFile(), expectedPomPath.toFile()),
                "The original pom file has been changed.");
    }

    private Path findFile(MavenExecutionResult result, String fileName) throws IOException {
        return Files.find(
                        result.getMavenProjectResult().getTargetBaseDirectory(),
                        Integer.MAX_VALUE,
                        (path, attr) -> path.getFileName().toString().contains(fileName))
                .findAny()
                .orElseThrow(FileNotFoundException::new);
    }

    private boolean fileExists(MavenExecutionResult result, String fileName) throws IOException {
        return Files.find(
                        result.getMavenProjectResult().getTargetBaseDirectory(),
                        Integer.MAX_VALUE,
                        (path, attr) -> path.getFileName().toString().contains(fileName))
                .findAny()
                .isPresent();
    }

    private Model readPom(Path pomPath) throws IOException, XmlPullParserException {
        try (Reader reader = Files.newBufferedReader(pomPath)) {
            MavenXpp3Reader pomReader = new MavenXpp3Reader();
            return pomReader.read(reader);
        }
    }

    private List<String> getDependencyKeys(List<Dependency> dependencies) {
        List<String> keys = new ArrayList<>();
        for (Dependency dependency : dependencies) {
            String key = dependency.getGroupId() + ":" + dependency.getArtifactId() + ":" + dependency.getScope() + ":"
                    + dependency.getVersion();
            keys.add(key);
        }
        return keys;
    }

    @MavenTest
    void reduceLog4jAffected(MavenExecutionResult result) throws Exception {
        System.out.println("Running 'reduceLog4jAffected' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        List<DependencyNode> allDependencies = lockFile.getDependencies().stream()
                .flatMap(v -> flattenDependencies(v).stream())
                .collect(Collectors.toList());
        // With reduced=true, conflict-losing duplicate versions are removed, leaving only the
        // resolved winner. log4j-core must therefore appear exactly once, at the selected version 2.0...
        assertThat(allDependencies)
                .filteredOn(v -> v.getArtifactId().getValue().equals("log4j-core"))
                .extracting(v -> v.getVersion().getValue())
                .containsExactly("2.0");
        // ...and the conflict-losing log4j-api:2.19.0 duplicate must not be present at all.
        assertThat(allDependencies)
                .noneMatch(v -> v.getArtifactId().getValue().equals("log4j-api")
                        && v.getVersion().getValue().equals("2.19.0"));
    }

    @MavenTest
    void reduceLog4jNotAffected(MavenExecutionResult result) throws Exception {
        System.out.println("Running 'reduceLog4jNotAffected' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getDependencies().stream().flatMap(v -> flattenDependencies(v).stream()))
                .noneMatch(v -> v.getArtifactId().getValue().equals("log4j-core")
                        && v.getVersion().getValue().equals("2.0"));
    }

    public List<DependencyNode> flattenDependencies(DependencyNode node) {
        List<DependencyNode> dependencies = new ArrayList<>();
        flattenDependencies(node, dependencies);
        return dependencies;
    }

    private void flattenDependencies(DependencyNode node, List<DependencyNode> dependencies) {
        dependencies.add(node);
        for (DependencyNode child : node.getChildren()) {
            flattenDependencies(child, dependencies);
        }
    }

    @MavenTest
    public void nonStandardScopeDependency(MavenExecutionResult result) throws Exception {
        // contract: a transitive dependency with a non-standard scope (here 'annotationProcessor') must not break
        // graph generation, and its scope must be recorded verbatim in the lockfile.
        System.out.println("Running 'nonStandardScopeDependency' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getDependencies()).hasSize(1);
        var circuitBreakerDep = lockFile.getDependencies().iterator().next();
        assertThat(circuitBreakerDep.getArtifactId())
                .extracting(ArtifactId::getValue)
                .isEqualTo("spring-cloud-circuitbreaker-resilience4j");

        var processorDep = circuitBreakerDep.getChildren().stream()
                .filter(dep -> dep.getArtifactId().getValue().equals("spring-boot-configuration-processor"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("spring-boot-configuration-processor not found in lockfile"));
        String nonStandardScope = "annotationProcessor";
        assertThat(processorDep.getScope()).isEqualTo(MavenScope.fromString(nonStandardScope));
        assertThat(processorDep.getScope().getValue()).isEqualTo(nonStandardScope);
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout).contains("non-standard scope '" + nonStandardScope + "'");
    }

    @MavenTest
    void classifierDependency(MavenExecutionResult result) throws Exception {
        System.out.println("Running 'classifierDependency' integration test.");
        classifier(result);

        // contract: junit-platform-commons sits under each of the three junit-jupiter-api roots, and
        // every occurrence records its BOM, not only the first one
        var lockFile = LockFile.readLockFile(findFile(result, "lockfile.json"));
        var platformCommons = lockFile.getDependencies().stream()
                .flatMap(v -> flattenDependencies(v).stream())
                .filter(n -> n.getArtifactId().getValue().equals("junit-platform-commons"))
                .collect(Collectors.toList());
        assertThat(platformCommons).hasSize(3);
        assertThat(platformCommons)
                .allSatisfy(n -> assertThat(n.getBoms())
                        .anySatisfy(bom ->
                                assertThat(bom.getArtifactId().getValue()).isEqualTo("junit-bom")));
    }

    @MavenTest
    void classifierDependencyCheckCorrect(MavenExecutionResult result) throws Exception {
        System.out.println("Running 'classifierDependencyCheckCorrect' integration test.");
        classifier(result);
    }

    private void classifier(MavenExecutionResult result) throws Exception {
        // contract: an empty project should generate an empty lock file
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getDependencies()).hasSize(3);

        var junitSourceDep = lockFile.getDependencies().toArray(DependencyNode[]::new)[0];
        assertThat(junitSourceDep.getArtifactId())
                .extracting(ArtifactId::getValue)
                .isEqualTo("junit-jupiter-api");
        assertThat(junitSourceDep.getGroupId()).extracting(GroupId::getValue).isEqualTo("org.junit.jupiter");
        assertThat(junitSourceDep.getVersion())
                .extracting(VersionNumber::getValue)
                .isEqualTo("5.9.2");
        assertThat(junitSourceDep.getClassifier())
                .extracting(Classifier::getValue)
                .isEqualTo("sources");
        assertThat(junitSourceDep.getChecksum())
                .isEqualTo("2b04279c000da27679100d5854d3045a09c2a9a4cda942777f0b0519bb9f295d");

        var junitJavaDocsDep = lockFile.getDependencies().toArray(DependencyNode[]::new)[1];
        assertThat(junitJavaDocsDep.getArtifactId())
                .extracting(ArtifactId::getValue)
                .isEqualTo("junit-jupiter-api");
        assertThat(junitJavaDocsDep.getGroupId()).extracting(GroupId::getValue).isEqualTo("org.junit.jupiter");
        assertThat(junitJavaDocsDep.getVersion())
                .extracting(VersionNumber::getValue)
                .isEqualTo("5.9.2");
        assertThat(junitJavaDocsDep.getClassifier())
                .extracting(Classifier::getValue)
                .isEqualTo("javadoc");
        assertThat(junitJavaDocsDep.getChecksum())
                .isEqualTo("789224a3a7bff190858307399f64ee7d7e4ab810c7eab12ee107e27765acd8d9");

        var junitDep = lockFile.getDependencies().toArray(DependencyNode[]::new)[2];
        assertThat(junitDep.getArtifactId()).extracting(ArtifactId::getValue).isEqualTo("junit-jupiter-api");
        assertThat(junitDep.getGroupId()).extracting(GroupId::getValue).isEqualTo("org.junit.jupiter");
        assertThat(junitDep.getVersion()).extracting(VersionNumber::getValue).isEqualTo("5.9.2");
        assertThat(junitDep.getClassifier()).isNull();
        assertThat(junitDep.getChecksum())
                .isEqualTo("f767a170f97127b0ad3582bf3358eabbbbe981d9f96411853e629d9276926fd5");
    }

    @MavenTest
    public void classifierDependencyCheckMustFail(MavenExecutionResult result) throws Exception {
        // contract: a changed dependency should fail the build.
        // we changed the classifier id of "classifier": "sources", to "classifier": "42",
        System.out.println("Running 'classifierDependencyCheckMustFail' integration test.");
        assertThat(result).isFailure();
    }

    @MavenTest
    public void singleDependencyCheckMustWarn(MavenExecutionResult result) throws Exception {
        // contract: a changed dependency should generate a warning on the build.
        // if the allowDependencyValidationFailure parameter is true
        // we changed the group id of "groupId": "org.opentest4j", to "groupId": "org.opentest4j5",
        System.out.println("Running 'singleDependencyCheckMustWarn' integration test.");
        assertThat(result).isSuccessful();

        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout.contains("[WARNING] Failed verifying lock file. Lock file validation failed."))
                .isTrue();
    }

    @MavenTest
    public void withEnvironment(MavenExecutionResult result) throws Exception {
        // contract: a null environment should be returned if include environment is false
        System.out.println("Running 'withEnvironment' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getConfig().environment().isIncluded()).isTrue();
        assertThat(lockFile.getEnvironment()).isNotNull();
    }

    @MavenTest
    public void withoutEnvironment(MavenExecutionResult result) throws Exception {
        // contract: a not null environment should be returned if include environment is true
        System.out.println("Running 'withoutEnvironment' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getConfig().environment().isIncluded()).isFalse();
        assertThat(lockFile.getEnvironment()).isNull();
    }

    @MavenTest
    public void withEnvironmentFromLockfile(MavenExecutionResult result) throws Exception {
        // contract: a not null environment should be returned if include environment is true
        System.out.println("Running 'withEnvironmentFromLockfile' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getConfig().environment().isIncluded()).isTrue();
        assertThat(lockFile.getEnvironment()).isNotNull();
    }

    @MavenTest
    @MavenGoal("${project.groupId}:${project.artifactId}:${project.version}:generate")
    public void regenerateKeepsStoredChecksumMode(MavenExecutionResult result) throws Exception {
        // contract: regenerating an existing lockfile from the command line without -DchecksumMode keeps the
        // stored checksumMode=local, although new lockfiles default to remote.
        System.out.println("Running 'regenerateKeepsStoredChecksumMode' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(LockFile.readLockFile(lockFilePath).getConfig().getChecksumMode())
                .isEqualTo(ChecksumModes.LOCAL);
    }

    @MavenTest
    public void withoutEnvironmentFromLockfile(MavenExecutionResult result) throws Exception {
        // contract: a null environment should be returned if include environment is false
        System.out.println("Running 'withoutEnvironmentFromLockfile' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getConfig().environment().isIncluded()).isFalse();
        assertThat(lockFile.getEnvironment()).isNull();
    }

    @MavenTest
    public void orderedLockfile(MavenExecutionResult result) throws Exception {
        // contract: the dependency list should be ordered
        System.out.println("Running 'orderedLockfile' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        var dependencyList = lockFile.getDependencies().stream()
                .map(it -> it.getComparatorString())
                .collect(Collectors.toList());
        boolean sorted = Ordering.natural().isOrdered(dependencyList);
        assertThat(sorted).isTrue();
    }

    @MavenTest
    public void skipLockfile(MavenExecutionResult result) throws Exception {
        // contract: the lockfile should not be generated if skip option is true
        System.out.println("Running 'skipLockfile' integration test.");
        assertThat(result).isSuccessful();
        var fileExists = fileExists(result, "lockfile.json");
        assertThat(fileExists).isFalse();
    }

    @MavenTest
    public void differentLockfileName(MavenExecutionResult result) throws Exception {
        // contract: the lockfile should be generated with a different name
        System.out.println("Running 'differentLockfileName' integration test.");
        assertThat(result).isSuccessful();
        var lockfileExists = fileExists(result, "lockfile.json");
        assertThat(lockfileExists).isFalse();
        var differentLockfileNameExists = fileExists(result, "different-lockfile-name.json");
        assertThat(differentLockfileNameExists).isTrue();
    }

    @MavenTest
    public void differentLockfileNameFreezeShouldSucceed(MavenExecutionResult result) throws Exception {
        // contract: if there exists a different-name-lockfile.json and -DlockfileName="different-lockfile-name.json" is
        // provided, freeze should succeed
        System.out.println("Running 'differentLockfileNameFreeze' integration test.");
        assertThat(result).isSuccessful();
    }

    @MavenTest
    public void differentLockfileNameValidateShouldFail(MavenExecutionResult result) throws Exception {
        // contract: if there exists a lockfile.json but -DlockfileName="different-lockfile-name.json" is provided,
        // validate should fail
        System.out.println("Running 'differentLockfileNameValidate' integration test.");
        assertThat(result).isFailure();
    }

    @MavenTest
    public void differentLockfileNameValidateShouldSucceed(MavenExecutionResult result) throws Exception {
        // contract: if there exists a different-name-lockfile.json and -DlockfileName="different-lockfile-name.json" is
        // provided, validate should succeed
        System.out.println("Running 'differentLockfileNameValidate' integration test.");
        assertThat(result).isSuccessful();
    }

    @MavenTest
    public void remoteRepositoryShouldResolve(MavenExecutionResult result) throws Exception {
        // contract: if the pom contains a remote repository other that maven_central, the artifact should resolve
        System.out.println("Running 'remoteRepository' integration test.");
        assertThat(result).isSuccessful();
    }

    @MavenTest
    public void checksumModeRemote(MavenExecutionResult result) throws Exception {
        // contract: if checksum mode is remote, maven-lockfile should be able to download and verify SHA-256 from maven
        // central and if SHA-256 is not available, it should be able to .
        System.out.println("Running 'checksumModeRemote' integration test.");
        assertThat(result).isSuccessful();
        var lockfilePath = findFile(result, "lockfile.json");
        assertThat(lockfilePath).exists();
        var lockfile = LockFile.readLockFile(lockfilePath);

        // Verify: atlassian-bandana:0.2.0 is hosted on packages.atlassian.com which doesn't provide SHA-256, SHA-256
        // has
        // to be calculated
        var dep1Checksum = lockfile.getDependencies().stream()
                .filter(dependency -> dependency
                        .getChecksum()
                        .equals("12357e6d5c5eb6b5ed80bbb98f4ef7b70fcb08520a9f306c4af086c37d6ebc11"))
                .findAny();
        assertThat(dep1Checksum).isNotNull();
        result.getMavenLog();

        // Verify: jsap:2.1 is hosted on repo.maven.apache.org which doesn't provide SHA-256, and who's SHA-1 has a
        // different format (providing `checksum path` instead of `checksum`). SHA-1 should still succeed as the
        // `checksum` is verified aganist up until the first space, thus excluding the path of the file when the
        // SHA-1 was generated. SHA-256 has to be calculated.
        var dep2Checksum = lockfile.getDependencies().stream()
                .filter(dependency -> dependency
                        .getChecksum()
                        .equals("331746fa62cfbc3368260c5a2e660936ad11be612308c120a044e120361d474e"))
                .findAny();
        assertThat(dep2Checksum).isNotNull();

        // Verify: spoon-core:11.1.0 is hosted on maven central and directly provides SHA-256 checksums
        var dep3Checksum = lockfile.getDependencies().stream()
                .filter(dependency -> dependency
                        .getChecksum()
                        .equals("a8ae41ae0a1578a7ef9ce4f8d562813a99e6cc015e8cb3b0482b5470d53f1c6b"))
                .findAny();
        assertThat(dep3Checksum).isNotNull();
    }

    @MavenTest
    public void resolvedFieldShouldResolve(MavenExecutionResult result) throws Exception {
        // contract: resolved field should find correctly url for projects with multiple repositories
        System.out.println("Running 'resolvedField' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        var atlassianResolved = lockFile.getDependencies().stream()
                .filter(
                        dependency -> dependency
                                .getResolved()
                                .equals(
                                        ResolvedUrl.of(
                                                "https://packages.atlassian.com/maven-public/atlassian-bandana/atlassian-bandana/0.2.0/atlassian-bandana-0.2.0.jar")))
                .findAny();
        assertThat(atlassianResolved).isNotNull();
        var mavenCentralResolved = lockFile.getDependencies().stream()
                .filter(
                        dependency -> dependency
                                .getResolved()
                                .equals(
                                        ResolvedUrl.of(
                                                "https://repo.maven.apache.org/maven2/org/sonatype/sisu/sisu-inject-bean/1.4.2/sisu-inject-bean-1.4.2.jar")))
                .findAny();
        assertThat(mavenCentralResolved).isNotNull();
        // Ensure dependencies with classifiers have correctly resolved urls.
        // sisu-guice with classifier noaop is a direct dependency of org.sonatype.sisu:sisu-inject-bean.
        var dependencyWithClassifierResolved = lockFile.getDependencies().stream()
                .filter(
                        dependency -> dependency
                                .getResolved()
                                .equals(
                                        ResolvedUrl.of(
                                                "https://repo.maven.apache.org/maven2/org/sonatype/sisu/sisu-guice/2.1.7/sisu-guice-2.1.7-noaop.jar")))
                .findAny();
        assertThat(dependencyWithClassifierResolved).isNotNull();
        // Ensure repository ids are resolved.
        var atlassianRepositoryId = lockFile.getDependencies().stream()
                .filter(dependency -> dependency.getRepositoryId().equals(RepositoryId.of("maven-atlassian-all")))
                .findAny();
        assertThat(atlassianRepositoryId).isNotNull();
        var mavenCentralRepositoryId = lockFile.getDependencies().stream()
                .filter(dependency -> dependency.getRepositoryId().equals(RepositoryId.of("central")))
                .findAny();
        assertThat(mavenCentralRepositoryId).isNotNull();
    }

    @MavenTest
    public void pomCheckShouldFail(MavenExecutionResult result) throws Exception {
        // contract: if the pom checksum does not match is should fail with reason being pom didn't match.
        System.out.println("Running 'pomCheckShouldFail' integration test.");
        assertThat(result).isFailure();
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout.contains("Pom checksum mismatch.")).isTrue();
    }

    @MavenTest
    public void mavenLockfileChecksumRecorded(MavenExecutionResult result) throws Exception {
        // contract: the lockfile records the checksum of the maven-lockfile plugin artifact that generated it.
        System.out.println("Running 'mavenLockfileChecksumRecorded' integration test.");
        assertThat(result).isSuccessful();
        var config = LockFile.readLockFile(findFile(result, "lockfile.json")).getConfig();
        String version = config.getMavenLockfileVersion();
        Path pluginJar = Path.of(
                "target/itf-repo/io/github/chains-project/maven-lockfile",
                version,
                "maven-lockfile-" + version + ".jar");
        String expectedChecksum = BaseEncoding.base16()
                .lowerCase()
                .encode(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(pluginJar)));
        assertThat(config.getMavenLockfileChecksum()).isEqualTo(expectedChecksum);
    }

    @MavenTest
    public void mavenLockfileChecksumMismatchShouldFail(MavenExecutionResult result) throws Exception {
        // contract: if the recorded maven-lockfile checksum does not match that plugin version, validation fails.
        System.out.println("Running 'mavenLockfileChecksumMismatchShouldFail' integration test.");
        assertThat(result).isFailure();
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout)
                .contains(
                        "Lockfile checksum: " + "0".repeat(64),
                        "Plugin checksum:   b3991b98be86f94a899533250fb6e4b2fed8ba983ffd6d5cebb889d536a7a947");
    }

    @MavenTest
    public void mavenLockfileChecksumOtherVersionShouldSucceed(MavenExecutionResult result) throws Exception {
        // contract: a checksum recorded by an older maven-lockfile version is validated against that version.
        System.out.println("Running 'mavenLockfileChecksumOtherVersionShouldSucceed' integration test.");
        assertThat(result).isSuccessful();
    }

    @MavenTest
    public void pomParentCheckShouldFail(MavenExecutionResult result) throws Exception {
        // contract: if the pom checksum of a parent of the pom does not match is should fail with reason being pom
        // didn't match.
        assertThat(result).isFailure();
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout.contains("42a499ef30a02d54a826cdc21f289cf1eabfe561a7f0c5ca9e0ab7d9a5bb1a10_TAMPER_ATTACK"))
                .isTrue();
    }

    @MavenTest
    public void environmentalCheckShouldFail(MavenExecutionResult result) throws Exception {
        // contract: if the pom checksum does not match is should fail with reason being pom didn't match.
        System.out.println("Running 'environmentalCheckShouldFail' integration test.");
        assertThat(result).isFailure();
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout.contains("Lock file environment does not match project environment."))
                .isTrue();
    }

    @MavenTest
    public void environmentalCheckCliOverride(MavenExecutionResult result) throws Exception {
        // contract: a CLI arg (allowEnvironmentalValidationFailure=true) overrides the stored lockfile
        // config (allowEnvironmentalValidationFailure=false), so validation succeeds even when the
        // environment recorded in the lockfile does not match the current environment.
        System.out.println("Running 'environmentalCheckCliOverride' integration test.");
        assertThat(result).isSuccessful();
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout.contains("Failed verifying environment.")).isFalse();
    }

    @MavenTest
    public void externalParentPom(MavenExecutionResult result) throws Exception {
        // contract: a project with an external parent POM (e.g., Spring Boot) should generate
        // a lockfile containing the full parent pom hierarchy with checksums
        System.out.println("Running 'externalParentPom' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        // Verify pom is present
        var pom = lockFile.getPom();
        assertThat(pom).isNotNull();
        assertThat(pom.getGroupId()).extracting(GroupId::getValue).isEqualTo("com.mycompany.app");
        assertThat(pom.getArtifactId()).extracting(ArtifactId::getValue).isEqualTo("external-parent-pom");
        assertThat(pom.getChecksum()).isNotBlank();

        // Verify external parent pom is present (Spring Boot starter parent)
        var parentPom = pom.getParent();
        assertThat(parentPom).isNotNull();
        assertThat(parentPom.getGroupId()).extracting(GroupId::getValue).isEqualTo("org.springframework.boot");
        assertThat(parentPom.getArtifactId()).extracting(ArtifactId::getValue).isEqualTo("spring-boot-starter-parent");
        assertThat(parentPom.getChecksum()).isNotBlank();
        // External pom should not have a relativePath
        assertThat(parentPom.getRelativePath()).isNull();
        // External pom should have resolved URL and repositoryId
        assertThat(parentPom.getResolved()).isNotNull();
        assertThat(parentPom.getResolved().getValue()).contains("spring-boot-starter-parent");
        assertThat(parentPom.getResolved().getValue()).endsWith(".pom");
        assertThat(parentPom.getRepositoryId()).isNotNull();
        assertThat(parentPom.getRepositoryId().getValue()).isNotBlank();

        // Verify grandparent pom is present (Spring Boot dependencies)
        var grandparentPom = parentPom.getParent();
        assertThat(grandparentPom).isNotNull();
        assertThat(grandparentPom.getGroupId()).extracting(GroupId::getValue).isEqualTo("org.springframework.boot");
        assertThat(grandparentPom.getArtifactId())
                .extracting(ArtifactId::getValue)
                .isEqualTo("spring-boot-dependencies");
        assertThat(grandparentPom.getChecksum()).isNotBlank();
        // External grandparent pom should also have resolved URL and repositoryId
        assertThat(grandparentPom.getResolved()).isNotNull();
        assertThat(grandparentPom.getResolved().getValue()).contains("spring-boot-dependencies");
        assertThat(grandparentPom.getResolved().getValue()).endsWith(".pom");
        assertThat(grandparentPom.getRepositoryId()).isNotNull();
        assertThat(grandparentPom.getRepositoryId().getValue()).isNotBlank();
    }

    @MavenTest
    public void relativeParentPom(MavenExecutionResult result) throws Exception {
        // contract: a project with a relative parent POM (multi-module project) should generate
        // a lockfile containing the parent pom with relativePath and checksums
        System.out.println("Running 'relativeParentPom' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        // Verify pom is present
        var pom = lockFile.getPom();
        assertThat(pom).isNotNull();
        assertThat(pom.getGroupId()).extracting(GroupId::getValue).isEqualTo("com.mycompany.app");
        assertThat(pom.getArtifactId()).extracting(ArtifactId::getValue).isEqualTo("relative-parent-pom-child-module");
        assertThat(pom.getChecksum()).isNotBlank();
        assertThat(pom.getRelativePath()).isEqualTo("pom.xml");

        // Verify parent pom is present with relativePath
        var parentPom = pom.getParent();
        assertThat(parentPom).isNotNull();
        assertThat(parentPom.getGroupId()).extracting(GroupId::getValue).isEqualTo("com.mycompany.app");
        assertThat(parentPom.getArtifactId())
                .extracting(ArtifactId::getValue)
                .isEqualTo("relative-parent-pom-parent-project");
        assertThat(parentPom.getChecksum()).isNotBlank();
        assertThat(parentPom.getRelativePath()).isEqualTo("../pom.xml");
        // Local parent pom should NOT have resolved URL or repositoryId
        assertThat(parentPom.getResolved()).isNull();
        assertThat(parentPom.getRepositoryId()).isNull();
    }

    @MavenTest
    public void relativeParentPomOfSiblingDependency(MavenExecutionResult result) throws Exception {
        // contract: relativePath is relative to the lockfile's directory, so the reactor parent
        // gets the same path whether it is reached as the project's parent or as the parent of
        // a sibling dependency.
        System.out.println("Running 'relativeParentPomOfSiblingDependency' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        assertThat(lockFile.getPom().getParent().getRelativePath()).isEqualTo("../pom.xml");
        var moduleB = lockFile.getDependencies().stream()
                .filter(d -> d.getArtifactId().getValue().equals("module-b"))
                .findFirst()
                .orElseThrow();
        assertThat(moduleB.getParentPom().getRelativePath()).isEqualTo("../pom.xml");
    }

    @MavenTest
    public void artifactTypeProject(MavenExecutionResult result) throws Exception {
        // contract: dependencies with non-jar types should have their type recorded in the lockfile
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getDependencies()).isNotEmpty();
        // Verify at least one dependency has a non-null type (the pom-type dependency)
        assertThat(lockFile.getDependencies())
                .anyMatch(
                        dep -> dep.getType() != null && dep.getType().getValue().equals("pom"));
    }

    @MavenTest
    public void freezePluginDependencies(MavenExecutionResult result) throws Exception {
        // contract: freezing should add dynamically resolved plugin dependencies to the frozen POM
        assertThat(result).isSuccessful();
        Path lockfilePomPath = findFile(result, "pom.lockfile.xml");
        assertThat(lockfilePomPath).exists();
        Model lockfilePom = readPom(lockfilePomPath);
        // Verify plugins exist in the frozen POM with dependencies
        assertThat(lockfilePom.getBuild()).isNotNull();
        assertThat(lockfilePom.getBuild().getPlugins()).isNotEmpty();
        assertThat(lockfilePom.getBuild().getPlugins())
                .anyMatch(
                        p -> p.getDependencies() != null && !p.getDependencies().isEmpty());
        // Verify the plugin version from the lock file is pinned in the frozen POM,
        // otherwise Maven would resolve a different plugin version at build time.
        // Plugin versions must not be ranges: Maven cannot resolve them for plugins.
        assertThat(lockfilePom.getBuild().getPlugins())
                .filteredOn(p -> p.getArtifactId().equals("maven-compiler-plugin"))
                .extracting(Plugin::getVersion)
                .containsExactly("3.11.0");
        // Verify plugin dependencies only have valid scopes (compile, runtime, system)
        for (Plugin plugin : lockfilePom.getBuild().getPlugins()) {
            for (Dependency dep : plugin.getDependencies()) {
                String scope = dep.getScope() != null ? dep.getScope() : "compile";
                assertThat(scope).isIn("compile", "runtime", "system");
            }
        }
    }

    @MavenTest
    @SuppressWarnings("null")
    public void buildExtensionsMultiple(MavenExecutionResult result) throws Exception {
        // contract: if a project uses multiple build extensions, all versioned ones should be recorded in the lockfile;
        // extensions with no version should be skipped with a warning and not cause a build failure
        System.out.println("Running 'buildExtensionsMultiple' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getMavenExtensions()).isNotEmpty();
        // wagon-ftp has no explicit version but is resolved from Maven's extensionArtifactMap — all 3 are recorded
        assertThat(lockFile.getMavenExtensions()).hasSize(3);

        // Verify all extensions have valid checksums
        assertThat(lockFile.getMavenExtensions())
                .allMatch(v -> !v.getChecksum().isBlank()
                        && v.getChecksumAlgorithm().equals(lockFile.getConfig().getChecksumAlgorithm()));

        // Verify specific extensions are present in sorted order (TreeSet orders by groupId then artifactId)
        assertThat(new ArrayList<>(lockFile.getMavenExtensions()))
                .extracting(ext ->
                        ext.getGroupId().getValue() + ":" + ext.getArtifactId().getValue())
                .containsExactly(
                        "kr.motd.maven:os-maven-plugin",
                        "org.apache.maven.wagon:wagon-ftp",
                        "org.apache.maven.wagon:wagon-ssh");

        // Verify the version-less extension triggered a warning (resolved, not skipped)
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout).contains("Extension org.apache.maven.wagon:wagon-ftp has no explicit version");

        // Verify all extensions have dependencies resolved
        assertThat(lockFile.getMavenExtensions())
                .allMatch(ext ->
                        ext.getDependencies() != null && !ext.getDependencies().isEmpty());

        // Verify all dependencies have valid scopes and TEST scope is excluded
        lockFile.getMavenExtensions().forEach(extension -> {
            extension.getDependencies().forEach(dep -> {
                var scope = dep.getScope();
                if (scope == null) {
                    fail(String.format(
                            "scope is null for dependency %s:%s:%s",
                            dep.getGroupId().getValue(),
                            dep.getArtifactId().getValue(),
                            dep.getVersion().getValue()));
                    return;
                }
                assertThat(scope)
                        .as(
                                "Scope of extension dependency %s:%s:%s",
                                dep.getGroupId().getValue(),
                                dep.getArtifactId().getValue(),
                                dep.getVersion().getValue())
                        .isNotEqualTo(MavenScope.TEST);
            });
        });
    }

    @MavenTest
    @SuppressWarnings("null")
    public void buildExtensionVersionFromParent(MavenExecutionResult result) throws Exception {
        // contract: covers two inheritance scenarios:
        // 1. wagon-ftp declared only in parent — inherited by child with version, recorded in lockfile
        // 2. wagon-ssh re-declared in child without version — resolved from Maven's extensionArtifactMap,
        //    recorded with a warning that no explicit version was declared
        System.out.println("Running 'buildExtensionVersionFromParent' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getMavenExtensions()).hasSize(3);
        assertThat(new ArrayList<>(lockFile.getMavenExtensions()))
                .extracting(ext ->
                        ext.getGroupId().getValue() + ":" + ext.getArtifactId().getValue())
                .containsExactly(
                        "kr.motd.maven:os-maven-plugin",
                        "org.apache.maven.wagon:wagon-ftp",
                        "org.apache.maven.wagon:wagon-ssh");
        assertThat(lockFile.getMavenExtensions())
                .allMatch(v -> !v.getChecksum().isBlank()
                        && v.getChecksumAlgorithm().equals(lockFile.getConfig().getChecksumAlgorithm()));
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout).contains("Extension org.apache.maven.wagon:wagon-ssh has no explicit version");
    }

    @MavenTest
    public void buildExtensionsValidationFail(MavenExecutionResult result) throws Exception {
        // contract: if an extension checksum in the lockfile doesn't match the actual extension,
        // validation should fail
        System.out.println("Running 'buildExtensionsValidationFail' integration test.");
        assertThat(result).isFailure();
        String stdout = Files.readString(result.getMavenLog().getStdout());
        assertThat(stdout.contains("Missing extensions")).isTrue();
    }

    @MavenTest
    public void bomPom(MavenExecutionResult result) throws Exception {
        // contract: the lockfile should contain BOM POMs in case any of the dependencies import them
        System.out.println("Running 'bomPom' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        var junitDep = lockFile.getDependencies().stream()
                .filter(dep -> dep.getGroupId().getValue().equals("org.junit.jupiter")
                        && dep.getArtifactId().getValue().equals("junit-jupiter-api"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("junit-jupiter-api dependency not found"));

        junitDep.getBoms().stream()
                .filter(bom -> bom.getGroupId().getValue().equals("org.junit")
                        && bom.getArtifactId().getValue().equals("junit-bom")
                        && bom.getVersion().getValue().equals("5.11.0"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("junit-bom not found in dependency BOMs"));
    }

    @MavenTest
    public void bomPomWithParent(MavenExecutionResult result) throws Exception {
        // contract: if a BOM POM has a parent POM, it should be resolved in the lockfile
        System.out.println("Running 'bomPomWithParent' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        var foundBom = lockFile.getBoms().stream()
                .filter(bom -> bom.getGroupId().getValue().equals("io.netty")
                        && bom.getArtifactId().getValue().equals("netty-bom")
                        && bom.getVersion().getValue().equals("4.1.125.Final"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("junit-jupiter-api dependency not found"));

        var parent = foundBom.getParent();

        assertThat(parent.getGroupId().equals("org.sonatype.oss"));
        assertThat(parent.getArtifactId().equals("oss-parent"));
        assertThat(parent.getVersion().equals("7"));
    }

    @MavenTest
    public void bomPomWithoutPackaging(MavenExecutionResult result) throws Exception {
        // contract: a BOM that declares no packaging is locked with the URL and checksum of its POM file.
        System.out.println("Running 'bomPomWithoutPackaging' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        var asmBom = lockFile.getBoms().stream()
                .filter(bom -> bom.getGroupId().getValue().equals("org.ow2.asm")
                        && bom.getArtifactId().getValue().equals("asm-bom")
                        && bom.getVersion().getValue().equals("9.5"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("asm-bom not found in lockfile BOMs"));

        assertThat(asmBom.getResolved().getValue()).endsWith("/org/ow2/asm/asm-bom/9.5/asm-bom-9.5.pom");
        assertThat(asmBom.getChecksum()).isEqualTo("71756b35dd837db638806f00f4077e8bb35fe8d80bd674e8141a307c811635bf");
    }

    @MavenTest
    @MavenGoal("verify")
    public void dynamicResolutionCapture(MavenExecutionResult result) throws Exception {
        // contract: Surefire resolves its JUnit-Platform provider (and the provider's own parent
        // POM and dependency chain) at test-execution time, never declared in any POM (#1568);
        // the DynamicResolutionSpy extension should capture all 8 of those artifacts and merge
        // them into maven-surefire-plugin's own dependencies, since that's the plugin whose
        // Mojo triggered the resolution.
        System.out.println("Running 'dynamicResolutionCapture' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        assertThat(lockFile.getConfig().isHermetic()).isTrue();

        assertThat(lockFile.getDependencies())
                .as("surefire-junit-platform is never declared in the project's own POM")
                .noneMatch(dep ->
                        "surefire-junit-platform".equals(dep.getArtifactId().getValue()));

        var surefirePlugin = lockFile.getMavenPlugins().stream()
                .filter(plugin ->
                        "maven-surefire-plugin".equals(plugin.getArtifactId().getValue()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("maven-surefire-plugin not found in lockfile"));

        assertThat(surefirePlugin.getDependencies())
                .as("all 8 artifacts from the dynamic Surefire-provider chain must be nested under "
                        + "maven-surefire-plugin, each with a real checksum")
                .filteredOn(
                        dep -> dep.getChecksum() != null && !dep.getChecksum().isEmpty())
                .extracting(
                        dep -> dep.getGroupId().getValue(),
                        dep -> dep.getArtifactId().getValue(),
                        dep -> dep.getVersion().getValue())
                .contains(
                        tuple("org.apache.maven.surefire", "surefire-junit-platform", "3.2.5"),
                        tuple("org.apache.maven.surefire", "surefire-providers", "3.2.5"),
                        tuple("org.apache.maven.surefire", "common-java5", "3.2.5"),
                        tuple("org.junit.platform", "junit-platform-launcher", "1.9.3"),
                        tuple("org.junit.platform", "junit-platform-launcher", "1.10.2"),
                        tuple("org.junit.platform", "junit-platform-engine", "1.9.3"),
                        tuple("org.junit.platform", "junit-platform-commons", "1.9.3"),
                        tuple("org.opentest4j", "opentest4j", "1.2.0"));
    }

    @MavenTest
    @MavenGoal("verify")
    public void dynamicResolutionCaptureRemote(MavenExecutionResult result) throws Exception {
        // contract: same as 'dynamicResolutionCapture', but with checksumMode=remote. Dynamically
        // resolved artifacts (LockFileFacade.addDynamicDependency) must get real checksums in
        // remote mode too, not just local mode.
        System.out.println("Running 'dynamicResolutionCaptureRemote' integration test.");
        assertThat(result).isSuccessful();
        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);

        assertThat(lockFile.getConfig().isHermetic()).isTrue();

        var surefirePlugin = lockFile.getMavenPlugins().stream()
                .filter(plugin ->
                        "maven-surefire-plugin".equals(plugin.getArtifactId().getValue()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("maven-surefire-plugin not found in lockfile"));

        assertThat(surefirePlugin.getDependencies())
                .as("dynamically-resolved dependencies of maven-surefire-plugin must all have a "
                        + "real (non-empty) checksum in remote mode too")
                .allSatisfy(dep -> assertThat(dep.getChecksum())
                        .as("checksum for %s:%s:%s", dep.getGroupId(), dep.getArtifactId(), dep.getVersion())
                        .isNotEmpty());
    }

    @MavenTest
    public void hermeticOnboarding(MavenExecutionResult result) throws Exception {
        // contract: hermetic=true only works if this plugin is also registered as a Maven core
        // extension via .mvn/extensions.xml. This fixture intentionally ships without that file,
        // so GenerateLockFileMojo should notice, create it, and warn - rather than silently doing
        // nothing - so the *next* build actually captures dynamic resolutions.
        assertThat(Path.of("src/test/resources-its/it/IntegrationTestsIT/hermeticOnboarding/.mvn/extensions.xml"))
                .as("the fixture must not ship its own .mvn/extensions.xml, or this test proves nothing")
                .doesNotExist();

        System.out.println("Running 'hermeticOnboarding' integration test.");
        assertThat(result).isSuccessful();

        Path lockFilePath = findFile(result, "lockfile.json");
        assertThat(lockFilePath).exists();
        var lockFile = LockFile.readLockFile(lockFilePath);
        assertThat(lockFile.getConfig().isHermetic()).isTrue();

        Path extensionsFile = findFile(result, "extensions.xml");
        assertThat(extensionsFile)
                .as("maven-lockfile should have auto-created .mvn/extensions.xml for the next run")
                .exists();
        String extensionsContent = Files.readString(extensionsFile);
        assertThat(extensionsContent).contains("io.github.chains-project").contains("maven-lockfile");
    }
}
