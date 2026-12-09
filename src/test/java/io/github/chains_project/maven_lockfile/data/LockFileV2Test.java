package io.github.chains_project.maven_lockfile.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.chains_project.maven_lockfile.JsonUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class LockFileV2Test {

    /**
     * A lockfile with repeated artifacts and a parent POM. A fixture rather than this repository's lockfile, which
     * changes with every dependency update.
     */
    private static final Path FIXTURE =
            Path.of("src/test/resources-its/it/IntegrationTestsIT/freezeWithoutDepManagement/lockfile.json");

    @Test
    void v2_stores_each_artifact_once() throws IOException {
        // Round-trip the fixture through decode and encode, so the checks below test what encode writes. The
        // committed fixture alone would still pass if encode broke.
        JsonObject v2 = LockFileV2.encode(
                LockFileV2.decode(JsonParser.parseString(read(FIXTURE)).getAsJsonObject()));
        String json = JsonUtils.toJsonKeepingNulls(v2);

        // The artifacts table comes right before metaData.
        List<String> keys = List.copyOf(v2.keySet());
        assertThat(keys.indexOf("artifacts")).isEqualTo(keys.indexOf("metaData") - 1);

        // Each artifact appears once in the artifacts table, keyed by its package URL.
        assertThat(v2.getAsJsonObject("artifacts").keySet())
                .contains(
                        "pkg:maven/org.springframework/spring-core@5.3.24",
                        "pkg:maven/org.springframework.boot/spring-boot-starter-parent@2.7.6?type=pom");
        // Every checksum is in the artifacts table, so no occurrence repeats it.
        assertThat(json.split("\"checksum\":", -1))
                .hasSize(v2.getAsJsonObject("artifacts").size() + 1);
        // No node carries id or parent, because both are derived from the tree.
        assertThat(json).doesNotContain("\"id\":", "\"parent\": \"");
    }

    // The same artifact occurs twice, from different repositories. The artifacts table records the first
    // occurrence's repository, and the second occurrence keeps the fields that differ inline:
    //   "artifacts": {
    //     "pkg:maven/.../spring-boot-starter-test@2.7.6": {
    //       "repositoryId": "central", "resolved": "https://...", ... } },
    //   "dependencies": [ {
    //     "artifact": "pkg:maven/.../spring-boot-starter-test@2.7.6",
    //     "children": [ {
    //       "artifact": "pkg:maven/.../spring-boot-starter-test@2.7.6",
    //       "repositoryId": "mirror", "resolved": null } ] } ]
    @Test
    void occurrence_with_different_metadata_keeps_it_inline() throws IOException {
        // The fixture as a tree in which every occurrence carries its own repository and URL.
        JsonObject tree =
                LockFileV2.decode(JsonParser.parseString(read(FIXTURE)).getAsJsonObject());
        // spring-boot-starter-test@2.7.6, from central.
        JsonObject first = tree.getAsJsonArray("dependencies").get(0).getAsJsonObject();
        // The same artifact again, from a mirror and without a resolved URL.
        JsonObject copy = first.deepCopy();
        copy.remove("children");
        copy.addProperty("repositoryId", "mirror");
        copy.remove("resolved");
        // Add it as a child, so the artifact occurs twice with different repositories.
        first.getAsJsonArray("children").add(copy);

        JsonObject v2 = LockFileV2.encode(tree);

        // Nothing is lost: the copy decodes with its own repository, not the table's central.
        assertThat(LockFileV2.decode(v2)).isEqualTo(tree);
        // The copy keeps its repository inline, and an explicit null where it has no URL.
        assertThat(JsonUtils.toJsonKeepingNulls(v2)).contains("\"repositoryId\": \"mirror\"", "\"resolved\": null");
    }

    @Test
    void newer_lockfile_version_is_rejected() {
        // A lockfile from a made-up future release, 7.0.0, whose format this release cannot read. The error names
        // the release recorded in the lockfile.
        String json = "{\"lockFileVersion\": 3, \"metaData\": {\"config\": {\"mavenLockfileVersion\": \"7.0.0\"}}}";

        assertThatThrownBy(() -> LockFile.fromJson(json, "lockfile.json"))
                .isInstanceOf(LockFileFormatException.class)
                .hasMessage("lockfile.json has lockFileVersion 3, but this release of maven-lockfile only reads"
                        + " lockFileVersion 2. Upgrade maven-lockfile to at least 7.0.0, the release that"
                        + " generated it.");
    }

    @Test
    void lockfile_version_1_is_rejected() {
        // contract: 6.0.0 refuses version 1, including a lockfile that records no version.
        for (String json : List.of("{\"lockFileVersion\": 1}", "{}")) {
            assertThatThrownBy(() -> LockFile.fromJson(json, "lockfile.json"))
                    .isInstanceOf(LockFileFormatException.class)
                    .hasMessageStartingWith(
                            "lockfile.json has lockFileVersion 1, which maven-lockfile 6 no longer reads.");
        }
    }

    @Test
    void dangling_artifact_reference_is_rejected() {
        String json = "{\"lockFileVersion\": 2, \"dependencies\": [{\"artifact\": \"pkg:maven/a/b@1\"}],"
                + " \"artifacts\": {}}";

        assertThatThrownBy(() -> LockFile.fromJson(json, "lockfile.json"))
                .isInstanceOf(LockFileFormatException.class)
                .hasMessageContaining("pkg:maven/a/b@1");
    }

    @Test
    void unreferenced_artifact_entry_is_rejected() {
        String json = "{\"lockFileVersion\": 2, \"dependencies\": [],"
                + " \"artifacts\": {\"pkg:maven/a/b@1\": {\"groupId\": \"a\"}}}";

        assertThatThrownBy(() -> LockFile.fromJson(json, "lockfile.json"))
                .isInstanceOf(LockFileFormatException.class)
                .hasMessageContaining("pkg:maven/a/b@1");
    }

    @Test
    void purl_encodes_qualifiers_and_reserved_characters() {
        JsonObject coordinates = new JsonObject();
        coordinates.addProperty("groupId", "org.example");
        coordinates.addProperty("artifactId", "lib");
        coordinates.addProperty("version", "1.0+build");
        coordinates.addProperty("classifier", "sources");
        coordinates.addProperty("type", "test-jar");

        assertThat(LockFileV2.purlOf(coordinates))
                .isEqualTo("pkg:maven/org.example/lib@1.0%2Bbuild?classifier=sources&type=test-jar");
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
