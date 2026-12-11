#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [[ -f ./config/.env ]]; then
  set -a
  # shellcheck disable=SC1091
  . ./config/.env
  set +a
fi

required=(
  SPRING_DATASOURCE_URL
  SPRING_DATASOURCE_USERNAME
  SPRING_DATASOURCE_PASSWORD
)
missing=0
for name in "${required[@]}"; do
  if [[ -z "${!name:-}" ]]; then
    echo "ERROR: missing required env: $name" >&2
    missing=1
  fi
done
if [[ "$missing" -ne 0 ]]; then
  echo "Copy config/.env.example to config/.env and fill values, or export them." >&2
  exit 1
fi

if [[ ! -f ./app/vast-cortex.jar ]]; then
  echo "ERROR: ./app/vast-cortex.jar not found (run from dist package root)" >&2
  exit 1
fi

exec java ${JAVA_OPTS:-} -jar ./app/vast-cortex.jar \
  --spring.config.additional-location=optional:file:./config/
