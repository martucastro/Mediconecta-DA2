#!/usr/bin/env bash
# Corre la coleccion de Postman con Newman, sin intervencion manual.
#
# Quedan afuera las carpetas que piden un paso a mano (esperar ~5 min a que
# expire el hold, o tirar y levantar a mano el legado o el proveedor de video
# con docker): 04, 08b, 08c y 08d. El resto de la coleccion, incluida la 11
# (matriz exito/error de cada endpoint), corre entera.
#
# Uso: postman/correr-newman.sh [-- opciones extra de newman]
#   BASE_URL / SOAP_URL pisan los valores del environment.
set -euo pipefail

cd "$(dirname "$0")/.."

NEWMAN="newman@6.2.1"
COLECCION="postman/MediConecta-Demo.postman_collection.json"
ENTORNO="postman/MediConecta-Demo.postman_environment.json"
REPORTES="${REPORTES:-postman/reportes}"
mkdir -p "$REPORTES"

carpetas=(
  "00 - Setup"
  "01 - ServicioDeUsuarios (autenticacion y roles)"
  "02 - ServicioDeTurnos (stateful, hold, autorizacion programatica)"
  "02b - Camino feliz opcional (segundo turno, de PACIENTE_B)"
  "03 - ServicioDeHistoriaClinica (Factory, autorizacion fina)"
  "05 - Mensajeria asincronica (topico TurnoConfirmado, NotificacionMDB)"
  "06 - Obra social legado (SOAP, sistema externo simulado)"
  "07 - ServicioDeTelemedicina (proveedor de video simulado)"
  "08a - Pasarela de pago no disponible o que rechaza"
  "09 - ServicioDeObrasSociales (afiliaciones)"
  "10 - Idempotency-Key y ETag (SCRUM-141)"
  "11 - Cobertura de endpoints (exito y error de cada operacion)"
)

args=()
for c in "${carpetas[@]}"; do args+=(--folder "$c"); done
[ -n "${BASE_URL:-}" ] && args+=(--env-var "base_url=$BASE_URL")
[ -n "${SOAP_URL:-}" ] && args+=(--env-var "soap_url=$SOAP_URL")

exec npx --yes "$NEWMAN" run "$COLECCION" -e "$ENTORNO" "${args[@]}" \
  --reporters cli,junit --reporter-junit-export "$REPORTES/newman.xml" \
  "$@"
