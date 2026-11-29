#!/usr/bin/env bash
# Verificacion de humo de MediConecta.
#
# Recorre el flujo completo contra un servidor ya desplegado y comprueba que
# la seguridad, el hold, el copago, la sala de video, las notificaciones y los
# reclamos se comporten como se espera, incluida la falla de la pasarela de pago.
#
#   bash deploy/smoke-test.sh [--rapido] [--resiliencia]
#
# --rapido        Saltea la expiracion del hold, que espera 5 minutos a
#                 proposito porque la gestiona el contenedor.
# --resiliencia   Agrega la demo de fallas del legado de la obra social, del
#                 proveedor de video y de la pasarela, y comprueba el fallback
#                 de cada uno (SCRUM-146): con el legado caido se reserva con la
#                 cobertura pendiente; con el video caido se confirma y la sala
#                 se crea despues; con la pasarela caida el turno sigue
#                 reservado y se ofrece reintentar. Las provoca con system properties de
#                 WildFly, asi que necesita JBOSS_CLI con la ruta a
#                 jboss-cli.sh (o .bat). Las quita siempre al terminar, incluso
#                 si el script se interrumpe. Termina con el circuit breaker
#                 de la pasarela (espera 11 s a que se vuelva a cerrar).
#
#   JBOSS_CLI=/ruta/a/wildfly/bin/jboss-cli.sh bash deploy/smoke-test.sh --rapido --resiliencia
#
# --reinicio      Agrega la prueba de que no se pierden mensajes si el servidor
#                 se reinicia (SCRUM-136): corta la entrega de los MDB, confirma
#                 un turno, hace un reload de WildFly y comprueba que despues
#                 aparecen la notificacion y el reclamo. Tambien necesita
#                 JBOSS_CLI. Usarlo con --rapido (un hold vigente por paciente).
#
# Corre una sola vez por base: usa franjas con fecha fija (enero de 2027).

set -u
BASE="${BASE:-http://127.0.0.1:8080/mediconecta/api}"
# Mismas variables que lee el seed de usuarios en el primer arranque (README, paso 3).
ADMIN_EMAIL="admin@mediconecta.com"; ADMIN_PASSWORD="${MEDICONECTA_ADMIN_PASSWORD:-cambiar123}"
PROF_EMAIL="profesional@mediconecta.com"; PROF_PASSWORD="${MEDICONECTA_PROFESIONAL_PASSWORD:-cambiar123}"
PACI_EMAIL="paciente@mediconecta.com"; PACI_PASSWORD="${MEDICONECTA_PACIENTE_PASSWORD:-cambiar123}"
# Confirmar cobra el copago (SCRUM-93) y el cuerpo es JSON. La pasarela simulada
# aprueba cualquier token salvo los que empiezan con "rechazar" o "caer".
PAGO=(-H "Content-Type: application/json" -d '{"tokenMedioDePago":"tok_visa_demo"}')

RAPIDO=no; RESILIENCIA=no; REINICIO=no
for arg in "$@"; do
  case "$arg" in
    --rapido) RAPIDO=si ;;
    --resiliencia) RESILIENCIA=si ;;
    --reinicio) REINICIO=si ;;
    *) echo "Opcion desconocida: $arg (usar --rapido, --resiliencia y/o --reinicio)"; exit 2 ;;
  esac
done

if { [ "$RESILIENCIA" = "si" ] || [ "$REINICIO" = "si" ]; } && { [ -z "${JBOSS_CLI:-}" ] || [ ! -f "$JBOSS_CLI" ]; }; then
  echo "--resiliencia y --reinicio necesitan JBOSS_CLI con la ruta a jboss-cli.sh o jboss-cli.bat"
  exit 2
fi

ok=0; fallos=0

comprobar() { # descripcion, esperado, obtenido
  if [ "$2" = "$3" ]; then
    printf "  OK    %-52s %s\n" "$1" "$3"; ok=$((ok+1))
  else
    printf "  FALLA %-52s esperaba %s, obtuvo %s\n" "$1" "$2" "$3"; fallos=$((fallos+1))
  fi
}

codigo() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
tipo() { curl -s -o /dev/null -w '%{content_type}' "$@" | cut -d';' -f1; }
estado_del_cuerpo() { curl -s "$@" | grep -o '"status":[0-9]*' | grep -o '[0-9]*$'; } # el "status" del Problem Details

# SCRUM-145: ya no hay Basic, asi que no hay "credencial" que mandar en cada
# pedido. Se logea una vez por usuario y lo que se guarda es el JWT (el campo
# "token" del cuerpo del login); el resto del script lo manda como
# "Authorization: Bearer <token>".
token_de() { # email, password -> token (vacio si el login fallo)
  curl -s -H "Content-Type: application/json" -d "{\"email\":\"$1\",\"contrasena\":\"$2\"}" "$BASE/usuarios/login" \
    | grep -o '"token":"[^"]*"' | sed 's/.*:"\(.*\)"/\1/'
}

ADMIN=$(token_de "$ADMIN_EMAIL" "$ADMIN_PASSWORD")
PROF=$(token_de "$PROF_EMAIL" "$PROF_PASSWORD")
PACI=$(token_de "$PACI_EMAIL" "$PACI_PASSWORD")
if [ -z "$ADMIN" ] || [ -z "$PROF" ] || [ -z "$PACI" ]; then
  echo "No se pudo obtener el token de alguno de los usuarios semilla."
  echo "¿Esta el servidor arriba, con las contraseñas de MEDICONECTA_*_PASSWORD correctas (README, paso 3)?"
  exit 2
fi

# Los consumidores de JMS corren despues de la respuesta HTTP, en otros hilos:
# lo que dejan (notificacion, reclamo) puede tardar unos milisegundos en verse.
# sondear reintenta el GET hasta que algun objeto del listado cumpla el patron.
sondear() { # token, ruta, patron (grep -E sobre cada objeto JSON), reintentos de 0,5 s (30 por defecto)
  local i
  for i in $(seq 1 "${4:-30}"); do
    if curl -s -H "Authorization: Bearer $1" "$BASE$2" | tr '{' '\n' | grep -Eq "$3"; then echo si; return; fi
    sleep 0.5
  done
  echo no
}

# Confirma un turno ya reservado con el token de medio de pago indicado: devuelve el codigo HTTP.
confirmar_con() { # token, turnoId, tokenMedioDePago
  codigo -H "Authorization: Bearer $1" -X PUT -H "Content-Type: application/json" -d "{\"tokenMedioDePago\":\"$3\"}" "$BASE/turnos/$2/confirmar"
}

echo "MediConecta, verificacion de humo contra $BASE"
echo
echo "Autenticacion y autorizacion"
comprobar "anonimo a historia clinica"        401 "$(codigo "$BASE/historias/paciente/3")"
comprobar "login con contraseña incorrecta"   401 "$(codigo -H "Content-Type: application/json" \
                                                     -d '{"email":"admin@mediconecta.com","contrasena":"mal"}' "$BASE/usuarios/login")"
comprobar "admin lista usuarios"              200 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/usuarios")"
comprobar "paciente NO lista usuarios"        403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/usuarios")"
comprobar "profesional NO lista usuarios"     403 "$(codigo -H "Authorization: Bearer $PROF" "$BASE/usuarios")"

echo
echo "Errores en Problem Details, RFC 9457 (SCRUM-132 / SCRUM-137)"
comprobar "400 modalidad desconocida: problem+json" application/problem+json "$(tipo -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
                                                     -d '{"fechaHora":"2027-01-15T14:00:00","modalidad":"DOMICILIO"}' "$BASE/turnos/disponibilidad")"
comprobar "400 modalidad desconocida: status 400"   400 "$(estado_del_cuerpo -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
                                                     -d '{"fechaHora":"2027-01-15T14:00:00","modalidad":"DOMICILIO"}' "$BASE/turnos/disponibilidad")"
comprobar "401 del contenedor"                application/problem+json "$(tipo "$BASE/turnos/mios")"
comprobar "401 del contenedor: status 401"    401 "$(estado_del_cuerpo "$BASE/turnos/mios")"
comprobar "403 del contenedor (web.xml)"      application/problem+json "$(tipo -H "Authorization: Bearer $PACI" "$BASE/usuarios")"
comprobar "403 del contenedor: status 403"    403 "$(estado_del_cuerpo -H "Authorization: Bearer $PACI" "$BASE/usuarios")"
comprobar "403 del componente"                application/problem+json "$(tipo -H "Authorization: Bearer $PACI" "$BASE/usuarios/999999999")"
comprobar "404 de un usuario inexistente"     application/problem+json "$(tipo -H "Authorization: Bearer $ADMIN" "$BASE/usuarios/999999999")"
comprobar "404 de un usuario inexistente: status 404" 404 "$(estado_del_cuerpo -H "Authorization: Bearer $ADMIN" "$BASE/usuarios/999999999")"
comprobar "401 del login"                     application/problem+json "$(tipo -H "Content-Type: application/json" \
                                                     -d '{"email":"nadie@mediconecta.com","contrasena":"mal"}' "$BASE/usuarios/login")"
