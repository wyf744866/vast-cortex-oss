#!/usr/bin/env bash
# 将已构建的沙盒镜像导出为离线包。不访问外网镜像仓库，不执行 docker pull / docker push。
set -euo pipefail

IMAGE="${1:-vastcortex-agent-sandbox:3.13}"
OUT="${2:-vastcortex-agent-sandbox-3.13.tar}"

if ! docker image inspect "${IMAGE}" >/dev/null 2>&1; then
  echo "local image not found: ${IMAGE}" >&2
  echo "build it first: docker build -t ${IMAGE} docker/sandbox" >&2
  exit 1
fi

docker save -o "${OUT}" "${IMAGE}"
echo "saved ${IMAGE} -> ${OUT}"
