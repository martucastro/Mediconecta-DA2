#!/usr/bin/env bash
# Demostracion del circuit breaker: con un sistema externo caido, el resto de
# la plataforma sigue funcionando.
#
#   JBOSS_CLI=/ruta/a/wildfly/bin/jboss-cli.sh bash deploy/demo-circuit-breaker.sh
#
# Simula la caida del proveedor de video (mediconecta.video.simular-caida=true,
# se cambia en caliente con jboss-cli), confirma varios turnos de telemedicina
# y comprueba:
#   1. cada confirmacion sigue funcionando de forma degradada (SCRUM-146): el
#      turno queda CONFIRMADO y la sala PENDIENTE, sin 503 ni cobros a
#      reembolsar; tras 3 fallas seguidas el circuito se abre (queda en el log)
#      y el adaptador falla al instante, sin llamar al proveedor;
#   2. mientras tanto, otro paciente reserva y confirma un turno presencial
#      (con su copago), y los demas endpoints responden 200;
#   3. al volver el proveedor, el reintento programado (ReintentoDeSalas, cada
#      15 s) crea las salas pendientes (el circuito se cierra solo) y cada
#      paciente pago una sola vez.
#
# Variables: BASE (URL de la API), JBOSS_CLI (ruta a jboss-cli.sh o .bat, como
# en smoke-test.sh --resiliencia), SERVER_LOG (ruta de server.log, opcional,
# para verificar apertura y cierre) y las contrasenas del seed. Desde SCRUM-145
# la API usa JWT: cada usuario se logea una vez y el resto de los pedidos mandan
# "Authorization: Bearer <token>", igual que smoke-test.sh.

set -u
BASE="${BASE:-http://127.0.0.1:8080/mediconecta/api}"
SERVER_LOG="${SERVER_LOG:-}"
token_de() { # email, password -> token (vacio si el login fallo)
  curl -s -H "Content-Type: application/json" -d "{\"email\":\"$1\",\"contrasena\":\"$2\"}" "$BASE/usuarios/login" \
    | grep -o '"token":"[^"]*"' | sed 's/.*:"\(.*\)"/\1/'
}
ADMIN=$(token_de admin@mediconecta.com "${MEDICONECTA_ADMIN_PASSWORD:-cambiar123}")
PROF=$(token_de profesional@mediconecta.com "${MEDICONECTA_PROFESIONAL_PASSWORD:-cambiar123}")
PACI=$(token_de paciente@mediconecta.com "${MEDICONECTA_PACIENTE_PASSWORD:-cambiar123}")
if [ -z "$ADMIN" ] || [ -z "$PROF" ] || [ -z "$PACI" ]; then
  echo "No se pudo obtener el token de alguno de los usuarios semilla (servidor arriba, contrasenas MEDICONECTA_*_PASSWORD)." >&2
  exit 2   # 2 = no se pudo preparar la demo; 1 = alguna comprobacion fallo
fi
PROP="/system-property=mediconecta.video.simular-caida"
PAGO=(-H "Content-Type: application/json" -d '{"tokenMedioDePago":"tok_visa_demo"}')

if [ -z "${JBOSS_CLI:-}" ] || [ ! -f "$JBOSS_CLI" ]; then
  echo "Hace falta JBOSS_CLI con la ruta a jboss-cli.sh o jboss-cli.bat"
  exit 2
fi

ok=0; fallos=0
comprobar() { # descripcion, esperado, obtenido
  if [ "$2" = "$3" ]; then printf "  OK    %-58s %s\n" "$1" "$3"; ok=$((ok+1))
  else printf "  FALLA %-58s esperaba %s, obtuvo %s\n" "$1" "$2" "$3"; fallos=$((fallos+1)); fi
}
codigo() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
cli() { "$JBOSS_CLI" --connect "$@" >/dev/null 2>&1 </dev/null; }
restaurar() { cli "$PROP:remove"; }
trap restaurar EXIT
restaurar   # parte de un estado limpio, por si quedo algo de una corrida anterior

# Fecha unica por corrida para no chocar con franjas de corridas anteriores.
D=$(( ($(date +%s) / 60) % 28 + 1 )); M=$(( $(date +%s) % 60 ))
DIA=$(printf '2028-03-%02d' "$D")
nueva() { curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
  -d "{\"fechaHora\":\"$1\",\"modalidad\":\"$2\"$3}" "$BASE/turnos/disponibilidad" | sed -n 's/.*"id":\([0-9]*\).*/\1/p'; }