# AutenticacionJwt (SCRUM-103/SCRUM-145): sin X-Requested-With se pide Bearer;
# con el encabezado del SPA, no (si no, el navegador muestra su popup).
comprobar "401 de curl pide Bearer"           si "$(curl -s -D - -o /dev/null "$BASE/turnos/mios" | grep -qi '^WWW-Authenticate: Bearer' && echo si || echo no)"
comprobar "401 del SPA no pide Bearer"        si "$(curl -s -D - -o /dev/null -H 'X-Requested-With: XMLHttpRequest' "$BASE/turnos/mios" | grep -qi '^WWW-Authenticate' && echo no || echo si)"

echo
echo "JWT: tokens invalidos (SCRUM-145)"
# base64url sin relleno: lo mismo que arma TokenJwt, a mano, para forjar
# tokens de prueba sin depender de ninguna libreria en el script.
b64url() { printf '%s' "$1" | base64 | tr '+/' '-_' | tr -d '=\n'; }

# Firma alterada: un token real (el del paciente), con el primer caracter de
# la firma cambiado. Cambia cualquier firma valida con certeza.
firma_alterada() { # token
  local cabeza="${1%.*}" firma="${1##*.}" primero
  primero="${firma:0:1}"
  if [ "$primero" = "X" ]; then printf '%s.Y%s' "$cabeza" "${firma:1}"
  else printf '%s.X%s' "$cabeza" "${firma:1}"
  fi
}
TOKEN_ALTERADO=$(firma_alterada "$PACI")
comprobar "firma alterada: 401"                      401 "$(codigo -H "Authorization: Bearer $TOKEN_ALTERADO" "$BASE/turnos/mios")"
comprobar "firma alterada: problem+json"             application/problem+json "$(tipo -H "Authorization: Bearer $TOKEN_ALTERADO" "$BASE/turnos/mios")"

# alg=none: header y payload propios, sin terceras parte (sin firma, a proposito).
HEADER_NONE=$(b64url '{"alg":"none","typ":"JWT"}')
PAYLOAD_NONE=$(b64url '{"sub":"paciente@mediconecta.com","groups":["PACIENTE"],"iss":"mediconecta","exp":9999999999}')
TOKEN_ALG_NONE="$HEADER_NONE.$PAYLOAD_NONE."
comprobar "alg=none: 401"                            401 "$(codigo -H "Authorization: Bearer $TOKEN_ALG_NONE" "$BASE/turnos/mios")"
comprobar "alg=none: problem+json"                   application/problem+json "$(tipo -H "Authorization: Bearer $TOKEN_ALG_NONE" "$BASE/turnos/mios")"

# Mal formado: ni tiene forma de JWT.
comprobar "token mal formado: 401"                   401 "$(codigo -H "Authorization: Bearer esto-no-es-un-jwt" "$BASE/turnos/mios")"
comprobar "token mal formado: problem+json"          application/problem+json "$(tipo -H "Authorization: Bearer esto-no-es-un-jwt" "$BASE/turnos/mios")"

# Sin token: el mismo caso que "401 del contenedor" mas arriba, repetido aca
# para tener las variantes invalidas juntas.
comprobar "sin token: 401"                           401 "$(codigo "$BASE/turnos/mios")"
comprobar "sin token: problem+json"                  application/problem+json "$(tipo "$BASE/turnos/mios")"

# Token valido sin el rol requerido: lo decide @RolesAllowed/web.xml con el
# grupo que publico AutenticacionJwt, no el mecanismo. Mismo caso que
# "paciente NO lista usuarios", repetido aca junto a los demas de esta tarjeta.
comprobar "token valido sin el rol requerido: 403"   403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/usuarios")"

# Vencido, con firma valida: hace falta la MISMA clave que usa el servidor
# para firmarlo, asi que sin ella no se puede forjar (a proposito: si se
# pudiera, cualquiera podria firmar tokens). Se salta, sin fallar, si
# MEDICONECTA_JWT_SECRETO no esta en el entorno de quien corre el script.
if [ -n "${MEDICONECTA_JWT_SECRETO:-}" ] && command -v openssl >/dev/null 2>&1; then
  HEADER_HS256=$(b64url '{"alg":"HS256","typ":"JWT"}')
  PAYLOAD_VENCIDO=$(b64url '{"sub":"paciente@mediconecta.com","groups":["PACIENTE"],"iss":"mediconecta","iat":1,"exp":2}')
  FIRMA_VENCIDO=$(printf '%s' "$HEADER_HS256.$PAYLOAD_VENCIDO" \
    | openssl dgst -sha256 -hmac "$MEDICONECTA_JWT_SECRETO" -binary \
    | base64 | tr '+/' '-_' | tr -d '=\n')
  TOKEN_VENCIDO="$HEADER_HS256.$PAYLOAD_VENCIDO.$FIRMA_VENCIDO"
  comprobar "vencido (firma valida): 401"              401 "$(codigo -H "Authorization: Bearer $TOKEN_VENCIDO" "$BASE/turnos/mios")"
  comprobar "vencido: problem+json"                    application/problem+json "$(tipo -H "Authorization: Bearer $TOKEN_VENCIDO" "$BASE/turnos/mios")"
else
  echo "  SALTEADO  vencido con firma valida: MEDICONECTA_JWT_SECRETO no esta en el entorno de este script (o falta openssl)"
fi

echo
echo "Rutas del frontend (SCRUM-134)"
# Las pantallas se sirven con index.html y 200 (filtro RutasDelFrontend); la
# API y los archivos que no existen siguen respondiendo 404.
APP="${BASE%/api}"
comprobar "recargar una pantalla da 200"      200 "$(codigo "$APP/home")"
comprobar "el panel del administrador da 200" 200 "$(codigo "$APP/admin")"
comprobar "un archivo inexistente sigue en 404" 404 "$(codigo "$APP/assets/no-existe.js")"
# Con credenciales: asi el 404 lo da JAX-RS y no depende de que la ruta quede
# fuera de los security-constraint (las protegidas responden 401 sin credencial).
comprobar "una ruta de la API inexistente, 404" 404 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/no-existe")"
comprobar "ese 404 es Problem Details, no el index.html" application/problem+json "$(tipo -H "Authorization: Bearer $ADMIN" "$BASE/no-existe")"


echo
echo "Consulta de usuario por id (SCRUM-102)"
# Los ids dependen de la base de cada uno: se piden al listado del administrador.
LISTA=$(curl -s -H "Authorization: Bearer $ADMIN" "$BASE/usuarios")
id_de() { printf '%s' "$LISTA" | grep -o "\"email\":\"$1\",\"id\":[0-9]*" | grep -o '[0-9]*$'; }
ID_ADMIN=$(id_de "$ADMIN_EMAIL")
ID_PACI=$(id_de "$PACI_EMAIL")
comprobar "se resolvieron los ids de admin y paciente" "si" "$([ -n "$ID_ADMIN" ] && [ -n "$ID_PACI" ] && echo si || echo no)"
comprobar "anonimo NO consulta un usuario"            401 "$(codigo "$BASE/usuarios/$ID_PACI")"
comprobar "login del paciente con clave incorrecta"   401 "$(codigo -H "Content-Type: application/json" \
                                                             -d "{\"email\":\"$PACI_EMAIL\",\"contrasena\":\"mal\"}" "$BASE/usuarios/login")"
comprobar "paciente consulta su propio usuario"       200 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/usuarios/$ID_PACI")"
comprobar "paciente NO consulta a otro usuario"       403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/usuarios/$ID_ADMIN")"
comprobar "profesional NO consulta a un paciente"     403 "$(codigo -H "Authorization: Bearer $PROF" "$BASE/usuarios/$ID_PACI")"
comprobar "admin consulta a cualquier usuario"        200 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/usuarios/$ID_PACI")"
comprobar "admin con un id inexistente"               404 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/usuarios/999999999")"
comprobar "paciente con id inexistente tambien 403"   403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/usuarios/999999999")"
comprobar "profesionales sigue siendo publico"        200 "$(codigo "$BASE/usuarios/profesionales")"
# SCRUM-144: filtro por especialidad y sugerencia por IA. Con o sin
# ANTHROPIC_API_KEY la respuesta tiene que ser una especialidad de la lista.
comprobar "profesionales con especialidad desconocida" 400 "$(codigo "$BASE/usuarios/profesionales?especialidad=NINGUNA")"
IA_JSON=(-H "Content-Type: application/json" -d '{"sintomas":"tengo palpitaciones"}')
comprobar "paciente recibe una especialidad de la lista" "si" "$(curl -s -H "Authorization: Bearer $PACI" "${IA_JSON[@]}" "$BASE/ia/especialidad" \
  | grep -Eq '"especialidad":"(CLINICA_MEDICA|CARDIOLOGIA|DERMATOLOGIA|GASTROENTEROLOGIA|GINECOLOGIA|NEUROLOGIA|OFTALMOLOGIA|OTORRINOLARINGOLOGIA|PEDIATRIA|PSIQUIATRIA|TRAUMATOLOGIA)"' && echo si || echo no)"
