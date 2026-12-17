# Orka by MacStadium Jenkins Plugin

[![Jenkins](https://ci.jenkins.io/job/Plugins/job/macstadium-orka-plugin/job/master/badge/icon)](https://ci.jenkins.io/job/Plugins/job/macstadium-orka-plugin/job/master/)
[![Jenkins Plugin](https://img.shields.io/jenkins/plugin/v/macstadium-orka.svg)](https://plugins.jenkins.io/macstadium-orka)

This is a Jenkins plugin to support both permanent and ephemeral Jenkins agents on [Orka by MacStadium][orka].

## Prerequisites

- [Orka by MacStadium][orka] 3.0+ environment - Used to deploy new VMs used as Jenkins agents. If you are running Orka 2.x, use version 1.35 of the plugin.
- VPN connection to the Orka environment - Each Orka environment is behind a firewall. Your Jenkins master must have visibility to the environment.

## Permanent Agents

The plugin allows you to create permanent agents, running on [Orka by MacStadium][orka]. The plugin first deploys a new VM in an Orka environment and then uses SSH to connect to it.

### Usage

To create a permanent agent:

- Go to `Manage Jenkins` → `Manage Nodes and Clouds`  
  **Note** If you are using a version earlier than Jenkins 2.205 go to `Manage Jenkins` → `Manage Nodes`
- Select `New Node`
- Provide a `Node name`
- Select `Agent running under Orka by MacStadium`
- Click `OK`

    <img src="images/new-agent.png" width="600"/>

- Configure the agent you want to launch

  Provide values for the following Orka properties:

  - Orka Token - The [service account][service-account] token used to connect to the Orka environment. Created by running ```orka3 sa <name> token```
  - Orka Endpoint - The endpoint used by the plugin to connect to the Orka environment
  - Namespace - The namespace used to deploy VMs to
  - Node - The Orka node which the agent will be deployed on
  - Public Host (Optional) - Public node address as provided by the MacStadium team. Leave empty if you want to use the default node address. This addressed is used to connect to the Orka VM.  
    **Note** The public node addresses are provided by MacStadium.
  - Image - The image used to deploy a VM from
  - \# of CPUs - The number of CPUs of the VM
  - Memory - The memory of the VM
  - Tag (Optional) - When specified, the VM is preferred to be deployed to a node marked with this tag
  - Tag Required (Optional) - When set to true, the VM is required to be deployed to a node marked with this tag
  - Use Net Boost (Optional) - When checked, improves the network performance of Intel-based VMs. Required for macOS Ventura Intel-based VMs. NOTE: Applicable only to macOS BigSur and later
  - Use Legacy IO (Optional) - When checked, uses the legacy IO network stack. Only available on Intel VMs, only enable for VMs running macOS 10.14.5 or below.
  - Use GPU Passthrough - When checked, enables the VM to use the GPU available on the node. NOTE: GPU Passthrough must be enabled for the cluster
  - VM Credentials - The credentials used to SSH to the deployed VM
  - Name Prefix (Optional) - The deployed VM name starts with the specified prefix

- Click Save

## Ephemeral Agents

The plugin allows Jenkins to create ephemeral agents, running on [Orka by MacStadium][orka]. The plugin first deploys a new VM in an Orka environment and then uses SSH to connect to it.

A new agent is automatically created by Jenkins if the build load is too high and there are no available executors. Once the VM has been idle for a given amount of time, Jenkins terminates it automatically and all resources are cleaned up.

### Usage

To configure:

- Go to `Manage Jenkins` → `Manage Nodes and Clouds` → `Configure Clouds` → `Add a new cloud`  
  **Note** If you are using a version earlier than Jenkins 2.205 go to `Manage Jenkins` → `Configure System` → `Add a new cloud`
- Select `Orka Cloud`
- Configure the cloud by providing values for:
  - Name of this Cloud - The name of the cloud
  - Orka Token - The [service account][service-account] token used to connect to the Orka environment. Created by running orka3 sa &lt;name&gt; token
  - Orka Endpoint - The endpoint used by the plugin to connect to the Orka environment
  - Click `Advanced` to also configure:
    - Max Jenkins Agents Limit - The maximum number of Orka VMs that can be created by that cloud instance. This allows you to better manage your Orka resources.
    - Deployment Timeout (sec) - The time after which the request for new Orka VM will timeout. Defaults to 600 seconds (10 minutes).
    - Display Settings - Used to manually configure display height, display width, and display DPI. Defaults to 1920x1080px and 96 DPI.
  - Node Mappings (Optional) - Overwrite the default host address used to connect to an Orka VM. By default, the plugin uses the private node address. Provide a mapping to a public host address if you wish to change this behavior. This option is available by clicking `Advanced`
    **Note** The public node addresses are provided by MacStadium.
- Click Add Orka Template. An Orka template is the agent template, Jenkins will use to create a new agent.
- Fill in the following values:

  - Image - The image used to deploy a VM from
  - \# of CPUs - The number of CPUs of the VM
  - Memory - The memory of the VM
  - Tag (Optional) - When specified, the VM is preferred to be deployed to a node marked with this tag
  - Tag Required (Optional) - When set to true, the VM is required to be deployed to a node marked with this tag
  - Use Net Boost (Optional) - When checked, improves the network performance of Intel-based VMs. Required for macOS Ventura Intel-based VMs. NOTE: Applicable only to macOS BigSur and later
  - Use Legacy IO (Optional) - When checked, uses the legacy IO network stack. Only available on Intel VMs, only enable for VMs running macOS 10.14.5 or below.
  - Use GPU Passthrough - When checked, enables the VM to use the GPU available on the node. NOTE: GPU Passthrough must be enabled for the cluster
  - Scheduler - The scheduler used to deploy the VM
  - Namespace - The namespace used to deploy VMs to
  - Name Prefix (Optional) - The deployed VM name starts with the specified prefix
  - VM Credentials - The credentials used to SSH to the deployed VM

#### For cloud (ephemeral) agents

If you previously used an existing VM config to deploy VMs, you will see a radio group with two options in your agent template:

- Orka 3.x Deployment - The new way of deploying VMs. Does not require a VM config. If you previously had `Create a new VM config` enabled, your settings have been automatically migrated to this option
- Orka 2.x Deployment - The legacy way of deploying VMs. If you previously used an existing VM config, your settings have been automatically migrated to this option. All settings are `read-only`. If you need to make changes, you will need to migrate to the `Orka 3.x Deployment` option.

### Android emulators

An agent template can list Android emulators. Each agent then gets its own emulators, started on the same Orka node as the agent's VM, and builds on the agent reach them over adb.

Requirements:

- Orka 4.0.0 or later and Apple silicon nodes. On an older cluster, provisioning fails with `Android emulators require Orka 4.0.0 or later`.
- At least one emulator config on the cluster. Emulator configs live in the `orka-default` namespace and are created with `orka3 emulator-config create`. The token the cloud uses must be allowed to list them.
- A VM image with `adb` installed.
- 5 to 6 GB of free memory on the node for each emulator. Orka does not reserve memory for emulators, so an emulator on a node that is short of memory fails slowly, with a boot failure or a timeout, not with a capacity error.

To configure, open the Orka template and fill in the `Android Emulators` section:

- Emulators - Click `Add Emulator` and pick an emulator config for each emulator the agent needs. The list is empty by default, and a template with no emulators works as before.
- Emulator Deploy Timeout in Minutes - How long to wait for all of the template's emulators to start. Defaults to 10. The emulators start one after another and share this time. The first deploy of a system image on a node pulls the image and can take several minutes.

With emulators, the `Name Prefix` of the template can be at most 51 characters.

If an emulator fails to start, the agent is not created and its VM is deleted. The template then waits before it tries again: 1 minute after the first failure, then 2, 4 and so on. The longest wait is 30 minutes when Orka rejects the emulator, for example because its config does not exist, and 5 minutes for any other failure, such as a deploy that times out. A successful deploy, or saving the cloud's configuration, clears the wait. While a template has a failure, `Manage Jenkins` shows it with the reason.

When the agent is terminated, Orka deletes its emulators together with the VM.

**Note** Any VM on an Orka node can reach the emulators running on that node, not only the VM they were deployed for.

**Note** Images of type `google_apis_playstore` are not supported yet. Such an emulator starts, but adb reports it as `unauthorized`.

#### Environment variables

Every build on the agent gets these environment variables. Emulators are numbered from 1, in the order they are listed in the template.

| Variable | Value |
| --- | --- |
| `ORKA_EMULATOR_COUNT` | The number of emulators |
| `ORKA_EMULATOR_<n>_ADB` | The adb address of emulator `n`, as `host:port` |
| `ORKA_EMULATOR_<n>_ADB_HOST`, `ORKA_EMULATOR_<n>_ADB_PORT` | The two parts of that address |
| `ORKA_EMULATOR_<n>_NAME` | The name of the emulator in Orka |
| `ORKA_EMULATOR_<n>_CONFIG` | The emulator config it was deployed from |
| `ORKA_EMULATOR_ADB`, `ORKA_EMULATOR_ADB_HOST`, `ORKA_EMULATOR_ADB_PORT` | The address of the first emulator |
| `ORKA_EMULATOR_ADB_TARGETS` | The addresses of all emulators, comma separated |
| `ORKA_EMULATOR_<CONFIG>_ADB` and the other four fields | The same values by config name, for example `ORKA_EMULATOR_PIXEL9_API36_ADB` for the config `pixel9-api36` |

`<CONFIG>` is the config name in upper case, with every character other than a letter or a digit replaced by `_`. If two emulators get the same `<CONFIG>`, the variables point to the first of them. The numbered variables always work.

#### Using an emulator in a build

The emulator is running when the build starts, but Android may still be booting. The build connects with adb and waits for the boot to finish:

```groovy
pipeline {
  agent { label 'orka-android' }
  stages {
    stage('Instrumented tests') {
      steps {
        sh 'adb connect "$ORKA_EMULATOR_ADB"'
        sh '''adb -s "$ORKA_EMULATOR_ADB" shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' '''
        sh './gradlew connectedAndroidTest'
      }
    }
  }
}
```

Orka does not restart an emulator that crashes. Its variables then point to nothing until the agent is terminated.

#### Troubleshooting

##### Enabling Plugin Logs

The Orka plugin uses [Jenkins built-in logging framework]. To capture plugin logs for troubleshooting:

1. Go to **Manage Jenkins -> System Log.**
2. Click **Add new log recorder** and give it a name (e.g., ```Orka Plugin Logs```).
3. Under **Loggers**, click **Add** and enter:

   io.jenkins.plugins.orka

Set the log level to **All** and click **Save**.

- Logs will appear under **Manage Jenkins -> System Log ->** *(your recorder name).*
- The `io.jenkins.plugins.orka` scope is recommended, as narrowing to a specific class may omit relevant logs. Note that the `All` level can increase overhead on busy instances.

## Changelog

After version `1.4` [here][changelog].

Prior to version `1.4` [here][old-changelog].

[orka]: https://www.macstadium.com/orka
[changelog]: https://github.com/jenkinsci/macstadium-orka-plugin/releases
[old-changelog]: https://wiki.jenkins.io/display/JENKINS/Orka+Change+Log
[Jenkins built-in logging framework]: https://www.jenkins.io/doc/book/system-administration/viewing-logs/
[service-account]: https://support.macstadium.com/hc/en-us/articles/28333065069211-Orka-Cluster-Manage-Service-Accounts
