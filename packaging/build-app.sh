#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

ROOT="$(repo_root)"
OUT="$(work_app_layer)"
DIST_DIR="$(work_dist)"
VER="$(package_version)"
RAW_VER="$(maven_raw_version)"

mkdir -p "${DIST_DIR}"
rm -rf "${OUT}"
mkdir -p "${OUT}"

# 可选：自定义 Maven settings（私有镜像等）
SETTINGS="${SCRIPT_DIR}/maven/settings.xml"
MVN=(mvn -f "${ROOT}/pom.xml" clean package)
if [[ -f "${SETTINGS}" ]]; then
  MVN+=(-s "${SETTINGS}")
fi
if [[ "${SKIP_TESTS:-true}" == "true" ]]; then
  MVN+=(-DskipTests)
fi
log "running: ${MVN[*]} ${MVN_ARGS:-}"
# shellcheck disable=SC2086
( cd "${ROOT}" && "${MVN[@]}" ${MVN_ARGS:-} )

TGZ="${ROOT}/vast-cortex-bootstrap/target/vast-cortex-${RAW_VER}-dist.tar.gz"
[[ -f "${TGZ}" ]] || die "assembly tarball missing: ${TGZ}"

TMP="${DIST_DIR}/extract-$$"
rm -rf "${TMP}"
mkdir -p "${TMP}"
tar -xzf "${TGZ}" -C "${TMP}"
SRC=$(find "${TMP}" -maxdepth 1 -type d -name 'vast-cortex-*' | head -1)
[[ -n "${SRC}" ]] || die "extracted dist root not found"
cp -a "${SRC}/." "${OUT}/"
rm -rf "${TMP}"

[[ -f "${OUT}/app/vast-cortex.jar" ]] || die "app-layer missing jar"
[[ -f "${OUT}/bin/run.sh" ]] || die "app-layer missing run.sh"
log "app-layer ready at ${OUT} (package_version=${VER})"
