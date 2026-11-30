#!/usr/bin/env bash
# Regenera docs/documento-final.pdf desde docs/documento-final.md (SCRUM-395).
# Solo necesita Docker: instala Chromium y las dependencias en un contenedor descartable.
#
#   bash docs/pdf/generar.sh                                 # el documento final
#   bash docs/pdf/generar.sh docs/otro.md docs/otro.pdf      # cualquier otro Markdown del repo
set -euo pipefail
raiz="$(cd "$(dirname "$0")/../.." && pwd)"
entrada="${1:-docs/documento-final.md}"
salida="${2:-docs/documento-final.pdf}"

docker run --rm -v "$raiz":/repo -w /repo/docs/pdf \
  -e HOST_UID="$(id -u)" -e HOST_GID="$(id -g)" \
  node:22 bash -c '
    set -e
    apt-get update -qq >/dev/null && apt-get install -y -qq chromium fonts-noto-core fonts-noto-color-emoji >/dev/null
    trap "rm -rf node_modules package-lock.json" EXIT
    npm install --no-audit --no-fund --silent
    node generar.mjs "/repo/'"$entrada"'" "/repo/'"$salida"'"
    chown "$HOST_UID:$HOST_GID" "/repo/'"$salida"'"
  '
