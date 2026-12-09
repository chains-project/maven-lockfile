package io.github.chains_project.maven_lockfile.reporting;

import io.github.chains_project.maven_lockfile.LockFileEquality;
import io.github.chains_project.maven_lockfile.data.Config;
import io.github.chains_project.maven_lockfile.data.LockFile;
import io.github.chains_project.maven_lockfile.data.ValidationPolicy;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * All built-in {@link ValidationPhase} implementations, in the order they are run during
 * {@code mvn maven-lockfile:validate}.
 */
public final class ValidationPhases {

    /** Leaves BOMs and parent POMs to the phases that own them. */
    private static final Predicate<List<String>> OWN_FIELDS =
            path -> !path.contains("boms") && !path.contains("parentPom");

    private ValidationPhases() {}

    private static String format(List<String> mismatches) {
        return mismatches.stream().map(mismatch -> "  " + mismatch + "\n").collect(Collectors.joining());
    }

    public static List<ValidationPhase> all() {
        return List.of(
                new EnvironmentPhase(),
                new PomPhase(),
                new CorePhase(),
                new MavenPluginsPhase(),
                new BomsPhase(),
                new ParentPomPhase(),
                new MavenLockfilePhase());
    }

    private static final class EnvironmentPhase implements ValidationPhase {

        @Override
        public boolean isEnabled(Config config) {
            return config.environment().isIncluded();
        }

        @Override
        public Optional<String> validate(LockFile fromFile, LockFile fromProject, Config config) {
            if (Objects.equals(fromFile.getEnvironment(), fromProject.getEnvironment())) {
                return Optional.empty();
            }
            String msg = "Lock file environment does not match project environment.\n"
                    + "Lockfile environment: " + fromFile.getEnvironment() + "\n"
                    + "Project environment:  " + fromProject.getEnvironment() + "\n";
            return Optional.of(msg);
        }

        @Override
        public boolean isWarn(Config config) {
            return config.environment().getOnFailure() == ValidationPolicy.Warn;
        }
    }

    private static final class PomPhase implements ValidationPhase {

        @Override
        public boolean isEnabled(Config config) {
            return true;
        }

        @Override
        public Optional<String> validate(LockFile fromFile, LockFile fromProject, Config config) {
            if (LockFileEquality.pomEqual(fromFile.getPom(), fromProject.getPom(), false)) {
                return Optional.empty();
            }
            String msg = "Pom checksum mismatch. Differences:\n"
                    + format(LockFileDifference.diff(
                            "pom",
                            fromFile.getPom(),
                            fromProject.getPom(),
                            path -> !path.contains("parent") && !path.contains("boms")));
            return Optional.of(msg);
        }

        @Override
        public boolean isWarn(Config config) {
            return config.pom().getOnFailure() == ValidationPolicy.Warn;
        }
    }

    private static final class CorePhase implements ValidationPhase {

        @Override
        public boolean isEnabled(Config config) {
            return true;
        }

        @Override
        public Optional<String> validate(LockFile fromFile, LockFile fromProject, Config config) {
            if (LockFileEquality.coreEqual(fromFile, fromProject)) {
                return Optional.empty();
            }
            String msg = "Failed verifying lock file. Lock file validation failed. Differences:\n"
                    + "Your lockfile from file is for: "
                    + fromFile.getGroupId().getValue() + ":"
                    + fromFile.getName().getValue() + ":"
                    + fromFile.getVersion().getValue() + "\n"
                    + "Your generated lockfile is for: "
                    + fromProject.getGroupId().getValue() + ":"
                    + fromProject.getName().getValue() + ":"
                    + fromProject.getVersion().getValue() + "\n"
                    + format(LockFileDifference.diff(
                            "dependencies", fromFile.getDependencies(), fromProject.getDependencies(), OWN_FIELDS));
            return Optional.of(msg);
        }

        @Override
        public boolean isWarn(Config config) {
            return config.dependencies().getOnFailure() == ValidationPolicy.Warn;
        }
    }

    /** Maven plugins and build extensions, which share the plugin flags. */
    private static final class MavenPluginsPhase implements ValidationPhase {

        @Override
        public boolean isEnabled(Config config) {
            return config.mavenPlugins().isIncluded();
        }

