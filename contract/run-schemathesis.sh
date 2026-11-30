#!/usr/bin/env bash
# Pruebas de contrato de la API REST: Schemathesis contra docs/openapi.yaml.
#
# Corre contra la app ya levantada (docker compose up). Genera pedidos a partir
# del OpenAPI y verifica que las respuestas reales cumplan lo declarado: codigos
# de estado, content-type y esquema del cuerpo, y que nunca haya un 5xx.
#
# Se corre una vez por rol (ADMINISTRADOR, PROFESIONAL, PACIENTE): con un solo
# token, los endpoints de los otros roles solo devolverian 403.
#
# Variables (todas opcionales):
#   API_URL          URL de la API vista desde el contenedor de Schemathesis
#   DOCKER_ARGS      argumentos de docker run (en Linux, --network host)
#   MAX_EXAMPLES     casos por operacion y por rol (default 25)
#   CLAVE            contrasena de los usuarios de prueba (default cambiar123)
#
# En Docker Desktop (Windows/Mac) no existe --network host:
#   DOCKER_ARGS="" API_URL=http://host.docker.internal:8080/mediconecta/api contract/run-schemathesis.sh
set -euo pipefail

cd "$(dirname "$0")/.."

IMAGEN="schemathesis/schemathesis:4.34.4"
LOGIN_URL="${LOGIN_URL:-http://localhost:8080/mediconecta/api/usuarios/login}"
API_URL="${API_URL:-http://localhost:8080/mediconecta/api}"
DOCKER_ARGS="${DOCKER_ARGS---network host}"
MAX_EXAMPLES="${MAX_EXAMPLES:-25}"
CLAVE="${CLAVE:-cambiar123}"
REPORTES="${REPORTES:-contract/reportes}"

mkdir -p "$REPORTES"

token_de() {
  curl -fsS -X POST "$LOGIN_URL" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$1\",\"contrasena\":\"$CLAVE\"}" \
    | python3 -c 'import sys, json; print(json.load(sys.stdin)["token"])'
}

estado=0
for usuario in admin@mediconecta.com profesional@mediconecta.com paciente@mediconecta.com; do
  rol="${usuario%%@*}"
  echo "=== Schemathesis como $rol"
  TOKEN="$(token_de "$usuario")"
  # shellcheck disable=SC2086
  # -u: el contenedor escribe el reporte en un directorio del runner; con su
  # usuario por defecto (otro uid) no tiene permiso.
  MSYS_NO_PATHCONV=1 docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp $DOCKER_ARGS \
    -v "$PWD/docs":/spec:ro -v "$PWD/$REPORTES":/reportes \
    "$IMAGEN" run /spec/openapi.yaml \
    --url "$API_URL" \
    --header "Authorization: Bearer $TOKEN" \
    --checks not_a_server_error,status_code_conformance,content_type_conformance,response_schema_conformance \
    --max-examples "$MAX_EXAMPLES" \
    --phases examples,coverage,fuzzing \
    --seed 20260101 \
    --workers 1 \
    --report junit --report-dir /reportes \
    || estado=1
  # Schemathesis nombra el reporte junit-<fecha>.xml: se renombra por rol.
  for r in "$REPORTES"/junit-*.xml; do
    if [ -e "$r" ]; then mv "$r" "$REPORTES/schemathesis-$rol.xml"; fi
  done
done

exit "$estado"