comprobar "IA con sintomas vacios"                    400 "$(codigo -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d '{"sintomas":"  "}' "$BASE/ia/especialidad")"
comprobar "profesional NO consulta a la IA"           403 "$(codigo -H "Authorization: Bearer $PROF" "${IA_JSON[@]}" "$BASE/ia/especialidad")"
comprobar "anonimo NO consulta a la IA"               401 "$(codigo "${IA_JSON[@]}" "$BASE/ia/especialidad")"
comprobar "el login sigue siendo publico"             200 "$(codigo -H "Content-Type: application/json" \
                                                             -d "{\"email\":\"$PACI_EMAIL\",\"contrasena\":\"$PACI_PASSWORD\"}" \
                                                             "$BASE/usuarios/login")"
# SCRUM-132: el email no distingue mayusculas en el login.
PACI_MAYUS="$(printf '%s' "$PACI_EMAIL" | tr '[:lower:]' '[:upper:]')"
comprobar "login con el email en mayusculas"          200 "$(codigo -H "Content-Type: application/json" \
                                                             -d "{\"email\":\"$PACI_MAYUS\",\"contrasena\":\"$PACI_PASSWORD\"}" \
                                                             "$BASE/usuarios/login")"
comprobar "el registro sigue siendo publico"         201 "$(codigo -H "Content-Type: application/json" \
                                                             -d "{\"nombre\":\"Registro publico\",\"email\":\"smoke-reg-$(date +%s)@mediconecta.com\",\"rol\":\"PACIENTE\",\"contrasena\":\"cambiar123\"}" \
                                                             "$BASE/usuarios")"
# SCRUM-127: 5 fallos seguidos bloquean el email 15 minutos. Se usa un email
# inventado: se bloquea igual que uno real, asi el 429 no delata cuentas.
BLOQ="smoke-bloqueo-$(date +%s)@mediconecta.com"
for i in 1 2 3 4 5; do
  codigo -H "Content-Type: application/json" -d "{\"email\":\"$BLOQ\",\"contrasena\":\"mal\"}" "$BASE/usuarios/login" > /dev/null
done
comprobar "tras 5 fallos el login responde 429"       429 "$(codigo -H "Content-Type: application/json" \
                                                             -d "{\"email\":\"$BLOQ\",\"contrasena\":\"mal\"}" \
                                                             "$BASE/usuarios/login")"

echo
echo "Turnos"
NUEVO=$(curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
        -d '{"fechaHora":"2027-01-15T10:00:00"}' "$BASE/turnos/disponibilidad")
ID=$(printf '%s' "$NUEVO" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
# El id del profesional sale de la franja que abrio, no de suponer el de la semilla.
ID_PROF=$(printf '%s' "$NUEVO" | sed -n 's/.*"profesionalId":\([0-9]*\).*/\1/p')
comprobar "profesional abre disponibilidad"   "si" "$([ -n "$ID" ] && [ -n "$ID_PROF" ] && echo si || echo no)"
comprobar "sin modalidad la franja es PRESENCIAL" "si" "$(printf '%s' "$NUEVO" | grep -q '"modalidad":"PRESENCIAL"' && echo si || echo no)"
TELE=$(curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
       -d '{"fechaHora":"2027-01-15T12:00:00","modalidad":"TELEMEDICINA"}' "$BASE/turnos/disponibilidad")
comprobar "abre una franja de telemedicina"   "si" "$(printf '%s' "$TELE" | grep -q '"modalidad":"TELEMEDICINA"' && echo si || echo no)"
comprobar "telemedicina con consultorio"      400 "$(codigo -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
                                                     -d '{"fechaHora":"2027-01-15T13:00:00","modalidad":"TELEMEDICINA","consultorio":"3"}' \
                                                     "$BASE/turnos/disponibilidad")"
comprobar "modalidad desconocida"             400 "$(codigo -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
                                                     -d '{"fechaHora":"2027-01-15T14:00:00","modalidad":"DOMICILIO"}' \
                                                     "$BASE/turnos/disponibilidad")"
comprobar "paciente NO abre disponibilidad"   403 "$(codigo -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" \
                                                     -d '{"fechaHora":"2027-01-15T11:00:00"}' "$BASE/turnos/disponibilidad")"
# SCRUM-132: JSON-B ya no convierte tipos en silencio (1.5 era 1, 123 era "123").
comprobar "turnoId con decimales"             400 "$(codigo -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" \
                                                     -d '{"turnoId":1.5}' "$BASE/turnos")"
comprobar "turnoId fuera de rango"            400 "$(codigo -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" \
                                                     -d '{"turnoId":99999999999999999999}' "$BASE/turnos")"
comprobar "token de pago numerico"            400 "$(codigo -H "Authorization: Bearer $PACI" -X PUT -H "Content-Type: application/json" \
                                                     -d '{"tokenMedioDePago":123}' "$BASE/turnos/999999999/confirmar")"

# Un hold vigente por paciente (SCRUM-132): la teleconsulta se reserva y se
# suelta antes de reservar $ID.
ID_TELE=$(printf '%s' "$TELE" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
RESERVA_TELE=$(curl -s -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$ID_TELE}" "$BASE/turnos")
comprobar "telemedicina se cotiza como teleconsulta" "si" "$(printf '%s' "$RESERVA_TELE" | grep -q '"copago":4500.00' && echo si || echo no)"
comprobar "cancelar libera el turno de telemedicina" 200 "$(codigo -H "Authorization: Bearer $PACI" -X PUT "$BASE/turnos/$ID_TELE/cancelar")"
RESERVA=$(curl -s -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$ID}" "$BASE/turnos")
comprobar "reservar deja el turno EN_HOLD"    "si" "$(printf '%s' "$RESERVA" | grep -q EN_HOLD && echo si || echo no)"
comprobar "la respuesta NO filtra el hash"    "si" "$(printf '%s' "$RESERVA" | grep -q contrasena && echo no || echo si)"
# El paciente semilla es afiliado al plan medio (70%): una CONSULTA de 20000 le deja 6000.
comprobar "la reserva calcula el copago del 70%"  "si" "$(printf '%s' "$RESERVA" | grep -q '"copago":6000.00' && echo si || echo no)"
comprobar "la reserva guarda la autorizacion"     "si" "$(printf '%s' "$RESERVA" | grep -q '"numeroAutorizacion":"AUT-OS-2002-CONSULTA"' && echo si || echo no)"
comprobar "un segundo hold del paciente: 409"     409 "$(codigo -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$ID_TELE}" "$BASE/turnos")"
comprobar "otro usuario NO confirma el hold"  403 "$(codigo -H "Authorization: Bearer $PROF" -X PUT "${PAGO[@]}" "$BASE/turnos/$ID/confirmar")"
# Copago rechazado: la transaccion de confirmarTurno se revierte entera.
comprobar "copago con tarjeta rechazada"      409 "$(codigo -H "Authorization: Bearer $PACI" -X PUT -H "Content-Type: application/json" \
                                                     -d '{"tokenMedioDePago":"rechazar_demo"}' "$BASE/turnos/$ID/confirmar")"
comprobar "el rechazo deja el turno EN_HOLD"  "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios" | tr '{' '\n' | grep "\"id\":$ID[,}]" | grep -q EN_HOLD && echo si || echo no)"
comprobar "el paciente confirma el suyo"      200 "$(codigo -H "Authorization: Bearer $PACI" -X PUT "${PAGO[@]}" "$BASE/turnos/$ID/confirmar")"
comprobar "anonimo NO ve notificaciones"      401 "$(codigo "$BASE/notificaciones/mias")"
comprobar "profesional NO ve notificaciones"  403 "$(codigo -H "Authorization: Bearer $PROF" "$BASE/notificaciones/mias")"
# La notificacion la crea un consumidor JMS: llega un instante despues de confirmar.
NOTIFICADO=no
for i in 1 2 3 4 5; do
  if curl -s -H "Authorization: Bearer $PACI" "$BASE/notificaciones/mias" | grep -q "\"turnoId\":$ID[,}]"; then
    NOTIFICADO=si
    break
  fi
  sleep 1
done
comprobar "el paciente ve la notificacion del turno" "si" "$NOTIFICADO"

