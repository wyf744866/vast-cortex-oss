#!/usr/bin/env bash
# sourced by build-*.sh — 不要直接执行
set -euo pipefail

_packaging_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REPO_ROOT="$(cd "${_packaging_dir}/.." && pwd)"

log() { echo "[packaging] $*"; }
die() { echo "[packaging] ERROR: $*" >&2; exit 1; }

repo_root() { echo "${REPO_ROOT}"; }

maven_raw_version() {
  local v
  v=$(sed -n '/<\/parent>/,$p' "${REPO_ROOT}/pom.xml" \
    | sed -n 's:.*<version>\([^<]*\)</version>.*:\1:p' \
    | head -1)
  [[ -n "${v}" ]] || die "cannot read raw version from pom.xml"
  echo "${v}"
}

package_version() {
  local v
  if [[ -n "${VAST_CORTEX_VERSION:-}" ]]; then
    echo "${VAST_CORTEX_VERSION%-SNAPSHOT}"
    return
  fi
  v="$(maven_raw_version)"
  echo "${v%-SNAPSHOT}"
}

build_timestamp() { date +%Y%m%d%H; }

arch_label() {
  case "$(uname -m)" in
    x86_64|amd64) echo x86_64 ;;
    aarch64|arm64) echo aarch64 ;;
    *) uname -m ;;
  esac
}

target_arch() {
  case "${VAST_CORTEX_TARGET_ARCH:-}" in
    "") arch_label ;;
    x86_64|aarch64) echo "${VAST_CORTEX_TARGET_ARCH}" ;;
    *) die "VAST_CORTEX_TARGET_ARCH 仅支持 x86_64 / aarch64，当前为 ${VAST_CORTEX_TARGET_ARCH}" ;;
  esac
}

pkg_arch() { target_arch; }

work_app_layer() { echo "${REPO_ROOT}/packaging/work/app-layer"; }
work_dist() { echo "${REPO_ROOT}/packaging/work/dist"; }

make_zip() {
  local out_zip="$1"
  local src_dir="$2"
  local entry="$3"
  local base
  [[ -d "${src_dir}/${entry}" ]] || die "make_zip: missing ${src_dir}/${entry}"
  rm -f "${out_zip}"
  if command -v zip >/dev/null 2>&1; then
    ( cd "${src_dir}" && zip -qr "${out_zip}" "${entry}" )
  elif command -v python3 >/dev/null 2>&1; then
    log "zip not found; using python3 zipfile for ${out_zip}"
    base="${out_zip%.zip}"
    python3 - "${base}" "${src_dir}" "${entry}" <<'PY'
import shutil, sys
shutil.make_archive(sys.argv[1], "zip", root_dir=sys.argv[2], base_dir=sys.argv[3])
PY
  else
    die "neither zip nor python3 found; install zip or python3"
  fi
  [[ -f "${out_zip}" ]] || die "failed to create ${out_zip}"
}

zip_list() {
  local out_zip="$1"
  if command -v unzip >/dev/null 2>&1; then
    unzip -l "${out_zip}"
  elif command -v python3 >/dev/null 2>&1; then
    python3 - "${out_zip}" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    for name in z.namelist():
        print(name)
PY
  else
    die "neither unzip nor python3 found; cannot list ${out_zip}"
  fi
}
