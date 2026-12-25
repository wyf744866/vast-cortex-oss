#!/usr/bin/env bash
# 在目标机导入事先 save 的沙盒镜像包。不访问外网镜像仓库，不执行 docker pull / docker push。
set -euo pipefail

IN="${1:-vastcortex-agent-sandbox-3.13.tar}"

if [[ ! -f "${IN}" ]]; then
  echo "image tarball not found: ${IN}" >&2
  exit 1
fi

docker load -i "${IN}"
echo "loaded ${IN}"