echo
echo "Pagos (copago de la confirmacion)"
PAGOS=$(curl -s -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=$ID")
comprobar "el copago quedo APROBADO"          "si" "$(printf '%s' "$PAGOS" | grep -q '"estado":"APROBADO"' && echo si || echo no)"
comprobar "el copago cobrado es de 6000"      "si" "$(printf '%s' "$PAGOS" | grep -q '"monto":6000.00' && echo si || echo no)"
comprobar "el intento rechazado quedo registrado" "si" "$(printf '%s' "$PAGOS" | grep -q '"estado":"RECHAZADO"' && echo si || echo no)"
comprobar "pagos sin credenciales"            401 "$(codigo "$BASE/pagos?turnoId=$ID")"
# SCRUM-132: devolver el copago de un turno que sigue confirmado lo dejaba sin pago.
ID_PAGO=$(printf '%s' "$PAGOS" | tr '{' '\n' | grep '"estado":"APROBADO"' | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
comprobar "admin NO reembolsa un turno confirmado" 409 "$(codigo -H "Authorization: Bearer $ADMIN" -X PUT "$BASE/pagos/$ID_PAGO/reembolso")"
comprobar "ese 409 es Problem Details"             application/problem+json "$(tipo -H "Authorization: Bearer $ADMIN" -X PUT "$BASE/pagos/$ID_PAGO/reembolso")"
comprobar "ese 409 trae status 409"                409 "$(estado_del_cuerpo -H "Authorization: Bearer $ADMIN" -X PUT "$BASE/pagos/$ID_PAGO/reembolso")"

echo
echo "Mis turnos (resueltos desde el usuario autenticado)"
FECHA_ID=$(printf '%s' "$NUEVO" | sed -n 's/.*"fechaHora":"\([0-9-]*\)T.*/\1/p')
comprobar "mis turnos sin credenciales"       401 "$(codigo "$BASE/turnos/mios")"
comprobar "mis turnos como ADMINISTRADOR"     403 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/turnos/mios")"
comprobar "el paciente ve su turno"           "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios" | grep -q "\"id\":$ID[,}]" && echo si || echo no)"
comprobar "el profesional lo ve en su agenda" "si" "$(curl -s -H "Authorization: Bearer $PROF" "$BASE/turnos/mios?fecha=$FECHA_ID" | grep -q "\"id\":$ID[,}]" && echo si || echo no)"
comprobar "fecha mal formada"                 400 "$(codigo -H "Authorization: Bearer $PROF" "$BASE/turnos/mios?fecha=15-01-2027")"
OTRO_PACI_EMAIL="smoke-$(date +%s)@mediconecta.com"; OTRO_PACI_PASSWORD="cambiar123"
curl -s -o /dev/null -H "Content-Type: application/json" \
     -d "{\"nombre\":\"Otro paciente\",\"email\":\"$OTRO_PACI_EMAIL\",\"rol\":\"PACIENTE\",\"contrasena\":\"$OTRO_PACI_PASSWORD\"}" \
     "$BASE/usuarios"
OTRO_PACI=$(token_de "$OTRO_PACI_EMAIL" "$OTRO_PACI_PASSWORD")
comprobar "otro paciente NO ve ese turno"     "si" "$(curl -s -H "Authorization: Bearer $OTRO_PACI" "$BASE/turnos/mios" | grep -q "\"id\":$ID[,}]" && echo no || echo si)"

echo
echo "Pagos (SCRUM-127: el mismo 403 para un id inexistente que para uno ajeno)"
comprobar "paciente con un pago inexistente da 403"  403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/pagos/999999999")"
comprobar "paciente con un turno inexistente da 403" 403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=999999999")"
comprobar "admin con un pago inexistente da 404"     404 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/pagos/999999999")"
# SCRUM-132: el reembolso de un pago inexistente era 400; ahora 404, como el GET.
comprobar "admin reembolsa un pago inexistente: 404" 404 "$(codigo -H "Authorization: Bearer $ADMIN" -X PUT "$BASE/pagos/999999999/reembolso")"

echo
echo "Afiliaciones a la obra social (ServicioDeObrasSociales)"
# Se registran los mismos datos del seed (plan medio): el copago del 70% que
# verifica el bloque de turnos no cambia.
AFILIACION=(-H "Content-Type: application/json" -d "{\"pacienteId\":$ID_PACI,\"dni\":\"30333444\",\"numeroAfiliado\":\"OS-2002\"}")
comprobar "admin registra una afiliacion"     200 "$(codigo -H "Authorization: Bearer $ADMIN" "${AFILIACION[@]}" "$BASE/afiliaciones")"
comprobar "paciente NO registra afiliaciones" 403 "$(codigo -H "Authorization: Bearer $PACI" "${AFILIACION[@]}" "$BASE/afiliaciones")"
comprobar "anonimo NO ve una afiliacion"      401 "$(codigo "$BASE/afiliaciones/mia")"
comprobar "el paciente ve su afiliacion"      "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/afiliaciones/mia" | grep -q '"numeroAfiliado":"OS-2002"' && echo si || echo no)"
comprobar "un paciente sin obra social da 404" 404 "$(codigo -H "Authorization: Bearer $OTRO_PACI" "$BASE/afiliaciones/mia")"

echo
echo "Telemedicina (proveedor de video simulado y componente)"
SALA=$(curl -s -H "Content-Type: application/json" -d '{"reference":"smoke"}' "$BASE/externo/salas")
comprobar "el proveedor simulado crea una sala" "si" "$(printf '%s' "$SALA" | grep -q '"guestUrl":"http' && printf '%s' "$SALA" | grep -q '"hostUrl":"http' && echo si || echo no)"
comprobar "el proveedor simulado caido"       503 "$(codigo -H "Content-Type: application/json" -d '{"reference":"caer"}' "$BASE/externo/salas")"
# Franja propia: la de $TELE la reserva y la cancela el bloque de turnos, y un
# turno CANCELADO no se puede volver a reservar.
SALA_TELE=$(curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
            -d '{"fechaHora":"2027-01-15T15:00:00","modalidad":"TELEMEDICINA"}' \
            "$BASE/turnos/disponibilidad")
IDT=$(printf '%s' "$SALA_TELE" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
curl -s -o /dev/null -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$IDT}" "$BASE/turnos"
comprobar "sin sesion todavia"                404 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/$IDT")"
SESION=$(curl -s -H "Authorization: Bearer $PACI" -X POST "$BASE/telemedicina/turno/$IDT")
comprobar "el paciente crea la sesion"        "si" "$(printf '%s' "$SESION" | grep -q '"rol":"PACIENTE"' && echo si || echo no)"
ENLACE_PROF=$(curl -s -H "Authorization: Bearer $PROF" "$BASE/telemedicina/turno/$IDT")
comprobar "crear de nuevo devuelve la misma (200)" 200 "$(codigo -H "Authorization: Bearer $PROF" -X POST "$BASE/telemedicina/turno/$IDT")"
comprobar "el profesional ve su enlace"       "si" "$(printf '%s' "$ENLACE_PROF" | grep -q '"rol":"PROFESIONAL"' && echo si || echo no)"
comprobar "cada uno recibe un enlace distinto" "si" "$([ "$(printf '%s' "$SESION" | sed -n 's/.*"enlace":"\([^"]*\)".*/\1/p')" != "$(printf '%s' "$ENLACE_PROF" | sed -n 's/.*"enlace":"\([^"]*\)".*/\1/p')" ] && echo si || echo no)"
comprobar "sin credenciales NO ve la sala"    401 "$(codigo "$BASE/telemedicina/turno/$IDT")"
comprobar "un turno inexistente da 403"       403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/999999999")"
comprobar "el administrador NO ve la sala"    403 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/telemedicina/turno/$IDT")"
AJENO_EMAIL="smoke-tele-$(date +%s)@mediconecta.com"; AJENO_PASSWORD="cambiar123"
curl -s -o /dev/null -H "Content-Type: application/json" \
     -d "{\"nombre\":\"Paciente ajeno\",\"email\":\"$AJENO_EMAIL\",\"rol\":\"PACIENTE\",\"contrasena\":\"$AJENO_PASSWORD\"}" \
     "$BASE/usuarios"
AJENO=$(token_de "$AJENO_EMAIL" "$AJENO_PASSWORD")
comprobar "un paciente ajeno NO ve la sala"   403 "$(codigo -H "Authorization: Bearer $AJENO" "$BASE/telemedicina/turno/$IDT")"
comprobar "un turno presencial no lleva sala" 409 "$(codigo -H "Authorization: Bearer $PROF" -X POST "$BASE/telemedicina/turno/$ID")"
# SCRUM-95: confirmar crea la sala sola; confirmar un presencial no crea nada.
CONF_TELE=$(curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
            -d '{"fechaHora":"2027-01-15T16:00:00","modalidad":"TELEMEDICINA"}' \
            "$BASE/turnos/disponibilidad")
