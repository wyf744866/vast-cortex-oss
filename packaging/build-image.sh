#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

LAYER="$(work_app_layer)"
if [[ ! -f "${LAYER}/app/vast-cortex.jar" ]]; then
  log "app-layer missing; running build-app.sh"
  "${SCRIPT_DIR}/build-app.sh"
fi

# 开源默认：本地 / 任意 Registry。示例：
#   IMAGE_TAG=ghcr.io/<org>/vast-cortex:0.1.0 ./packaging/build-image.sh
#   IMAGE_TAG=vast-cortex:local PUSH=false ./packaging/build-image.sh
BRANCH_TAG="${BRANCH_TAG:-local}"
BRANCH_TAG="${BRANCH_TAG//\//-}"
IMAGE_TAG="${IMAGE_TAG:-vast-cortex:${BRANCH_TAG}}"
PUSH="${PUSH:-false}"

CTX="$(work_dist)/docker-context"
rm -rf "${CTX}"
mkdir -p "${CTX}"
cp "${SCRIPT_DIR}/Dockerfile" "${CTX}/Dockerfile"
cp -a "${LAYER}" "${CTX}/app-layer"
rm -f "${CTX}/app-layer/config/.env"

log "docker build -t ${IMAGE_TAG}"
docker build -t "${IMAGE_TAG}" "${CTX}"

if [[ "${PUSH}" == "true" ]]; then
  log "docker push ${IMAGE_TAG}"
  docker push "${IMAGE_TAG}"
fi
log "image ready: ${IMAGE_TAG}"
echo "${IMAGE_TAG}"
