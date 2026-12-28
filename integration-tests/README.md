# MacStadium Jenkins Plugin Integration Tests

These tests build the plugin from this repository, start a Jenkins with it in Docker, and run real builds on an Orka 3+ cluster. They run from a developer machine only.

## Tools

Node.js and [Playwright Test](https://playwright.dev/docs/intro). Playwright runs the tests and makes the REST calls to Jenkins and Orka.

## Prerequisites

1. Node.js 18 or later, Docker, and what the plugin itself needs to build (see the [development guide](../development/DEVELOPING.md)).
2. A VPN connection to the Orka cluster. The Jenkins container must reach the Orka API and the VMs over SSH.
3. An Orka service account token, for example from `orka3 sa token <name>`.
4. A VM image on the cluster with SSH enabled and a Java that the Jenkins version under test accepts on agents.

## Run the tests

```bash
npm install
ORKA_ENDPOINT=<orka-api-url> ORKA_TOKEN=<token> npm test
```

Before the first test, `jenkins-setup/start-jenkins.sh` builds the plugin with Maven, bakes it into a Jenkins image and starts a container named `it-jenkins` on `localhost:8080`. After the last test the container is removed. Jenkins keeps nothing between runs.

To run one test, pass Playwright's options after `--`:

```bash
npm test -- -g "short job"
```

## How the tests work

- `jenkins-setup/init-cloud.groovy` runs when Jenkins starts. It creates an admin user, a `Secret text` credential with the Orka token, the VM SSH credential, and an Orka cloud named `it-orka-cloud` with no agent templates.
- Each test adds its own agent template through the Jenkins script console (`lib/groovy/set-template.groovy`), with its own label. A test never inherits another test's template state.
- Builds are started and followed through the Jenkins REST API (`lib/jenkins.js`).
- `lib/orka.js` talks to the Orka API with the token, to check what is on the cluster.
- Every VM, agent, job and label of a run starts with a run id such as `it-3fa9c1`. After each test the run's agents are terminated, and the test fails if a VM or an emulator with that prefix is still on the cluster.

## Config options

All options are environment variables.

| Option                   | Description                                                                         | Default                 |
| ------------------------ | ----------------------------------------------------------------------------------- | ----------------------- |
| `ORKA_ENDPOINT`          | URL of the Orka API. Required.                                                      |                         |
| `ORKA_TOKEN`             | Orka service account token. Required.                                               |                         |
| `ORKA_NAMESPACE`         | Namespace the agents' VMs are deployed in                                           | `orka-default`          |
| `ORKA_IGNORE_SSL_ERRORS` | Accept an untrusted certificate from the Orka API                                   | `false`                 |
| `VM_IMAGE`               | Image for the agents' VMs                                                           | `tahoe-android`         |
| `VM_CPU`                 | CPU cores of the agents' VMs                                                        | `4`                     |
| `VM_MEMORY`              | Memory of the agents' VMs in GB, or `auto`                                          | `auto`                  |
| `VM_SSH_USER`            | SSH user of the VM image                                                            | `admin`                 |
| `VM_SSH_PASSWORD`        | SSH password of the VM image                                                        | `admin`                 |
| `VM_REMOTE_FS`           | Agent root directory on the VM                                                      | `/Users/admin`          |
| `VM_JAVA_PATH`           | Path of `java` on the VM, when it is not on the SSH user's `PATH`                   |                         |
| `JENKINS_TAG`            | Tag of the `jenkins/jenkins` image to test against                                  | `2.580.3-lts-jdk21`     |
| `JENKINS_PORT`           | Port on `localhost` for the container. Set `JENKINS_URL` to match.                  | `8080`                  |
| `JENKINS_URL`            | URL the tests reach Jenkins at                                                      | `http://localhost:8080` |
| `JENKINS_USER`           | Jenkins admin user that is created and used                                         | `admin`                 |
| `JENKINS_PASSWORD`       | Its password                                                                        | `admin`                 |
| `SKIP_PLUGIN_BUILD`      | `true` reuses `target/macstadium-orka.hpi` instead of running Maven                 | `false`                 |
| `KEEP_JENKINS`           | `true` leaves the container running after the tests, to look at Jenkins             | `false`                 |
| `SKIP_JENKINS_SETUP`     | `true` uses the Jenkins already at `JENKINS_URL` and neither starts nor stops one   | `false`                 |
| `IT_RUN_ID`              | The run id. Set it to get predictable names.                                        | `it-` and 6 hex digits  |

`npm run jenkins:start` and `npm run jenkins:stop` start and stop the container without running tests. With `SKIP_JENKINS_SETUP=true` the tests then reuse it, which saves the image build while writing a test.

## Troubleshooting

- **Jenkins does not start.** `docker logs it-jenkins` shows the controller log, including errors from `init-cloud.groovy`.
- **A build never starts.** Run with `KEEP_JENKINS=true`, open `http://localhost:8080` (`admin` / `admin`) and look at the build queue and at `Manage Jenkins` > `System Log`.
- **Leftovers after an interrupted run.** List them with `orka3 vm list` and `orka3 emulator list`. Their names start with the run id printed at the start of the run.