IDC=$(printf '%s' "$CONF_TELE" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
# Un hold vigente por paciente: se suelta el de $IDT antes de reservar $IDC.
comprobar "soltar el hold de la sala anterior" 200 "$(codigo -H "Authorization: Bearer $PACI" -X PUT "$BASE/turnos/$IDT/cancelar")"
curl -s -o /dev/null -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$IDC}" "$BASE/turnos"
comprobar "reservar NO crea la sala"          404 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/$IDC")"
comprobar "confirmar telemedicina"            200 "$(codigo -H "Authorization: Bearer $PACI" -X PUT "${PAGO[@]}" "$BASE/turnos/$IDC/confirmar")"
comprobar "al confirmar el paciente tiene enlace" "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/$IDC" | grep -q '"rol":"PACIENTE"' && echo si || echo no)"
comprobar "al confirmar el profesional tiene enlace" "si" "$(curl -s -H "Authorization: Bearer $PROF" "$BASE/telemedicina/turno/$IDC" | grep -q '"rol":"PROFESIONAL"' && echo si || echo no)"
comprobar "confirmar un presencial no crea sala" 404 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/$ID")"

echo
echo "Mensajeria asincronica (topico TurnoConfirmado: notificacion y reclamo)"
# NotificacionMDB y el MDB de facturacion consumen el mensaje despues del commit.
comprobar "el paciente recibe la notificacion"  "si" "$(sondear "$PACI" /notificaciones/mias "quedo confirmado.*\"turnoId\":$ID[,}]")"
comprobar "la teleconsulta tambien notifica"    "si" "$(sondear "$PACI" /notificaciones/mias "quedo confirmado.*\"turnoId\":$IDC[,}]")"
comprobar "notificaciones sin credenciales"     401 "$(codigo "$BASE/notificaciones/mias")"
comprobar "el profesional NO ve notificaciones" 403 "$(codigo -H "Authorization: Bearer $PROF" "$BASE/notificaciones/mias")"
comprobar "el administrador NO ve notificaciones" 403 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/notificaciones/mias")"
comprobar "el reclamo a la obra social se envia" "si" "$(sondear "$ADMIN" /reclamos "\"estado\":\"ENVIADO\".*\"turnoId\":$ID[,}]")"
comprobar "el paciente NO lista reclamos"       403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/reclamos")"
comprobar "reclamos sin credenciales"           401 "$(codigo "$BASE/reclamos")"

echo
echo "Falla de la pasarela de pago (la confirmacion se revierte entera)"
FALLA=$(curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
        -d '{"fechaHora":"2027-01-17T10:00:00"}' "$BASE/turnos/disponibilidad")
