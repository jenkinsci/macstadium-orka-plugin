#!/bin/bash

set -euo pipefail

docker rm --force it-jenkins >/dev/null 2>&1 || true
