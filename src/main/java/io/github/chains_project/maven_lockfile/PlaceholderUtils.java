package io.github.chains_project.maven_lockfile;

import java.util.regex.Pattern;

public class PlaceholderUtils {
    private PlaceholderUtils() {}

    /** Matches a {@code ${...}} placeholder such as {@code ${project.version}}; group 1 is the property name. */
    public static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}]+)}");
}