IDF=$(printf '%s' "$FALLA" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
curl -s -o /dev/null -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$IDF}" "$BASE/turnos"
comprobar "pasarela caida: 502"                 502 "$(confirmar_con "$PACI" "$IDF" caer_demo)"
comprobar "la falla deja el turno EN_HOLD"      "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios" | tr '{' '\n' | grep "\"id\":$IDF[,}]" | grep -q EN_HOLD && echo si || echo no)"
PAGOS_F=$(curl -s -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=$IDF")
comprobar "queda el intento PENDIENTE"          "si" "$(printf '%s' "$PAGOS_F" | grep -q '"estado":"PENDIENTE"' && echo si || echo no)"
comprobar "y no se cobro nada (ningun APROBADO)" "si" "$(printf '%s' "$PAGOS_F" | grep -q '"estado":"APROBADO"' && echo no || echo si)"
comprobar "copago sin medio de pago: 400"       400 "$(codigo -H "Authorization: Bearer $PACI" -X PUT -H "Content-Type: application/json" -d '{}' "$BASE/turnos/$IDF/confirmar")"
comprobar "al volver la pasarela se confirma"   200 "$(confirmar_con "$PACI" "$IDF" tok_visa_demo)"

echo
echo "Sistema legado de la obra social (SOAP)"
SOAP="${SOAP:-${BASE%/api}/legado/obrasocial}"

soap() { # operacion, dni, afiliado, prestacion
  curl -s -H "Content-Type: text/xml; charset=utf-8" -H "SOAPAction: \"\"" --data-binary @- "$SOAP" <<EOF
<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:os="http://legado.obrasocial.example/">
  <soapenv:Body><os:$1><dni>$2</dni><numeroAfiliado>$3</numeroAfiliado><codigoPrestacion>$4</codigoPrestacion></os:$1></soapenv:Body>
</soapenv:Envelope>
EOF
}
campo() { sed -n "s/.*<$1>\([^<]*\)<\/$1>.*/\1/p"; } # extrae el valor de un elemento

soapReclamo() { # dni, afiliado, numeroAutorizacion
  curl -s -H "Content-Type: text/xml; charset=utf-8" -H "SOAPAction: \"\"" --data-binary @- "$SOAP" <<EOF
<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:os="http://legado.obrasocial.example/">
  <soapenv:Body><os:presentarReclamo><dni>$1</dni><numeroAfiliado>$2</numeroAfiliado><numeroAutorizacion>$3</numeroAutorizacion></os:presentarReclamo></soapenv:Body>
</soapenv:Envelope>
EOF
}

comprobar "el WSDL se descarga"               200 "$(codigo "$SOAP?wsdl")"
comprobar "el WSDL publica validarCobertura"  "si" "$(curl -s "$SOAP?wsdl" | grep -q validarCobertura && echo si || echo no)"
# dni, afiliado, cobertura, copago de una CONSULTA (arancel 20000), autorizado
while read -r dni afiliado pct copago aut; do
  R=$(soap autorizarPrestacion "$dni" "$afiliado" CONSULTA)
  comprobar "afiliado $afiliado: cobertura/copago/autorizado" "$pct/$copago/$aut" \
    "$(printf '%s' "$R" | campo porcentajeCobertura)/$(printf '%s' "$R" | campo copago)/$(printf '%s' "$R" | campo autorizado)"
done <<'CASOS'
30111222 OS-1001 100 0.00 true
30333444 OS-2002 70 6000.00 true
30444555 OS-3003 40 12000.00 true
30555666 OS-4004 0 20000.00 false
CASOS
comprobar "afiliado inexistente da SOAP Fault" "si" \
  "$(soap validarCobertura 1 OS-9999 CONSULTA | grep -q 'Fault' && echo si || echo no)"
# Un pedido invalido es error del cliente: el Adapter lo distingue de una falla
# del legado (faultcode Server) por este codigo.
comprobar "ese Fault tiene codigo Client" "si" \
  "$(soap validarCobertura 1 OS-9999 CONSULTA | grep -Eq '<faultcode[^>]*>[^<]*Client</faultcode>' && echo si || echo no)"
# SCRUM-129: el fault esta declarado en el contrato y viaja con su detalle.
comprobar "el WSDL declara el fault PedidoInvalido" "si" \
  "$(curl -s "$SOAP?wsdl" | grep -q '<wsdl:fault message="tns:PedidoInvalidoException"' && echo si || echo no)"
comprobar "el Fault trae el detalle PedidoInvalido" "si" \
  "$(soap validarCobertura 1 OS-9999 CONSULTA | grep -q 'PedidoInvalido' && echo si || echo no)"
# presentarReclamo (SCRUM-97 T4): presenta una autorizacion ya emitida, no
# evalua cobertura de nuevo.
R=$(soapReclamo 30333444 OS-2002 AUT-OS-2002-CONSULTA)
comprobar "presentarReclamo reconoce arancel x porcentaje del plan" "14000.00" \
  "$(printf '%s' "$R" | campo montoReconocido)"
comprobar "autorizacion desconocida en presentarReclamo da SOAP Fault Client" "si" \
  "$(soapReclamo 30333444 OS-2002 AUT-FALSO | grep -Eq '<faultcode[^>]*>[^<]*Client</faultcode>' && echo si || echo no)"

echo
echo "Idempotency-Key y ETag (SCRUM-141)"
# Paciente propio: un hold vigente por paciente (SCRUM-132), y los demas
# bloques dejan holds y turnos del paciente semilla. Sin obra social: la
# reserva sale particular y el copago es el arancel entero.
IDEM_EMAIL="idem-$(date +%s)@mediconecta.com"
curl -s -o /dev/null -H "Content-Type: application/json" \
     -d "{\"nombre\":\"Paciente idempotencia\",\"email\":\"$IDEM_EMAIL\",\"rol\":\"PACIENTE\",\"contrasena\":\"cambiar123\"}" \
     "$BASE/usuarios"
IDEM_PACI=$(token_de "$IDEM_EMAIL" cambiar123)
comprobar "el paciente de idempotencia obtiene su token" "si" "$([ -n "$IDEM_PACI" ] && echo si || echo no)"
IDI=$(curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
      -d '{"fechaHora":"2027-01-20T10:00:00"}' "$BASE/turnos/disponibilidad" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
# -D -: encabezados y cuerpo juntos. La primera linea trae el estado, la ultima el cuerpo.
con_clave() { # metodo, clave, ruta, cuerpo, [If-Match]
  curl -s -D - -H "Authorization: Bearer $IDEM_PACI" -X "$1" -H "Content-Type: application/json" -H "Idempotency-Key: $2" \
       ${5:+-H "If-Match: $5"} -d "$4" "$BASE$3"
}
estado_de() { printf '%s' "$1" | head -1 | awk '{print $2}'; }
cuerpo_de() { printf '%s' "$1" | tail -1; }
etag_de() { printf '%s' "$1" | grep -i '^ETag:' | tr -d '\r' | cut -d' ' -f2; }

CLAVE_R="smoke-reserva-$(date +%s)"
R1=$(con_clave POST "$CLAVE_R" /turnos "{\"turnoId\":$IDI}")
R2=$(con_clave POST "$CLAVE_R" /turnos "{\"turnoId\":$IDI}")
comprobar "reservar con Idempotency-Key"              200 "$(estado_de "$R1")"
comprobar "reintento con la misma clave: 200"         200 "$(estado_de "$R2")"
comprobar "el reintento avisa Idempotent-Replayed"    "si" "$(printf '%s' "$R2" | grep -qi '^Idempotent-Replayed: true' && echo si || echo no)"
comprobar "y repite el mismo cuerpo"                  "si" "$([ "$(cuerpo_de "$R1")" = "$(cuerpo_de "$R2")" ] && echo si || echo no)"
comprobar "la misma clave con otro turno: 422"        422 "$(estado_de "$(con_clave POST "$CLAVE_R" /turnos '{"turnoId":999999999}')")"
ETAG_R=$(etag_de "$R1")
comprobar "la reserva devuelve un ETag"               "si" "$([ -n "$ETAG_R" ] && echo si || echo no)"
comprobar "GET del turno"                             200 "$(codigo -H "Authorization: Bearer $IDEM_PACI" "$BASE/turnos/$IDI")"
comprobar "If-None-Match con ese ETag: 304"           304 "$(codigo -H "Authorization: Bearer $IDEM_PACI" -H "If-None-Match: $ETAG_R" "$BASE/turnos/$IDI")"
comprobar "otro paciente NO lee el turno"             403 "$(codigo -H "Authorization: Bearer $PACI" "$BASE/turnos/$IDI")"
# Despues de reservar la version es al menos 1: "0" ya no es la vigente.
comprobar "confirmar con un If-Match viejo: 412"      412 "$(estado_de "$(con_clave PUT "smoke-412-$(date +%s)" "/turnos/$IDI/confirmar" '{"tokenMedioDePago":"tok_visa_demo"}' '"0"')")"
comprobar "el 412 deja el turno EN_HOLD"              "si" "$(curl -s -H "Authorization: Bearer $IDEM_PACI" "$BASE/turnos/$IDI" | grep -q EN_HOLD && echo si || echo no)"
CLAVE_C="smoke-confirmar-$(date +%s)"
C1=$(con_clave PUT "$CLAVE_C" "/turnos/$IDI/confirmar" '{"tokenMedioDePago":"tok_visa_demo"}' "$ETAG_R")
C2=$(con_clave PUT "$CLAVE_C" "/turnos/$IDI/confirmar" '{"tokenMedioDePago":"tok_visa_demo"}' "$ETAG_R")
comprobar "confirmar con el If-Match vigente: 200"    200 "$(estado_de "$C1")"
comprobar "reintento de la confirmacion: 200 repetida" "si" "$([ "$(estado_de "$C2")" = 200 ] && printf '%s' "$C2" | grep -qi '^Idempotent-Replayed: true' && echo si || echo no)"
comprobar "el copago se cobro una sola vez"           1 "$(curl -s -H "Authorization: Bearer $IDEM_PACI" "$BASE/pagos?turnoId=$IDI" | grep -o '"estado":"APROBADO"' | wc -l | tr -d ' ')"
comprobar "confirmar cambia el ETag"                  "si" "$([ -n "$(etag_de "$C1")" ] && [ "$(etag_de "$C1")" != "$ETAG_R" ] && echo si || echo no)"
comprobar "cancelar con el ETag de la reserva: 412"   412 "$(codigo -H "Authorization: Bearer $IDEM_PACI" -X PUT -H "If-Match: $ETAG_R" "$BASE/turnos/$IDI/cancelar")"
comprobar "el turno sigue CONFIRMADO"                 "si" "$(curl -s -H "Authorization: Bearer $IDEM_PACI" "$BASE/turnos/$IDI" | grep -q CONFIRMADO && echo si || echo no)"
# SCRUM-140: el endpoint del legado no resuelve DTD ni entidades externas (XXE).
# CXF las deshabilita por defecto (StaxUtils, salvo org.apache.cxf.stax.allowInsecureParser);
# aca se demuestra con un sobre hostil. El archivo canario tiene un texto unico: si el
# servidor resolviera la entidad, ese texto volveria en la respuesta.
echo
echo "Sistema legado: proteccion contra XXE (SCRUM-140)"
CANARIO_TXT="CANARIO-XXE-$(date +%s)-$$"
CANARIO_ARCHIVO="$(mktemp)"
printf '%s' "$CANARIO_TXT" > "$CANARIO_ARCHIVO"
# En Windows (Git Bash) file:/// necesita una ruta con letra de unidad, no /tmp/...
CANARIO_URI="file:///$(cygpath -m "$CANARIO_ARCHIVO" 2>/dev/null || printf '%s' "${CANARIO_ARCHIVO#/}")"

soapXxe() { # entidad (declaracion completa), valor de dni
  curl -s -w '\nHTTP=%{http_code}' -H "Content-Type: text/xml; charset=utf-8" -H "SOAPAction: \"\"" --data-binary @- "$SOAP" <<EOF
<?xml version="1.0"?>
<!DOCTYPE soapenv:Envelope [ $1 ]>
<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:os="http://legado.obrasocial.example/">
  <soapenv:Body><os:validarCobertura><dni>$2</dni><numeroAfiliado>OS-2002</numeroAfiliado><codigoPrestacion>CONSULTA</codigoPrestacion></os:validarCobertura></soapenv:Body>
</soapenv:Envelope>
EOF
}

XXE_ARCHIVO=$(soapXxe "<!ENTITY xxe SYSTEM \"$CANARIO_URI\">" '&xxe;')
comprobar "XXE con file:///: no se resuelve la entidad" "si" \
  "$(printf '%s' "$XXE_ARCHIVO" | grep -q "$CANARIO_TXT" && echo no || echo si)"
comprobar "XXE con file:///: la respuesta es un Fault" "si" \
  "$(printf '%s' "$XXE_ARCHIVO" | grep -q 'Fault' && echo si || echo no)"
comprobar "XXE con file:///: no es un 200" "si" \
  "$(printf '%s' "$XXE_ARCHIVO" | grep -q 'HTTP=200' && echo no || echo si)"
# Una URL: si se resolviera, el servidor haria un GET a este mismo servidor.
XXE_URL=$(soapXxe "<!ENTITY xxe SYSTEM \"${SOAP}?wsdl\">" '&xxe;')
comprobar "XXE con una URL: no se resuelve la entidad" "si" \
  "$(printf '%s' "$XXE_URL" | grep -q 'ObraSocialLegadoService' && echo no || echo si)"
comprobar "XXE con una URL: la respuesta es un Fault" "si" \
  "$(printf '%s' "$XXE_URL" | grep -q 'Fault' && echo si || echo no)"
# Ni siquiera una entidad interna: el DOCTYPE se rechaza entero.
XXE_INTERNA=$(soapXxe '<!ENTITY interna "30333444">' '&interna;')
comprobar "DOCTYPE con una entidad interna: Fault" "si" \
  "$(printf '%s' "$XXE_INTERNA" | grep -q 'Fault' && echo si || echo no)"
# Despues del ataque el legado sigue atendiendo pedidos normales.
comprobar "tras el XXE el legado responde normal" "true" \
  "$(soap autorizarPrestacion 30333444 OS-2002 CONSULTA | campo autorizado)"
rm -f "$CANARIO_ARCHIVO"

if [ "$RAPIDO" != "si" ]; then
  echo
  echo "Expiracion del hold (el contenedor libera el turno a los 5 minutos)"
  OTRO=$(curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
         -d '{"fechaHora":"2027-01-16T10:00:00"}' "$BASE/turnos/disponibilidad")
  ID2=$(printf '%s' "$OTRO" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
  curl -s -o /dev/null -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$ID2}" "$BASE/turnos"
  echo "  turno $ID2 retenido, esperando hasta 7 minutos..."

  # consultarDisponibilidad solo devuelve turnos DISPONIBLE: si el turno vuelve
  # a aparecer en ese listado, el contenedor libero el hold.
  liberado=no
  inicio=$(date +%s)
  for i in $(seq 1 28); do
    sleep 15
    if curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos?profesionalId=$ID_PROF" | grep -q "\"id\":$ID2[,}]"; then
      liberado=si
      echo "  liberado a los $(( $(date +%s) - inicio )) segundos"
      break
    fi
  done
  comprobar "el hold vencido libera el turno"  "si" "$liberado"
fi

if [ "$RESILIENCIA" = "si" ]; then
  echo
  echo "Resiliencia: legado de la obra social, proveedor de video y pasarela caidos"
  if [ -z "${JBOSS_CLI:-}" ] || [ ! -f "$JBOSS_CLI" ]; then
    echo "  --resiliencia necesita JBOSS_CLI con la ruta a jboss-cli.sh o jboss-cli.bat"
    exit 2
  fi
  PROP_LEGADO=mediconecta.obrasocial.url
  PROP_VIDEO=mediconecta.video.simular-caida
  # Un :add que no se aplico explica una comprobacion fallida, y un :remove que no
  # se aplico deja el servidor roto: cada falla de jboss-cli se informa.
  cli() {
    local salida
    # < /dev/null: si el script entero se corre por stdin (por ejemplo
    # `tr -d '\r' < deploy/smoke-test.sh | bash -s -- --resiliencia`), sin esto
    # jboss-cli.bat le consume parte del script a bash por su propia entrada.
    salida=$("$JBOSS_CLI" --connect "$@" < /dev/null 2>&1) && return 0
    echo "  ATENCION: jboss-cli fallo en $*: $(printf '%s' "$salida" | grep -m1 -E 'WFLY|[Ff]ailed' || printf '%s' "$salida" | tail -n 1)"
    return 1
  }
  activas() { # las propiedades de falla que siguen en el servidor, o "?" si no se pudo consultar
    local salida
    salida=$("$JBOSS_CLI" --connect ':read-children-names(child-type=system-property)' < /dev/null 2>&1) || { echo "?"; return; }
    printf '%s' "$salida" | grep -oE "\"($PROP_LEGADO|$PROP_VIDEO)\"" | tr -d '"'
  }
  # Las fallas son system properties del servidor: si el script se corta, quedarian
  # activas y ninguna reserva funcionaria. Se quitan siempre al salir, y se verifica.
  restaurar() {
    local p quedan
    for p in $(activas); do [ "$p" = "?" ] || cli "/system-property=$p:remove"; done
    quedan=$(activas)
    [ -z "$quedan" ] || echo "  ATENCION: siguen activas o no se pudo verificar ($quedan): quitarlas con jboss-cli /system-property=<nombre>:remove"
  }
  trap restaurar EXIT
  restaurar   # parte de un estado limpio, por si quedo algo de una corrida anterior

  abrir() { # fechaHora, modalidad -> id de la franja
    curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
         -d "{\"fechaHora\":\"$1\",\"modalidad\":\"$2\"}" "$BASE/turnos/disponibilidad" | sed -n 's/.*"id":\([0-9]*\).*/\1/p'
  }
  reservar() { codigo -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$1}" "$BASE/turnos"; }

  # 1. Legado caido (SCRUM-146, fallback): la reserva sigue con la cobertura
  #    pendiente de validacion y el copago provisorio igual al arancel (CONSULTA,
  #    20000.00). No se cobra ese copago provisorio: confirmar espera a que el
  #    legado vuelva y un proceso en segundo plano (cada 10 s) lo revalida.
  IDL=$(abrir 2027-01-18T10:00:00 PRESENCIAL)
  cli "/system-property=$PROP_LEGADO:add(value=\"http://127.0.0.1:1/x\")"
  RESERVA_L=$(curl -s -w '|%{http_code}' -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$IDL}" "$BASE/turnos")
  comprobar "legado caido: la reserva sigue (200)"     200 "${RESERVA_L##*|}"
  comprobar "queda EN_HOLD"                           "si" "$(printf '%s' "$RESERVA_L" | grep -q EN_HOLD && echo si || echo no)"
  comprobar "con la cobertura pendiente de validacion" "si" "$(printf '%s' "$RESERVA_L" | grep -q '"coberturaPendiente":true' && echo si || echo no)"
  comprobar "y el copago provisorio igual al arancel" "si" "$(printf '%s' "$RESERVA_L" | grep -q '"copago":20000.00' && echo si || echo no)"
  comprobar "sin numero de autorizacion"              "si" "$(printf '%s' "$RESERVA_L" | grep -q '"numeroAutorizacion":"AUT' && echo no || echo si)"
  comprobar "no se cobra a ciegas: confirmar da 503"   503 "$(confirmar_con "$PACI" "$IDL" tok_visa_demo)"
  comprobar "el turno sigue EN_HOLD"                  "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios" | tr '{' '\n' | grep "\"id\":$IDL[,}]" | grep -q EN_HOLD && echo si || echo no)"
  comprobar "y no se cobro nada"                       0 "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=$IDL" | grep -o '"estado":"APROBADO"' | wc -l | tr -d ' ')"
  cli "/system-property=$PROP_LEGADO:remove"
  echo "  esperando que el proceso en segundo plano revalide la cobertura (hasta 20 s)..."
  comprobar "legado de vuelta: se revalida el copago"  "si" "$(sondear "$PACI" /turnos/mios "\"coberturaPendiente\":false.*\"copago\":6000.00.*\"id\":$IDL[,}]" 40)"
  comprobar "ahora si se confirma y se cobra el real"  200 "$(confirmar_con "$PACI" "$IDL" tok_visa_demo)"
  comprobar "el paciente paga una sola vez"            1 "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=$IDL" | grep -o '"estado":"APROBADO"' | wc -l | tr -d ' ')"

  # 2. Reintentos de la cola: se reserva con el legado arriba, se rompe y se confirma.
  #    La confirmacion no depende del legado; el reclamo si, y se reintenta solo.
  IDR=$(abrir 2027-01-18T11:00:00 PRESENCIAL)
  reservar "$IDR" >/dev/null
  cli "/system-property=$PROP_LEGADO:add(value=\"http://127.0.0.1:1/x\")"
  T_CONFIRMAR=$(date +%s)
  comprobar "con el legado caido se confirma igual"    200 "$(confirmar_con "$PACI" "$IDR" tok_visa_demo)"
  comprobar "el reclamo reintenta (intentos >= 1)"    "si" "$(sondear "$ADMIN" /reclamos "\"intentos\":[1-9].*\"turnoId\":$IDR[,}]" 40)"
  # El quinto intento llega unos 30 s despues de confirmar (2, 4, 8 y 16 s) y deja
  # el reclamo EN_REVISION_MANUAL. Cada jboss-cli arranca una JVM: el :remove sale
  # ya, en paralelo con la comprobacion siguiente, y se informa cuanto tardo.
  cli "/system-property=$PROP_LEGADO:remove" &
  QUITAR=$!
  RECLAMO_R=$(curl -s -H "Authorization: Bearer $ADMIN" "$BASE/reclamos" | tr '{' '\n' | grep "\"turnoId\":$IDR[,}]")
  comprobar "y todavia no se envio"                   "si" "$([ -n "$RECLAMO_R" ] && ! printf '%s' "$RECLAMO_R" | grep -q ENVIADO && echo si || echo no)"
  wait "$QUITAR"
  echo "  legado restaurado a los $(( $(date +%s) - T_CONFIRMAR )) s de confirmar (si pasa de ~30 s, el quinto intento puede ganar)"
  echo "  esperando el siguiente reintento (hasta 40 s)..."
  comprobar "al volver el legado el reclamo se envia" "si" "$(sondear "$ADMIN" /reclamos "\"estado\":\"ENVIADO\".*\"turnoId\":$IDR[,}]" 80)"

  # 3. Proveedor de video caido (SCRUM-146, fallback): el turno se confirma sin
  #    sala y la sala se crea despues, con un reintento programado (cada 15 s).
  #    Antes la confirmacion fallaba entera (503) y habia que reembolsar el cobro.
  IDV=$(abrir 2027-01-18T12:00:00 TELEMEDICINA)
  reservar "$IDV" >/dev/null
  cli "/system-property=$PROP_VIDEO:add(value=true)"
  comprobar "video caido: confirmar sigue (200)"       200 "$(confirmar_con "$PACI" "$IDV" tok_visa_demo)"
  comprobar "el turno queda CONFIRMADO"               "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios" | tr '{' '\n' | grep "\"id\":$IDV[,}]" | grep -q CONFIRMADO && echo si || echo no)"
  comprobar "el copago se cobro y no se reembolso"     1 "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=$IDV" | grep -o '"estado":"APROBADO"' | wc -l | tr -d ' ')"
  SALA_V=$(curl -s -w '|%{http_code}' -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/$IDV")
  comprobar "la sala figura PENDIENTE (sin enlace)"    "si" "$(printf '%s' "$SALA_V" | grep -q '"estado":"PENDIENTE"' && ! printf '%s' "$SALA_V" | grep -q '"enlace":"http' && echo si || echo no)"
  cli "/system-property=$PROP_VIDEO:remove"
  echo "  esperando el reintento programado de la sala (hasta 30 s)..."
  comprobar "video de vuelta: se crea la sala"         "si" "$(for i in $(seq 1 60); do curl -s -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/$IDV" | grep -q '"estado":"CREADA"' && { echo si; exit; }; sleep 0.5; done; echo no)"
  comprobar "y trae el enlace del paciente"            "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/telemedicina/turno/$IDV" | grep -q '"enlace":"http' && echo si || echo no)"

  # 3b. XXE del lado del cliente (SCRUM-140): un legado hostil contesta con un
  #     DOCTYPE cuya entidad externa apunta a si mismo (deploy/LegadoHostil.java).
  #     Si el cliente CXF la resolviera, el legado vería el GET a /canario.
  #     Un cliente seguro rechaza la respuesta (la reserva falla) y /canario no
  #     se pide nunca.
  if command -v java >/dev/null 2>&1; then
    PUERTO_HOSTIL=18089
    LOG_HOSTIL="$(mktemp)"
    HOSTIL_JAVA="deploy/LegadoHostil.java"
    [ -f "$HOSTIL_JAVA" ] || HOSTIL_JAVA="$(dirname "$0")/LegadoHostil.java"
    java "$HOSTIL_JAVA" "$PUERTO_HOSTIL" "$(cygpath -m "$LOG_HOSTIL" 2>/dev/null || printf '%s' "$LOG_HOSTIL")" &
    PID_HOSTIL=$!
    for i in $(seq 1 30); do
      curl -s -o /dev/null -X POST "http://127.0.0.1:$PUERTO_HOSTIL/legado" && break
      sleep 0.5
    done
    : > "$LOG_HOSTIL"
    IDX=$(abrir 2027-01-18T14:00:00 PRESENCIAL)
    cli "/system-property=$PROP_LEGADO:add(value=\"http://127.0.0.1:$PUERTO_HOSTIL/legado\")"
    # CXF rechaza el DOCTYPE con un SoapFault local de codigo Client: el Adapter lo
    # traduce a 400 (no a 503). Lo que importa aca es que la reserva NO prospera.
    RESERVA_HOSTIL=$(reservar "$IDX")
    comprobar "legado hostil (DOCTYPE): la reserva falla (4xx/5xx)" "si" \
      "$([ "$RESERVA_HOSTIL" -ge 400 ] 2>/dev/null && echo si || echo no)"
    comprobar "el cliente SI llamo al legado hostil"        "si" "$(grep -q POST "$LOG_HOSTIL" && echo si || echo no)"
    comprobar "el cliente NO resolvio la entidad externa"   "si" "$(grep -q CANARIO "$LOG_HOSTIL" && echo no || echo si)"
    cli "/system-property=$PROP_LEGADO:remove"
    kill "$PID_HOSTIL" 2>/dev/null; wait "$PID_HOSTIL" 2>/dev/null
    rm -f "$LOG_HOSTIL"
    comprobar "legado de vuelta tras el XXE: la reserva funciona" 200 "$(reservar "$IDX")"
    comprobar "se suelta ese hold"                          200 "$(codigo -H "Authorization: Bearer $PACI" -X PUT "$BASE/turnos/$IDX/cancelar")"
  else
    echo "  (sin java en el PATH: se omite la prueba de XXE del cliente)"
  fi

  # 4. Circuit breaker de la pasarela (SCRUM-120), con los valores por defecto
  #    (mediconecta.pasarela.cb.umbral=3, cb.abiertoMs=10000): tras 3 fallas
  #    seguidas deja de llamarla y responde 502 al instante, el mismo contrato
  #    que la pasarela caida. Un token que aprueba tambien da 502: la prueba de
  #    que no se llamo a la pasarela.
  IDP=$(abrir 2027-01-18T13:00:00 PRESENCIAL)
  reservar "$IDP" >/dev/null
  for i in 1 2 3; do
    RESP_PAGO=$(curl -s -w '|%{http_code}' -H "Authorization: Bearer $PACI" -X PUT -H "Content-Type: application/json" \
                     -d '{"tokenMedioDePago":"caer_demo"}' "$BASE/turnos/$IDP/confirmar")
    comprobar "pasarela caida, intento $i: 502"        502 "${RESP_PAGO##*|}"
    [ "$i" = 1 ] && PRIMER_502="$RESP_PAGO"
  done
  # SCRUM-146, fallback: no se cobra a ciegas, pero el 502 dice que el turno sigue
  # reservado y que se puede reintentar (hasta cuando vence la reserva).
  comprobar "el 502 dice que el turno sigue reservado" "si" "$(printf '%s' "$PRIMER_502" | grep -q '"turnoReservado":true' && echo si || echo no)"
  comprobar "y que se puede reintentar"                "si" "$(printf '%s' "$PRIMER_502" | grep -q '"reintentar":true' && printf '%s' "$PRIMER_502" | grep -q '"reservaVenceEn"' && echo si || echo no)"
  comprobar "el turno sigue EN_HOLD"                   "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/turnos/mios" | tr '{' '\n' | grep "\"id\":$IDP[,}]" | grep -q EN_HOLD && echo si || echo no)"
  comprobar "circuito abierto: 502 sin llamarla"       502 "$(confirmar_con "$PACI" "$IDP" tok_visa_demo)"
  comprobar "y no se cobro nada"                       0 "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/pagos?turnoId=$IDP" | grep -o '"estado":"APROBADO"' | wc -l | tr -d ' ')"
  echo "  esperando que venza el tiempo de apertura del circuito (11 s)..."
  sleep 11
  comprobar "vencido, la llamada de prueba confirma"   200 "$(confirmar_con "$PACI" "$IDP" tok_visa_demo)"
  quedan=$(activas)
  comprobar "no queda ninguna falla en el servidor"   ninguna "${quedan:-ninguna}"
