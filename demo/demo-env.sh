#!/usr/bin/env bash
# Atajos para la demo final. Se CARGA (no se ejecuta), una vez por terminal, desde
# la raiz del repositorio, en Git Bash:
#
#   source demo/demo-env.sh
#
# Define:  $BASE  $PACI  $PROF  $ADMIN   (tokens ya logueados)
#          jcli "<operacion>"   jboss-cli dentro del contenedor
#          sims                 lista las propiedades de simulacion (tiene que dar [])
#          preflight            chequeo de 1 minuto: todo en verde o te dice que falta
#          logs_wf / logs_node  logs en vivo (wildfly filtrado / recordatorios)
#          logs_wf_todo         logs de wildfly sin filtrar
#          login429             los 6 logins seguidos del paso de seguridad
#          mios                 tus turnos como paciente
#          renovar              vuelve a loguear los 3 usuarios (si pasaron 60 min)
#
# MSYS_NO_PATHCONV: sin esto Git Bash convierte /opt/jboss/... en
# C:/Program Files/Git/opt/... y `docker compose exec` falla.
export MSYS_NO_PATHCONV=1
export BASE="${BASE:-http://localhost:8080/mediconecta/api}"

token() { # email, clave -> JWT (vacio si falla)
  curl -s -H 'Content-Type: application/json' \
    -d "{\"email\":\"$1\",\"contrasena\":\"$2\"}" "$BASE/usuarios/login" \
    | sed -n 's/.*"token":"\([^"]*\)".*/\1/p'
}

renovar() {
  PACI=$(token paciente@mediconecta.com "${MEDICONECTA_PACIENTE_PASSWORD:-cambiar123}")
  PROF=$(token profesional@mediconecta.com "${MEDICONECTA_PROFESIONAL_PASSWORD:-cambiar123}")
  ADMIN=$(token admin@mediconecta.com "${MEDICONECTA_ADMIN_PASSWORD:-cambiar123}")
  export PACI PROF ADMIN
  echo "tokens: PACI=${#PACI} PROF=${#PROF} ADMIN=${#ADMIN} caracteres (ninguno puede ser 0)"
}

jcli() { docker compose exec -T wildfly /opt/jboss/wildfly/bin/jboss-cli.sh --connect "$1"; }
sims() { jcli ":read-children-names(child-type=system-property)"; }
mios() { curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios"; echo; }

logs_wf()      { docker compose logs -f --tail 0 wildfly | grep --line-buffered -iE 'AUT-OS|Pasarela|Notificacion simulada|IA especialidad|Circuit breaker|Hold vencido|Reclamo|Sala|activemq-client'; }
logs_wf_todo() { docker compose logs -f --tail 0 wildfly; }
logs_node()    { docker compose logs -f --tail 0 recordatorios; }

login429() {
  for i in 1 2 3 4 5 6; do
    curl -s -o /dev/null -w '%{http_code}\n' -H 'Content-Type: application/json' \
      -d '{"email":"demo-bloqueo@mediconecta.com","contrasena":"mal"}' "$BASE/usuarios/login"
  done
}

preflight() {
  local ok=1
  chk() { if [ "$2" = "1" ]; then echo "  OK    $1"; else echo "  FALTA $1"; ok=0; fi; }
  echo "== Preflight =="
  docker compose ps --format '{{.Service}} {{.Status}}' | sed 's/^/  /'
  chk "wildfly healthy"        "$(docker compose ps wildfly --format '{{.Status}}' | grep -q healthy && echo 1)"
  chk "db healthy"             "$(docker compose ps db --format '{{.Status}}' | grep -q healthy && echo 1)"
  chk "recordatorios arriba"   "$(docker compose ps recordatorios --format '{{.Status}}' | grep -q '^Up' && echo 1)"
  chk "API responde 200"       "$([ "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/usuarios/profesionales")" = 200 ] && echo 1)"
  chk "Node con suscripcion durable" "$(docker compose logs recordatorios 2>&1 | grep -q 'Suscripcion durable activa' && echo 1)"
  renovar >/dev/null
  chk "token PACI"             "$([ -n "$PACI" ] && echo 1)"
  chk "token PROF"             "$([ -n "$PROF" ] && echo 1)"
  chk "token ADMIN"            "$([ -n "$ADMIN" ] && echo 1)"
  chk "base limpia (0 turnos del paciente)" "$([ "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios")" = '[]' ] && echo 1)"
  chk "sin propiedades de simulacion" "$(sims 2>&1 | tr -d ' \n' | grep -q '"result"=>\[\]' && echo 1)"
  [ $ok = 1 ] && echo "== TODO EN VERDE ==" || echo "== HAY COSAS EN ROJO: mira el plan B del paso =="
}

renovar
