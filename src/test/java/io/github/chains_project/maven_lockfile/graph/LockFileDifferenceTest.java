package io.github.chains_project.maven_lockfile.graph;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.chains_project.maven_lockfile.data.ArtifactId;
import io.github.chains_project.maven_lockfile.data.ArtifactType;
import io.github.chains_project.maven_lockfile.data.Classifier;
import io.github.chains_project.maven_lockfile.data.GroupId;
import io.github.chains_project.maven_lockfile.data.MavenPlugin;
import io.github.chains_project.maven_lockfile.data.MavenScope;
import io.github.chains_project.maven_lockfile.data.Pom;
import io.github.chains_project.maven_lockfile.data.RepositoryId;
import io.github.chains_project.maven_lockfile.data.ResolvedUrl;
import io.github.chains_project.maven_lockfile.data.VersionNumber;
import io.github.chains_project.maven_lockfile.reporting.LockFileDifference;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LockFileDifferenceTest {

    private static final GroupId G = GroupId.of("com.example");
    private static final VersionNumber V = VersionNumber.of("1.0");

    private static DependencyNode node(String artifactId, Classifier classifier, String checksum) {
        return new DependencyNode(
                ArtifactId.of(artifactId),
                G,
                V,
                classifier,
                ArtifactType.of("jar"),
                MavenScope.COMPILE,
                ResolvedUrl.Unresolved(),
                RepositoryId.None(),
                "SHA-256",
                checksum);
    }

    private static MavenPlugin plugin(String parentChecksum) {
        Pom parent = new Pom(G, ArtifactId.of("parent"), V, null, null, null, "SHA-256", parentChecksum, null);
        return new MavenPlugin(
                G,
                ArtifactId.of("plugin"),
                V,
                ResolvedUrl.Unresolved(),
                RepositoryId.None(),
                "SHA-256",
                "abc",
                null,
                parent);
    }

    @Test
    void namesTheMismatchedFieldByCoordinates() {
        // contract: a mismatch is reported as one line with its coordinates path and both values.
        assertThat(LockFileDifference.diff("mavenPlugins", Set.of(plugin("old")), Set.of(plugin("new")), path -> true))
                .containsExactly("mavenPlugins[com.example:plugin:1.0] -> parentPom -> checksum:"
                        + " lockfile \"old\", project \"new\"");
    }

    @Test
    void reportsElementsPresentOnOneSideWithoutTheirContents() {
        // contract: an artifact on only one side is reported as missing on the other, without its contents.
        assertThat(LockFileDifference.diff(
                        "dependencies",
                        Set.of(node("kept", null, "a"), node("removed", null, "b")),
                        Set.of(node("kept", null, "a"), node("added", null, "c")),
                        path -> true))
                .containsExactly(
                        "dependencies[com.example:added:1.0]: missing in the lockfile",
                        "dependencies[com.example:removed:1.0]: missing in the project");
    }

    @Test
    void tellsArtifactsApartByClassifier() {
        // contract: artifacts that differ only by classifier are matched with their own counterpart.
        assertThat(LockFileDifference.diff(
                        "dependencies",
                        Set.of(node("native", Classifier.of("linux"), "a"), node("native", Classifier.of("osx"), "b")),
                        Set.of(node("native", Classifier.of("osx"), "b"), node("native", Classifier.of("linux"), "x")),
                        path -> true))
                .containsExactly(
                        "dependencies[com.example:native:1.0:linux] -> checksum: lockfile \"a\", project \"x\"");
    }

    @Test
    void dropsMismatchesOutsideTheRelevantPaths() {
        // contract: mismatches whose path fails the filter are left out.
        assertThat(LockFileDifference.diff(
                        "mavenPlugins",
                        Set.of(plugin("old")),
                        Set.of(plugin("new")),
                        path -> !path.contains("parentPom")))
                .isEmpty();
    }
}