reservar() { codigo -H "Authorization: Bearer $1" -H "Content-Type: application/json" -d "{\"turnoId\":$2}" "$BASE/turnos"; }
cuenta() { grep -c "Circuit breaker 'proveedor-de-video': $1" "$SERVER_LOG"; }
sala_creada() { curl -s -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/$1" | grep -q '"estado":"CREADA"'; }
en_estado() { # turnoId, estado
  curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios" | tr '{' '\n' | grep "\"id\":${1}[,}]" | grep -q "$2" && echo si || echo no; }

echo "Circuit breaker: el proveedor de video se cae, la plataforma sigue"
echo
# Un hold vigente por paciente: el turno presencial lo reserva otro paciente,
# que se registra ahora y se atiende como particular.
OTRO_EMAIL="demo-cb-$(date +%s)@mediconecta.com"
curl -s -o /dev/null -H "Content-Type: application/json" \
     -d "{\"nombre\":\"Paciente demo\",\"email\":\"$OTRO_EMAIL\",\"rol\":\"PACIENTE\",\"contrasena\":\"cambiar123\"}" \
     "$BASE/usuarios"
OTRO=$(token_de "$OTRO_EMAIL" cambiar123)
if [ -z "$OTRO" ]; then
  echo "No se pudo registrar o logear al paciente de la demo ($OTRO_EMAIL)." >&2
  exit 2
fi
TELES=()
for i in 1 2 3 4; do
  TELES+=("$(nueva "${DIA}T$(printf '%02d' $((8 + i))):$(printf '%02d' "$M"):00" TELEMEDICINA "")")
done
PRES=$(nueva "${DIA}T23:30:00" PRESENCIAL ',"consultorio":"101"')
[ -n "$SERVER_LOG" ] && ANTES=$(cuenta ABIERTO)

echo "1) Se cae el proveedor de video (simulado): confirmar sigue funcionando"
cli "$PROP:add(value=true)"
for i in 1 2 3 4; do
  T=${TELES[$((i - 1))]}
  reservar "$PACI" "$T" >/dev/null
  comprobar "confirmar telemedicina, turno $i (200, degradado)" 200 "$(codigo -H "Authorization: Bearer $PACI" -X PUT "${PAGO[@]}" "$BASE/turnos/$T/confirmar")"
done
comprobar "el turno 1 queda CONFIRMADO"            "si" "$(en_estado "${TELES[0]}" CONFIRMADO)"
comprobar "con la sala PENDIENTE (sin enlace)"     "si" \
          "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/${TELES[0]}" | grep -q '"estado":"PENDIENTE"' && echo si || echo no)"
if [ -n "$SERVER_LOG" ]; then
  comprobar "el log registra la apertura del circuito (una vez)" 1 "$(( $(cuenta ABIERTO) - ANTES ))"
fi

echo
echo "2) Con el circuito abierto, el resto de la plataforma funciona"
comprobar "otro paciente reserva un turno PRESENCIAL"  200 "$(reservar "$OTRO" "$PRES")"
comprobar "y lo confirma (cobra el copago)"           200 "$(codigo -H "Authorization: Bearer $OTRO" -X PUT "${PAGO[@]}" "$BASE/turnos/$PRES/confirmar")"
comprobar "mis turnos (paciente)"                     200 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/turnos/mios")"
comprobar "listar usuarios (admin)"                   200 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/usuarios")"
comprobar "disponibilidad de turnos"                  200 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/turnos?profesionalId=2")"

echo
echo "3) Vuelve el proveedor: las salas pendientes se crean solas y el circuito se cierra"
restaurar
echo "  esperando el reintento programado (hasta ${ESPERA_S:-60} s)..."
creadas=0
for _ in $(seq 1 $(( ${ESPERA_S:-60} * 2 ))); do
  creadas=0
  for T in "${TELES[@]}"; do sala_creada "$T" && creadas=$((creadas + 1)); done
  [ "$creadas" -eq "${#TELES[@]}" ] && break
  sleep 0.5
done
comprobar "las 4 salas pendientes se crearon"        4 "$creadas"
comprobar "y el paciente tiene su enlace"            "si" \
          "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/${TELES[0]}" | grep -q '"enlace":"http' && echo si || echo no)"
comprobar "el paciente pago una sola vez"            1 "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=${TELES[0]}" | grep -o '"estado":"APROBADO"' | wc -l | tr -d ' ')"
comprobar "y no hubo reembolsos que compensar"       0 "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=${TELES[0]}" | grep -o '"estado":"REEMBOLSADO"' | wc -l | tr -d ' ')"
[ -n "$SERVER_LOG" ] && comprobar "el log registra el cierre del circuito" "si" \
          "$(tail -n 200 "$SERVER_LOG" | grep -q "proveedor-de-video': CERRADO" && echo si || echo no)"

echo
echo "Resultado: $ok correctas, $fallos fallidas"
[ "$fallos" -eq 0 ]
