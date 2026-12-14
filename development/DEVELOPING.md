# Development Guide

This guide provides information about how to build, package, and run the plugin locally.

## Table of Contents

- [Build Requirements](#build-requirements)
- [Building, Packaging, and Testing](#building-packaging-and-testing)
- [Running the Plugin Locally](#running-the-plugin-locally)
- [Entry Points](#entry-points)
- [User Interface](#user-interface)
  - [UI Bindings](#ui-bindings)
- [Persisting State](#persisting-state)
- [Feature Flags](#feature-flags)
- [Changing the Supported Jenkins Version](#changing-the-supported-jenkins-version)
- [Changing Plugin Version](#changing-the-plugin-version)

## Build Requirements

- [Maven 3.9.9](https://maven.apache.org/docs/3.9.9/release-notes.html)
- JDK 8 (the minimum Jenkins LTS we currently support requires JDK 11)

## Building, Packaging, and Testing

To **build** the plugin and run [Checkstyle][checkstyle] validation:

```bash
mvn install
```

To **package** the plugin (includes building and validation), producing an .hpi file in the `target` folder:

```bash
mvn package
```

To **run** unit tests:

```bash
mvn test
```

To **run** Checkstyle validation only:

```bash
mvn validate
```

## Running the Plugin Locally

To run the plugin locally with a Jenkins controller running the minimum supported Jenkins version (specified in [pom.xml](../pom.xml)):

```bash
mvn hpi:run
```

or with Docker:

```
docker run --name jenkins-lts -p 8080:8080 -p 50000:50000 jenkins/jenkins:lts
```

**Note**: If you are using Docker, you need the initial password. You can extract it from the container logs. Set up Jenkins following the default settings.

Access the Jenkins controller at http://localhost:8080.

## Installing the plugin

Skip this section if you are not using Docker to run Jenkins.
To install the plugin on a Jenkins in a Docker container:

1. Build the plugin:
```
mvn package
```
1. Go to `Manage Jenkins` -> `Plugins` -> `Advanced Settings`
1. Choose (or drag&drop) the `hpi` file from the `target` folder (created during the build step)
1. Click `Deploy`
1. **Note** If you upgrade the plugin you need to restart Jenkins. To do this navigate to `http://localhost:8080/restart`. This stops the container, so run it after that `docker start jenkins-lts`

## Entry Points

The plugin has two entry points corresponding to its functionalities:

Permanent Agents: [OrkaProvisionedAgent.java](../src/main/java/io/jenkins/plugins/orka/OrkaProvisionedAgent.java)
Ephemeral Agents (Clouds): [OrkaCloud.java](../src/main/java/io/jenkins/plugins/orka/OrkaCloud.java)

## User Interface

The UI is built using Jelly files. Each class with a UI has a folder in the resources section named after the class.

### UI Bindings

Proper naming of properties and methods is crucial, as bindings work by convention. Mismatches can cause bindings to fail.

Descriptors are the entry point for any UI troubleshooting. They are usually inner classes within the class they describe. See [OrkaCloud.java](../src/main/java/io/jenkins/plugins/orka/OrkaCloud.java) as an example.

Jenkins builds the UI using a combination of Descriptors and Describables:

1. If there is no describable (no cloud is yet created), default values are taken from the Descriptor.
1. If there is a describable, values are taken from it.

Common naming conventions:

- doCheckX: Validate property X when it changes.
- doFillXItems: Provide values for dropdowns, lists, etc.
- doTestX: Run a manual check (e.g., test connection) for property X.

**IMPORTANT**: Any Descriptor method that accepts credentials as parameters must be annotated with @POST to prevent security issues.

## Persisting State

Jenkins persists state by serializing classes (e.g., clouds, agents) to XML files and deserializing them on load. To exclude a property from serialization, mark it as transient.

## Feature Flags

A feature that depends on an Orka release that has not shipped yet goes behind a flag that is off by default. Flags are Java system properties read once at startup, and each has a setter so it can be changed from the script console without a restart.

| Flag | What it turns on |
| --- | --- |
| `io.jenkins.plugins.orka.adbKeyForwarding` | The `ADB Public Key` field of an agent template. The key is sent with every Android emulator deploy, which `google_apis_playstore` images need, and read back afterwards. Needs an Orka release with ADB key support (OK-6233). On a cluster without it, provisioning fails with a message that says so. |

To turn a flag on with `mvn hpi:run`:

```bash
mvn hpi:run -Dio.jenkins.plugins.orka.adbKeyForwarding=true
```

On a Jenkins that is already running, from `Manage Jenkins` -> `Script Console`:

```groovy
io.jenkins.plugins.orka.helpers.AdbKeyForwarding.setEnabled(true)
```

While `adbKeyForwarding` is off, the field is not shown, no key is sent, and saving a template clears a key that was saved while the flag was on. When the Orka release ships, change the default in [AdbKeyForwarding.java](../src/main/java/io/jenkins/plugins/orka/helpers/AdbKeyForwarding.java) and document Play Store images in the [README](../README.md).

## Changing the Supported Jenkins Version

**IMPORTANT**: Updating the minimum required Jenkins version is a breaking change. Ensure no customers are running an unsupported version (consult with Product).

We only support [Jenkins LTS versions][lts]. The minimum supported version is specified in the [pom.xml](pom.xml) file under `<jenkins.version>`. For example:

```xml
<jenkins.version>2.204.1</jenkins.version>
```

[lts]: https://www.jenkins.io/changelog-stable/

## Changing Plugin Version
The plugin version is set in the Github runner when the plugin is released (see [Releasing Guide](RELEASING.md) for details)
