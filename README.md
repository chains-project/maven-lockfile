# Maven Lockfile

[![SemVersion](https://img.shields.io/badge/semver-2.0.0-blue)](https://img.shields.io/badge/semver-2.0.0-blue)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.chains-project/maven-lockfile.svg)](https://search.maven.org/#search%7Cga%7C1%7Cg%3A%22io.github.chains-project%22%20AND%20a%3A%22maven-lockfile%22)
[![Lockfile](https://github.com/chains-project/maven-lockfile/actions/workflows/Lockfile.yml/badge.svg)](https://github.com/chains-project/maven-lockfile/actions/workflows/Lockfile.yml)
[![CII Best Practices](https://bestpractices.coreinfrastructure.org/projects/7447/badge)](https://bestpractices.coreinfrastructure.org/projects/7447)
[![Reproducible Builds](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fjvm-repo-rebuild%2Freproducible-central%2Fmaster%2Fcontent%2Fio%2Fgithub%2Fchains-project%2Fmaven-lockfile%2Fbadge.json)](https://github.com/jvm-repo-rebuild/reproducible-central/blob/master/content/io/github/chains-project/maven-lockfile/README.md)

![Mavenlockfile Banner](https://github.com/user-attachments/assets/87b2e254-1c16-4995-8f4a-f80da93bfbc7)

This plugin is a state-of-the-art solution for validating the integrity of a maven build and guarding the build against malicious actors that might tamper with the artifacts. Features:
* generating a lock file that contains the checksums of all the artifacts and dependencies.
* validate the integrity of a build environment prior to building.
* rebuild old versions with the pinned versions from the lockfile 

Reference: [Maven-Lockfile: High Integrity Rebuild of Past Java Releases](https://arxiv.org/abs/2510.00730), doi: [10.1145/3774748.3787615](https://doi.org/10.1145/3774748.3787615), 2025.

Talk: [Maven-Lockfile: Locking Down the JVM Supply Chain for Hermetic Builds](https://www.youtube.com/watch?v=I344Q9UER8s), Aman Sharma (KTH Royal Institute of Technology) and Bruno Pimentel (Red Hat), [Open Source Summit 2026](https://osselceu2026.sched.com/event/2RadG/maven-lockfile-locking-down-the-jvm-supply-chain-for-hermetic-builds-aman-sharma-kth-royal-institute-of-technology-bruno-pimentel-red-hat). Covers capturing build extensions, BOMs and dynamically resolved artifacts for hermetic builds and a [demo](https://github.com/algomaster99/maven-hermeto-demo) with [Hermeto](https://github.com/hermetoproject/hermeto) for network-isolated builds.

<details>
<summary>
  <b>Video Demo</b>
</summary>

Video Demo available in full quality on [YouTube](https://youtu.be/eGgR3toBgxU) or compressed below:

https://github.com/user-attachments/assets/4fac8229-d80b-4832-93c1-8cc8bf83e72b
</details>

## Installation:

This plugin is available on maven central. See https://search.maven.org/artifact/io.github.chains-project/maven-lockfile for the latest version.

## Usage

### Generate a lockfile

To generate a lock file, run the following command:

```
mvn io.github.chains-project:maven-lockfile:generate
```
This generates a lockfile.json file in each module of the repository, in readable JSON.
This file contains the checksums of all the artifacts in the repository.
The complete dependency tree, with transitive dependencies, is stored in the lockfile (akin a sbom).
For multi-module projects, there is one lockfile per module.

### Checking the local dependencies against Maven lockfile.

Run the following command to validate the repository:

```
mvn io.github.chains-project:maven-lockfile:validate
```
If this runs successfully, the repository is valid. All dependencies defined are still the same as when the lock file was generated.
If the command fails, this means a dependency has changed.

###  Rebuild old versions with the pinned versions from the lockfile.

First create `pom.lockfile.xml`
```
mvn io.github.chains-project:maven-lockfile:freeze
```
This creates a new pom file with the default name `pom.lockfile.xml`. A custom name can be passed with the flag `pomLockfileOutput`.
In the new pom file, every version of direct dependencies in the original pom will be replaced with the versions from the lockfile. Also, every transitive dependency is added to the pom inside the `dependencyManagement` section with the version and scope from the lockfile.

Then, invoke maven with the -f flag

```
mvn -f pom.lockfile.xml
```


## Command line Flags

Most flags belong to a single goal:
- `generate`: `reduced`, `includeMavenPlugins`, `includeEnvironment`, `includeBoms`, `includeParentPom`, `checksumAlgorithm`, `checksumMode`, `hermetic`, `getConfigFromFile` and `lockfileVersion`. They decide what the lockfile records, and `validate` uses the values recorded in the lockfile.
- `validate`: the `allow*ValidationFailure` flags. To change the value `validate` uses by default, edit the flag under `metaData.config` in the lockfile. `generate` keeps the values it finds there.
- `freeze`: `pomLockfileOutput` and `exactVersionStrings`, described below.

`lockfileName` and `skip` apply to all three goals.

Passing a flag to a goal it does not belong to, as a user property (`-D`) or in the plugin's POM configuration, fails the build ([#1575](https://github.com/chains-project/maven-lockfile/issues/1575)). In the POM, set it in the configuration of that goal's `<execution>`.

- `reduced` (default=true) keeps only the dependency versions Maven puts on the classpath, which makes the lockfile smaller and easier to review. Tools that prefetch artifacts for offline builds need the conflict-losing versions too, because Maven reads their POMs while collecting dependencies, so they should set `-Dreduced=false`.
- `includeMavenPlugins` (default=false) controls whether Maven plugins and build extensions are included in the lockfile. They are not part of the production binary, so they are left out by default. `hermetic=true` needs them, and `freeze` only pins plugin versions when they are included.
- `allowDependencyValidationFailure` (default=false) allow a mismatch in the project's coordinates or its dependency tree, printing a warning instead of an error. It does not cover the other checks, which each have their own `allow*ValidationFailure` flag. Use with caution: the dependencies are then no longer guaranteed.
- `allowPomValidationFailure` (default=false) allow a checksum mismatch of the project's POM, printing a warning instead of an error.
- `allowMavenPluginValidationFailure` (default=false) allow validation failures in Maven plugins, their dependencies and build extensions, printing a warning instead of an error. Dependency validation still fails unless `allowDependencyValidationFailure` is also enabled.
- `allowEnvironmentalValidationFailure` (default=true) allow validation failure of the environment, printing a warning instead of an error when the Maven version, Java version or OS differs.
- `includeEnvironment` (default=true) will include the environment metadata in the lockfile. This is useful if you want to have warnings when the environment changes.
- `includeBoms` (default=true) controls whether BOM (bill of materials) POMs are included in the lockfile.
- `allowBomValidationFailure` (default=false) allow BOM validation failures, printing a warning instead of an error.
- `includeParentPom` (default=true) controls whether parent POM data is included in the lockfile for dependencies and plugins.
- `allowParentPomValidationFailure` (default=false) allow parent POM validation failures, printing a warning instead of an error.
- `checksumAlgorithm` (default=SHA-256) will set the checksum algorithm used to generate the lockfile.
- `checksumMode` (default=remote) will set the checksum mode used to generate the lockfile. See [Checksum Modes](/src/main/java/io/github/chains_project/maven_lockfile/checksum/ChecksumModes.java) for more information.
- `skip` (default=false) will skip the execution of the plugin. This is useful if you would like to disable the plugin for a specific module.
- `lockfileName` (default=lockfile.json) will set the name of the lockfile file to be generated/read.
- `getConfigFromFile` (default=true) will read the configuration of maven lockfile from the existing lockfile.
- `lockfileVersion` (default=2) sets the format `generate` writes. Version 2 is the only format; see [Format](#format).
- `hermetic` (default=false, needs `includeMavenPlugins=true`) **⚠️ Experimental:** its behaviour and the lockfile content it produces may change or be removed in any release without notice, so do not rely on it for production builds. It merges artifacts that were dynamically resolved during a real build - i.e. resolved imperatively at execution time rather than declared in any POM, such as Surefire's test-framework provider - into the lockfile. This requires two things: this plugin must also be registered as a Maven core extension (in `.mvn/extensions.xml`; `generate` creates/repairs this file automatically, but the *next* build is the first one that can capture anything), and a build that actually triggers the dynamic resolution (e.g. `mvn verify`) must run before `generate`/`validate`, in the same Maven session. Without both, `hermetic=true` is a no-op. See [`DynamicResolutionSpy`](/src/main/java/io/github/chains_project/maven_lockfile/recorder/DynamicResolutionSpy.java).

For `:freeze` target:
- `pomLockfileOutput` (default=pom.lockfile.xml) sets the name of the generated flattened pom file. Set it to `pom.xml` to overwrite the original pom file.
- `exactVersionStrings` (default=true) provide version string as exact parameter `[1.0.0]`, instead of soft requirement `1.0.0`. Plugin versions are always written as `1.0.0`, since Maven does not support version ranges for plugins.
- `includeTransitivePluginDependencies` (default=true) when true, freeze flattens each plugin's entire dependency tree into direct `<dependency>` entries in the frozen POM. When false, only the direct (root) plugin dependencies from the lockfile are written; their transitive dependencies are resolved from their own POMs at build time. Set to `false` for offline/hermetic builds: Maven does not support `<dependencyManagement>` for plugin dependencies, so flattening transitive dependencies into direct entries can introduce version conflicts (the same artifact pinned to incompatible exact ranges) and alter the resolved dependency graph (promoting a deep transitive changes nearest-wins mediation).

### Flags example

The flags are passed by the maven [`-D` (`--define`)](https://books.sonatype.com/mvnref-book/reference/running-sect-options.html) property. For example, to set the `lockfileName` to `my-lockfile.json` while keeping the default Maven plugin inclusion, you would run the following command:
```bash
mvn io.github.chains-project:maven-lockfile:generate -DlockfileName=my-lockfile.json
```

## Format

A lockfile is shown below. Large parts have been minimized to `{...}` for readability.
For a full example, see the [lockfile.json](/lockfile.json) file in this repository.

Each artifact's coordinates, checksum and repository are stored once in the top-level `artifacts` table, keyed by [package URL](https://github.com/package-url/purl-spec). Every occurrence in `pom`, `dependencies`, `mavenPlugins`, `mavenExtensions`, `boms` and the POM trees refers to its entry through `artifact` and keeps only what belongs to that occurrence, such as `scope`, `selectedVersion`, `included`, `parentPom` and `children`. A node's `id` and `parent` are left out because they follow from its coordinates and its place in the tree.
```json
{
  "artifactId": "single-dependency",
  "groupId": "com.mycompany.app",
  "version": "1",
  "pom": {
    "artifact": "pkg:maven/com.mycompany.app/single-dependency@1?type=pom",
    "relativePath": "pom.xml"
  },
  "lockFileVersion": 2,
  "dependencies": [
    {
      "artifact": "pkg:maven/org.junit.jupiter/junit-jupiter-api@5.9.2",
      "scope": "test",
      "selectedVersion": "5.9.2",
      "included": true,
      "children": [{...}],
      "boms": [{ "artifact": "pkg:maven/org.junit/junit-bom@5.9.2?type=pom" }]
    }
  ],
  "mavenPlugins": [{...}],
  "artifacts": {
    "pkg:maven/com.mycompany.app/single-dependency@1?type=pom": {
      "groupId": "com.mycompany.app",
      "artifactId": "single-dependency",
      "version": "1",
      "type": "pom",
      "checksumAlgorithm": "SHA-256",
      "checksum": "2152cc00c16d72fbf9430e6a95a56e9edf0180a500155490bf33a7349df75a1b"
    },
    "pkg:maven/org.junit.jupiter/junit-jupiter-api@5.9.2": {
      "groupId": "org.junit.jupiter",
      "artifactId": "junit-jupiter-api",
      "version": "5.9.2",
      "checksumAlgorithm": "SHA-256",
      "checksum": "f767a170f97127b0ad3582bf3358eabbbbe981d9f96411853e629d9276926fd5",
      "resolved": "https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter-api/5.9.2/junit-jupiter-api-5.9.2.jar",
      "repositoryId": "central"
    },
    ...
  },
  "metaData": {
    "environment": {
      "osName": "Linux",
      "mavenVersion": "3.9.12",
      "javaVersion": "21.0.8"
    },
    "config": {
      "includeMavenPlugins": true,
      "allowDependencyValidationFailure": false,
      "allowPomValidationFailure": false,
      "allowMavenPluginValidationFailure": false,
      "allowEnvironmentalValidationFailure": true,
      "includeEnvironment": true,
      "reduced": true,
      "mavenLockfileVersion": "6.0.0",
      "mavenLockfileChecksum": "2567930670c8da5bda8739f2fbd6509f1af9eeddf13397209fe01f72e22eb66a",
      "checksumMode": "remote",
      "checksumAlgorithm": "SHA-256",
      "includeBoms": true,
      "allowBomValidationFailure": false,
      "includeParentPom": true,
      "allowParentPomValidationFailure": false,
      "hermetic": false
    }
  }
}
```
If one occurrence of an artifact has a different checksum or repository than its entry, that occurrence keeps the differing fields inline.

This is close to the format of the lock file in the npm package-lock.json file.
We made some java-specific changes to the format, e.g., we added the `groupId` field.

In case the artifact url cannot be resolved or the checksum cannot be calculated or downloaded (depending on `checksumMode`) an empty string will be recorded in the respective `resolved` or `checksum` field.

`mavenLockfileChecksum` is the checksum of the maven-lockfile plugin that generated the lockfile. `validate` checks it against the checksum published for that plugin version in the plugin repositories (Maven Central by default), even if a different version is running, and reports a mismatch like a Maven plugin mismatch (see `allowMavenPluginValidationFailure`).

For each artifact, we store the hashes of all transitive dependencies in the `children` field.
This allows us to validate the integrity of the transitive dependencies as well.

A release rejects a lockfile with a newer `lockFileVersion` and asks you to upgrade.

> [!NOTE]
> The 5.x branch still supports `lockFileVersion` 1, but reading and writing version 1 is not recommended, as it will be removed in the future.


## GithubAction

We have created a GithubAction that can be used to validate the integrity of your `maven` repository.
A sample workflow is shown below:
Usage:
```yml
name: Lockfile
on:
  pull_request:

permissions:
  contents: read
jobs:
  check-lockfile:
        permissions:
          contents: write
        runs-on: ubuntu-latest
        steps:
        - name: run maven-lockfile
          uses: chains-project/maven-lockfile@2d2ed1462246005ae3aafaf2d0bc619f521eadf6 # 5.14.0
          with:
            github-token: ${{ secrets.JRELEASER_GITHUB_TOKEN }}
```
If a pom.xml or lockfile.json file is changed, this action will add a commit with the updated lockfile to the pull request.
Otherwise, it will validate the lockfile and fail if the lockfile is incorrect.
A lockfile is incorrect if any dependency has changed since the lockfile was generated. This includes versions and checksums.

⚠️**Warning**: The action result of your lockfile could be platform-dependent. Some artifacts are platform-dependent and the checksums will differ between platforms.

⚠️**Warning**: This action will only retrigger CI if you use a personal access token. If you use the default token, the action will not retrigger CI. See https://github.com/EndBug/add-and-commit#the-commit-from-the-action-is-not-triggering-ci for more information.

⚠️**Warning**: Commiting the changed lockfile does not work for pull requests from forks. See https://github.com/EndBug/add-and-commit#working-with-prs. You can add a personal access token to your repository to resolve this issue.
It still works for pull requests from the same repository. Renovate also works with this action because these PRs are created from the same repository.

### Arguments

Extended github actions example with all available options:

```yml
- uses: chains-project/maven-lockfile@2d2ed1462246005ae3aafaf2d0bc619f521eadf6 # 5.14.0
  with:
    # Required. The GitHub token used to commit the updated lockfile to the repository.
    - github-token: ${{ secrets.JRELEASER_GITHUB_TOKEN }}

    # Optional. Whether to commit an updated lockfile to the repository. The action can be used 
    #  to update lockfiles automatically in e.g. pull requests (se warning about pull-requests 
    #  from forks). If this is true and the pom.xml or workflow-file has updated it will create 
    #  and commit the new lockfile - the action **will not** fail if the lockfile is outdated 
    #  or invalid and only push the correct version. If this is false or the pom.xml and 
    #  workflow-file remain unchanged, the action be used to verify the lockfile is correct - 
    #  the action **will** fail in case of an outdated or invalid lockfile.
    # Defaults to true.
    - commit-lockfile: true

    # Optional. The commit message for the lockfile if 'commit-lockfile' is true.
    # Defaults to 'chore: update lockfile'
    - commit-message: 'chore: update lockfile'

    # Optional. Each of these sets the plugin flag of the same name (see Command line Flags
    #  above) on the goal it belongs to. The action only passes the ones that are set, so
    #  otherwise the plugin's default or the value the lockfile records applies. The values
    #  shown are the defaults for a new lockfile.
    - include-maven-plugins: false
    - include-environment: true
    - include-boms: true
    - include-parent-pom: true
    - reduced: true
    - checksum-mode: remote
    - checksum-algorithm: SHA-256
    - allow-dependency-validation-failure: false
    - allow-pom-validation-failure: false
    - allow-maven-plugin-validation-failure: false
    - allow-bom-validation-failure: false
    - allow-parent-pom-validation-failure: false

    # Optional. The name of the lockfile to generate/validate.
    # Defaults to 'lockfile.json'.
    - lockfile-name: 'lockfile.json'

    # Optional. The name of the workflow file, to automatically trigger lockfile generation with 
    #  the workflow is updated.
    # Defaults to 'Lockfile.yml'
    - workflow-filename: 'Lockfile.yml'

    # Optional. Let validate warn instead of fail when the Maven or Java version differs from
    #  the one the lockfile records.
    # Defaults to true, because GitHub-hosted runner images change these versions between runs:
    #  image 20260518.149 moved Maven from 3.9.15 to 3.9.16
    #  (https://github.com/chains-project/maven-lockfile/issues/1583), and images 20261116.202
    #  and 20261122.9 ship different Temurin 17 builds
    #  (https://github.com/chains-project/maven-lockfile/issues/1789).
    - allow-environmental-validation-failure: true

    # Optional. EXPERIMENTAL - may change or be removed in any release without notice.
    #  Merge artifacts dynamically resolved during a real build (e.g. Surefire's
    #  test-framework provider) into the lockfile, via a Maven core extension. Requires this
    #  plugin to also be registered in .mvn/extensions.xml, and a step that runs a build
    #  triggering the dynamic resolution (e.g. `mvn verify`) earlier in the same job, before
    #  this action - see the `hermetic` command-line flag above for details.
    # Defaults to false.
    - hermetic: false
```

### Using Action in Release with `-SNAPSHOT`-versions (synchronizing lockfile with release)

If you are updating your POM.xml during your release (e.g. by using `mvn version:set`) to remove `-SNAPSHOT` suffixes or increase the version during the release process the lockfile will need to be regenerated as well or the commit tagged with the release will contain a lockfile with the wrong version. 
If you are setting the `-SNAPSHOT` version in the release action/script as well it is a good idea to update the lockfile to avoid a separate `chore: lockfile` commit. 

As an example, the steps for the CI in maven-lockfile is:
* set the version from `X.Y.Z-SNAPSHOT` to `X.Y.Z` in `pom.xml`
* run maven-lockfile using `mvn io.github.chains-project:maven-lockfile:5.4.1:generate`
* build and release
* create `Releasing version X.Y.Z` commit and tag it with `vX.Y.Z`
* set the version to `X.Y.(Z+1)-SNAPSHOT` in `pom.xml`
* run maven-lockfile using `mvn io.github.chains-project:maven-lockfile:5.4.1:generate`
* create `Setting SNAPSHOT version X.Y.(Z+1)-SNAPSHOT` commit

## Related work

Here we list some related work that we found while researching this topic.

- Maven: https://github.com/vandmo/dependency-lock-maven-plugin
- Gradle: For Gradle, there exists a built-in solution: https://docs.gradle.org/current/userguide/dependency_locking.html. This solution only works for Gradle builds and is deeply connected to the Gradle build system. The Gradle ecosystem is fast changing and so is its dependency resolution. Our lockfile is independent of the build system and can be used to validate the integrity of a maven repository.
- NPM: https://docs.npmjs.com/cli/v9/configuring-npm/package-lock-json
- Ruby: Bundler has built-in checksum verification since 2.6, see [doc](https://mensfeld.pl/2025/01/the-silent-guardian-why-bundler-checksums-are-a-game-changer-for-your-applications/)
