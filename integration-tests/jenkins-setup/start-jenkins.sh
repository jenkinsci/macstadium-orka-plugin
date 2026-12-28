#!/bin/bash

# Builds the plugin, bakes it into a Jenkins image and starts that image. Jenkins is ready when this returns.
#
#   ORKA_ENDPOINT, ORKA_TOKEN   required, handed to the container for init-cloud.groovy
#   SKIP_PLUGIN_BUILD=true      reuse target/macstadium-orka.hpi instead of running Maven
#   JENKINS_TAG                 tag of jenkins/jenkins to test against, default 2.580.3-lts-jdk21
#   JENKINS_PORT                port on localhost, default 8080

set -euo pipefail

SETUP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_DIR="$(cd "$SETUP_DIR/../.." && pwd)"

IMAGE_NAME=orka/it-jenkins
CONTAINER_NAME=it-jenkins
JENKINS_TAG="${JENKINS_TAG:-2.580.3-lts-jdk21}"
JENKINS_PORT="${JENKINS_PORT:-8080}"
HPI="$REPO_DIR/target/macstadium-orka.hpi"
WAIT_SECONDS=300

: "${ORKA_ENDPOINT:?Set ORKA_ENDPOINT to the URL of the Orka API}"
: "${ORKA_TOKEN:?Set ORKA_TOKEN to an Orka service account token}"

if [ "${SKIP_PLUGIN_BUILD:-false}" = "true" ] && [ -f "$HPI" ]; then
  echo "Using the plugin already built at $HPI"
else
  echo "Building the plugin..."
  (cd "$REPO_DIR" && mvn --batch-mode --quiet package -DskipTests)
fi

cp "$HPI" "$SETUP_DIR/macstadium-orka.hpi"

docker rm --force "$CONTAINER_NAME" >/dev/null 2>&1 || true
docker build --build-arg "JENKINS_TAG=$JENKINS_TAG" --tag "$IMAGE_NAME" "$SETUP_DIR"

# The home directory is not mounted, so every run starts from an empty Jenkins. The variables without a value
# are passed through from this shell when they are set.
docker run \
  --name "$CONTAINER_NAME" \
  --rm \
  --detach \
  --publish "127.0.0.1:$JENKINS_PORT:8080" \
  --env ORKA_ENDPOINT \
  --env ORKA_TOKEN \
  --env ORKA_IGNORE_SSL_ERRORS \
  --env JENKINS_USER \
  --env JENKINS_PASSWORD \
  --env VM_SSH_USER \
  --env VM_SSH_PASSWORD \
  "$IMAGE_NAME" >/dev/null

echo "Waiting for Jenkins on port $JENKINS_PORT..."
for _ in $(seq 1 $((WAIT_SECONDS / 5))); do
  # The login page answers 200 only once the init scripts have run.
  status=$(curl --silent --output /dev/null --write-out '%{http_code}' "http://127.0.0.1:$JENKINS_PORT/login" || true)
  if [ "$status" = "200" ]; then
    # Read the whole log before searching it. Piping it into a grep that stops at the first match fails
    # under pipefail when grep closes the pipe early.
    log=$(docker logs "$CONTAINER_NAME" 2>&1)
    if [[ "$log" == *"Created cloud it-orka-cloud"* ]]; then
      echo "Jenkins is ready."
      exit 0
    fi
    echo "Jenkins started, but init-cloud.groovy did not create the cloud. Container log:" >&2
    docker logs --tail 80 "$CONTAINER_NAME" >&2
    exit 1
  fi
  if [ -z "$(docker ps --quiet --filter "name=^${CONTAINER_NAME}$")" ]; then
    echo "The Jenkins container exited." >&2
    exit 1
  fi
  sleep 5
done

echo "Jenkins did not start within $WAIT_SECONDS seconds. Container log:" >&2
docker logs --tail 80 "$CONTAINER_NAME" >&2
exit 1
