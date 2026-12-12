package io.github.chains_project.maven_lockfile.reporting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import io.github.chains_project.maven_lockfile.JsonUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Lists where the lockfile and the project disagree, one path per line, so a failed validation names the mismatch
 * instead of printing both JSON trees.
 */
public final class LockFileDifference {

    private static final List<String> COORDINATES = List.of("groupId", "artifactId", "version", "classifier", "type");

    private LockFileDifference() {}

    /**
     * Returns one line per mismatch under {@code key}, such as
     * {@code mavenPlugins[org.example:plugin:1.0] -> parentPom -> checksum: lockfile "a", project "b"}. Array
     * elements are matched by their coordinates, and only mismatches whose path keys pass {@code relevant} are kept.
     */
    public static List<String> diff(String key, Object fromFile, Object fromProject, Predicate<List<String>> relevant) {
        List<String> mismatches = new ArrayList<>();
        compare(List.of(key), JsonUtils.toJsonTree(fromFile), JsonUtils.toJsonTree(fromProject), relevant, mismatches);
        return mismatches;
    }

    private static void compare(
            List<String> path,
            JsonElement inFile,
            JsonElement inProject,
            Predicate<List<String>> relevant,
            List<String> mismatches) {
        if (inFile.equals(inProject)) {
            return;
        }
        if (inFile.isJsonObject() && inProject.isJsonObject()) {
            compareMembers(
                    path,
                    inFile.getAsJsonObject().asMap(),
                    inProject.getAsJsonObject().asMap(),
                    false,
                    relevant,
                    mismatches);
        } else if (inFile.isJsonArray() && inProject.isJsonArray()) {
            compareMembers(
                    path,
                    elements(inFile.getAsJsonArray()),
                    elements(inProject.getAsJsonArray()),
                    true,
                    relevant,
                    mismatches);
        } else if (relevant.test(path)) {
            mismatches.add(render(path) + ": " + describe(inFile, inProject));
        }
    }

    private static void compareMembers(
            List<String> path,
            Map<String, JsonElement> inFile,
            Map<String, JsonElement> inProject,
            boolean indexed,
            Predicate<List<String>> relevant,
            List<String> mismatches) {
        Set<String> keys = new TreeSet<>(inFile.keySet());
        keys.addAll(inProject.keySet());
        for (String key : keys) {
            List<String> child = new ArrayList<>(path);
            child.add(indexed ? "[" + key + "]" : key);
            compare(
                    child,
                    inFile.getOrDefault(key, JsonNull.INSTANCE),
                    inProject.getOrDefault(key, JsonNull.INSTANCE),
                    relevant,
                    mismatches);
        }
    }

    private static Map<String, JsonElement> elements(JsonArray array) {
        Map<String, JsonElement> elements = new HashMap<>();
        for (int i = 0; i < array.size(); i++) {
            JsonElement element = array.get(i);
            String key = element.isJsonObject() && element.getAsJsonObject().has("artifactId")
                    ? coordinates(element.getAsJsonObject())
                    : String.valueOf(i);
            String unique = key;
            for (int n = 2; elements.containsKey(unique); n++) {
                unique = key + " #" + n;
            }
            elements.put(unique, element);
        }
        return elements;
    }

    /** groupId:artifactId:version, then the classifier and a non-jar type when present. */
    private static String coordinates(JsonObject element) {
        StringJoiner coordinates = new StringJoiner(":");
        for (String field : COORDINATES) {
            JsonElement value = element.get(field);
            if (value != null && value.isJsonPrimitive()) {
                String text = value.getAsString();
                if (!text.isEmpty() && !(field.equals("type") && text.equals("jar"))) {
                    coordinates.add(text);
                }
            }
        }
        return coordinates.toString();
    }

    private static String render(List<String> path) {
        StringBuilder rendered = new StringBuilder(path.get(0));
        for (String segment : path.subList(1, path.size())) {
            rendered.append(segment.startsWith("[") ? "" : " -> ").append(segment);
        }
        return rendered.toString();
    }

    private static String describe(JsonElement inFile, JsonElement inProject) {
        if (inFile.isJsonNull()) {
            return "missing in the lockfile";
        }
        if (inProject.isJsonNull()) {
            return "missing in the project";
        }
        return "lockfile " + summary(inFile) + ", project " + summary(inProject);
    }

    private static String summary(JsonElement value) {
        if (value.isJsonPrimitive()) {
            return value.toString();
        }
        return value.isJsonArray() ? "an array" : "an object";
    }
}