fi

if [ "$REINICIO" = "si" ]; then
  echo
  echo "Reinicio del servidor sin perder mensajes (SCRUM-136: suscripciones durables)"
  # Los dos MDB del topico TurnoConfirmado tienen suscripcion durable: lo que se
  # publica mientras no estan conectados queda en el journal de Artemis y se les
  # entrega al volver. Para que el mensaje seguro no se consuma antes del
  # reinicio, se corta la entrega de los dos MDB (stop-delivery) justo antes de
  # confirmar; con una suscripcion no durable eso solo ya perdia el mensaje.
  MDB=/deployment=mediconecta.war/subsystem=ejb3/message-driven-bean
  cli_r() {
    local salida
    # < /dev/null: mismo motivo que en cli() mas arriba.
    salida=$("$JBOSS_CLI" --connect "$@" < /dev/null 2>&1) && return 0
    echo "  ATENCION: jboss-cli fallo en $*: $(printf '%s' "$salida" | grep -m1 -E 'WFLY|[Ff]ailed' || printf '%s' "$salida" | tail -n 1)"
    return 1
  }
  cli_r "$MDB=NotificacionMDB:stop-delivery"
  cli_r "$MDB=TurnoConfirmadoFacturacionMDB:stop-delivery"

  NUEVO_R=$(curl -s -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
            -d '{"fechaHora":"2027-01-19T10:00:00"}' "$BASE/turnos/disponibilidad")
  IDK=$(printf '%s' "$NUEVO_R" | sed -n 's/.*"id":\([0-9]*\).*/\1/p')
  comprobar "se reserva el turno del reinicio"       200 "$(codigo -H "Authorization: Bearer $PACI" -H "Content-Type: application/json" -d "{\"turnoId\":$IDK}" "$BASE/turnos")"
  comprobar "se confirma con los consumidores cortados" 200 "$(confirmar_con "$PACI" "$IDK" tok_visa_demo)"
  sleep 3
  comprobar "todavia no hay notificacion"            "si" "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/notificaciones/mias" | grep -q "\"turnoId\":$IDK[,}]" && echo no || echo si)"
  comprobar "ni reclamo"                             "si" "$(curl -s -H "Authorization: Bearer $ADMIN" "$BASE/reclamos" | grep -q "\"turnoId\":$IDK[,}]" && echo no || echo si)"

  echo "  reiniciando WildFly (reload: se apaga y se vuelve a levantar el broker)..."
  cli_r ":reload"
  sleep 5
  volvio=no
  for i in $(seq 1 60); do
    if [ "$(codigo "$BASE/usuarios/profesionales")" = "200" ]; then volvio=si; break; fi
    sleep 2
  done
  comprobar "el servidor vuelve a responder"         "si" "$volvio"
  comprobar "la notificacion aparece tras el reinicio" "si" "$(sondear "$PACI" /notificaciones/mias "\"turnoId\":$IDK[,}]" 60)"
  comprobar "el reclamo aparece tras el reinicio"    "si" "$(sondear "$ADMIN" /reclamos "\"estado\":\"ENVIADO\".*\"turnoId\":$IDK[,}]" 60)"
  # La entrega es "al menos una vez": una sola notificacion por turno, aunque el
  # mensaje se reentregue (UNIQUE en notificaciones.turnoid).
  comprobar "y es una sola notificacion"             1 "$(curl -s -H "Authorization: Bearer $PACI" "$BASE/notificaciones/mias" | tr '{' '\n' | grep -c "\"turnoId\":$IDK[,}]")"
fi

echo
echo "-----------------------------------------------"
echo "  $ok correctas, $fallos fallidas"
[ "$fallos" -eq 0 ] || exit 1