        @Override
        public Optional<String> validate(LockFile fromFile, LockFile fromProject, Config config) {
            boolean pluginsEqual = LockFileEquality.mavenPluginsEqual(fromFile, fromProject);
            boolean extensionsEqual = Objects.equals(fromFile.getMavenExtensions(), fromProject.getMavenExtensions());
            if (pluginsEqual && extensionsEqual) {
                return Optional.empty();
            }
            String msg = "Maven plugin validation failed. Differences:\n";
            if (!pluginsEqual) {
                msg += format(LockFileDifference.diff(
                        "mavenPlugins", fromFile.getMavenPlugins(), fromProject.getMavenPlugins(), OWN_FIELDS));
            }
            if (!extensionsEqual) {
                msg += format(LockFileDifference.diff(
                        "mavenExtensions",
                        fromFile.getMavenExtensions(),
                        fromProject.getMavenExtensions(),
                        path -> true));
            }
            return Optional.of(msg);
        }

        @Override
        public boolean isWarn(Config config) {
            return config.mavenPlugins().getOnFailure() == ValidationPolicy.Warn;
        }
    }

    private static final class BomsPhase implements ValidationPhase {

        @Override
        public boolean isEnabled(Config config) {
            return config.boms().isIncluded();
        }

        @Override
        public Optional<String> validate(LockFile fromFile, LockFile fromProject, Config config) {
            boolean compareParentChains = config.parentPom().isIncluded();
            if (LockFileEquality.bomsEqualForAll(fromFile, fromProject, compareParentChains)) {
                return Optional.empty();
            }
            Predicate<List<String>> bomFields =
                    path -> path.contains("boms") && (compareParentChains || !path.contains("parent"));
            return Optional.of("Bom validation failed. Differences:\n"
                    + format(LockFileDifference.diff("boms", fromFile.getBoms(), fromProject.getBoms(), bomFields))
                    + format(LockFileDifference.diff(
                            "dependencies", fromFile.getDependencies(), fromProject.getDependencies(), bomFields))
                    + format(LockFileDifference.diff(
                            "mavenPlugins", fromFile.getMavenPlugins(), fromProject.getMavenPlugins(), bomFields)));
        }

        @Override
        public boolean isWarn(Config config) {
            return config.boms().getOnFailure() == ValidationPolicy.Warn;
        }
    }

    private static final class ParentPomPhase implements ValidationPhase {

        @Override
        public boolean isEnabled(Config config) {
            return config.parentPom().isIncluded();
        }

        @Override
        public Optional<String> validate(LockFile fromFile, LockFile fromProject, Config config) {
            if (LockFileEquality.parentPomsEqualForAll(fromFile, fromProject)) {
                return Optional.empty();
            }
            Predicate<List<String>> parentPomFields = path -> path.contains("parentPom");
            return Optional.of("Parent POM validation failed. Differences:\n"
                    + format(LockFileDifference.diff(
                            "dependencies", fromFile.getDependencies(), fromProject.getDependencies(), parentPomFields))
                    + format(LockFileDifference.diff(
                            "mavenPlugins",
                            fromFile.getMavenPlugins(),
                            fromProject.getMavenPlugins(),
                            parentPomFields)));
        }

        @Override
        public boolean isWarn(Config config) {
            return config.parentPom().getOnFailure() == ValidationPolicy.Warn;
        }
    }

    private static final class MavenLockfilePhase implements ValidationPhase {

        @Override
        public boolean isEnabled(Config config) {
            return true;
        }

        @Override
        public Optional<String> validate(LockFile fromFile, LockFile fromProject, Config config) {
            // ValidateMojo only calculates the checksum when the lockfile records one.
            String actual = fromProject.getConfig().getMavenLockfileChecksum();
            Config fileConfig = fromFile.getConfig();
            if (actual == null || actual.equals(fileConfig.getMavenLockfileChecksum())) {
                return Optional.empty();
            }
            return Optional.of("maven-lockfile " + fileConfig.getMavenLockfileVersion() + " checksum mismatch.\n"
                    + "Lockfile checksum: " + fileConfig.getMavenLockfileChecksum() + "\n"
                    + "Plugin checksum:   " + actual + "\n");
        }

        @Override
        public boolean isWarn(Config config) {
            return config.mavenPlugins().getOnFailure() == ValidationPolicy.Warn;
        }
    }
}
