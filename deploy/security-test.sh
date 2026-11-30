#!/usr/bin/env bash
# Pruebas de seguridad de MediConecta (SCRUM-153).
#
# Corre contra un servidor ya desplegado. Igual que deploy/smoke-test.sh:
# OK/FALLA por caso y un resumen al final. Se puede correr varias veces sobre
# la misma base: los registros usan un sufijo de timestamp + pid, y los
# intentos de login fallidos de la seccion de inyeccion nunca usan las
# cuentas semilla (admin/profesional/paciente), para no acumular fallos
# contra ellas y bloquearlas con el limitador de intentos (SCRUM-127).
#
#   bash deploy/security-test.sh [--zap] [--zap-activo]
#
# --zap         Ademas de los casos de arriba, corre un baseline de OWASP ZAP
#               (pasivo, sin autenticar) contra la app con Docker (imagen
#               zaproxy/zap-stable) y verifica que el reporte no tenga alertas
#               High. Deja el reporte HTML y JSON en security/zap/.
# --zap-activo  Active scan AUTENTICADO: ZAP ataca de verdad (inyecta payloads)
#               sobre los endpoints del OpenAPI security/zap/openapi-mediconecta.yaml,
#               con el JWT de admin inyectado por cabecera. Verifica 0 alertas
#               High. Ataca endpoints protegidos, asi que ensucia la base y
#               puede disparar el limitador o el circuit breaker: correrlo
#               contra un entorno descartable (docker compose up), nunca prod.
#
# Ambos necesitan Docker Desktop corriendo; el objetivo se accede como
# host.docker.internal porque el contenedor no ve 127.0.0.1 ni localhost.
#
# Ningun token, contraseña ni hash se escribe en el repo: los temporales de
# este script se borran al terminar cada caso; el baseline no se autentica; y
# el active scan pone el token en un archivo de propiedades en un temp fuera
# del repo, borrado al salir, con el reporte activo ignorado por git.

set -u
BASE="${BASE:-http://127.0.0.1:8080/mediconecta/api}"
ADMIN_EMAIL="admin@mediconecta.com"; ADMIN_PASSWORD="${MEDICONECTA_ADMIN_PASSWORD:-cambiar123}"
PROF_EMAIL="profesional@mediconecta.com"; PROF_PASSWORD="${MEDICONECTA_PROFESIONAL_PASSWORD:-cambiar123}"
PACI_EMAIL="paciente@mediconecta.com"; PACI_PASSWORD="${MEDICONECTA_PACIENTE_PASSWORD:-cambiar123}"
# Un sufijo por corrida: permite ejecutar el script varias veces sobre la
# misma base sin un "Ya existe un usuario registrado con ese email" ni
# acumular intentos fallidos sobre el mismo email de un login inyectado.
SUFIJO="$(date +%s)-$$"

ZAP=no
ZAP_ACTIVO=no
for arg in "$@"; do
  case "$arg" in
    --zap) ZAP=si ;;
    --zap-activo) ZAP_ACTIVO=si ;;
    *) echo "Opcion desconocida: $arg (usar --zap o --zap-activo)"; exit 2 ;;
  esac
done

ok=0; fallos=0

comprobar() { # descripcion, esperado, obtenido
  if [ "$2" = "$3" ]; then
    printf "  OK    %-56s %s\n" "$1" "$3"; ok=$((ok+1))
  else
    printf "  FALLA %-56s esperaba %s, obtuvo %s\n" "$1" "$2" "$3"; fallos=$((fallos+1))
  fi
}

# Para un @QueryParam/@PathParam que no convierte: segun la version de
# RESTEasy el codigo exacto es 400 o 404 (nunca el mismo para los dos casos
# en todo el repo); lo que importa de verdad es que nunca sea un 500.
comprobarCodigoDeCliente() { # descripcion, codigo-obtenido
  case "$2" in
    400|404) printf "  OK    %-56s %s\n" "$1" "$2"; ok=$((ok+1)) ;;
    *)       printf "  FALLA %-56s esperaba 400 o 404, obtuvo %s\n" "$1" "$2"; fallos=$((fallos+1)) ;;
  esac
}

codigo() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
tipo() { curl -s -o /dev/null -w '%{content_type}' "$@" | cut -d';' -f1; }

# Substring literal, sin interpretar como regex: para verificar que un
# payload de XSS vuelve intacto, sin pelearse con sus propios caracteres
# especiales (<, >, (, ), etc.).
contieneLiteral() { printf '%s' "$1" | grep -qF "$2" && echo si || echo no; }
# Patrones fijos (alternancia con |), para los "nunca aparece esto".
contienePatron() { printf '%s' "$1" | grep -qE "$2" && echo si || echo no; }

# Percent-encoding puro en bash, sin depender de curl ni de la red: para
# meter un payload de inyeccion dentro de un segmento de path (/{id}).
urlencode() {
  local cadena="$1" salida="" i c
  for (( i=0; i<${#cadena}; i++ )); do
    c="${cadena:$i:1}"
    case "$c" in
      [a-zA-Z0-9.~_-]) salida+="$c" ;;
      *) salida+=$(printf '%%%02X' "'$c") ;;
    esac
  done
  printf '%s' "$salida"
}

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

LISTA=$(curl -s -H "Authorization: Bearer $ADMIN" "$BASE/usuarios")
id_de() { printf '%s' "$LISTA" | grep -o "\"email\":\"$1\",\"id\":[0-9]*" | grep -o '[0-9]*$'; }
ID_PACI=$(id_de "$PACI_EMAIL")

echo "MediConecta, pruebas de seguridad contra $BASE"

# ---------------------------------------------------------------------------
echo
echo "Inyeccion SQL/JPQL: query params, path ids y login (SCRUM-153)"
# ---------------------------------------------------------------------------
# No hay una sola consulta concatenada en todo el repo (los 11 DAO usan
# setParameter): lo que se prueba es que un payload no numerico en un
# @QueryParam o @PathParam tipado Long nunca llega al negocio. La conversion
# de tipo de JAX-RS falla antes (400 o 404, segun el caso y la version exacta
# de RESTEasy: lo que importa es que nunca sea un 500 con stack trace), y en
# el login el email/contraseña viajan como string literal a un SELECT
# parametrico.
#
# Un email dedicado por payload (con el sufijo de la corrida) para que los
# intentos fallidos de login nunca toquen las cuentas semilla.

for PAYLOAD in "' OR '1'='1" "'; DROP TABLE usuarios;--" "1 OR 1=1"; do
  # @QueryParam Long: la conversion de tipo falla antes de tocar el negocio.
  # El codigo exacto (400 o 404) depende de la version de RESTEasy; lo que
  # importa es que nunca sea un 500 con stack trace.
  CUERPO_QP=$(curl -s -G -H "Authorization: Bearer $PROF" --data-urlencode "profesionalId=$PAYLOAD" "$BASE/turnos")
  comprobarCodigoDeCliente "profesionalId=[payload]: 400 o 404" \
    "$(codigo -G -H "Authorization: Bearer $PROF" --data-urlencode "profesionalId=$PAYLOAD" "$BASE/turnos")"
  comprobar "profesionalId=[payload]: problem+json" application/problem+json "$(tipo -G -H "Authorization: Bearer $PROF" --data-urlencode "profesionalId=$PAYLOAD" "$BASE/turnos")"
  comprobar "profesionalId=[payload]: sin SQL/stack en el cuerpo" no \
    "$(contienePatron "$CUERPO_QP" 'org\.hibernate|org\.postgresql|SELECT .* FROM|Caused by:|\.java:[0-9]')"

  CUERPO_PAGOS=$(curl -s -G -H "Authorization: Bearer $PACI" --data-urlencode "turnoId=$PAYLOAD" "$BASE/pagos")
  comprobarCodigoDeCliente "pagos?turnoId=[payload]: 400 o 404" \
    "$(codigo -G -H "Authorization: Bearer $PACI" --data-urlencode "turnoId=$PAYLOAD" "$BASE/pagos")"
  comprobar "pagos?turnoId=[payload]: problem+json" application/problem+json "$(tipo -G -H "Authorization: Bearer $PACI" --data-urlencode "turnoId=$PAYLOAD" "$BASE/pagos")"
  comprobar "pagos?turnoId=[payload]: sin SQL/stack en el cuerpo" no \
    "$(contienePatron "$CUERPO_PAGOS" 'org\.hibernate|org\.postgresql|SELECT .* FROM|Caused by:|\.java:[0-9]')"

  # @PathParam Long: ese segmento de la URL no matchea /{id} con un Long.
  PAYLOAD_URL=$(urlencode "$PAYLOAD")
  comprobar "usuarios/[payload] (path): 404"          404 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/usuarios/$PAYLOAD_URL")"

  # Un pedido de confirmacion real (igual al de deploy/smoke-test.sh:
  # confirmar_con), con Content-Type, cuerpo y el Bearer del paciente: sin
  # esto el servidor contesta 415 por faltar el cuerpo, antes de llegar
  # siquiera a interpretar el id del path.
  CUERPO_CONF="$(mktemp)"
  LINEA_CONF=$(curl -s -o "$CUERPO_CONF" -w '%{http_code} %{content_type}' -H "Authorization: Bearer $PACI" -X PUT \
    -H "Content-Type: application/json" -d '{"tokenMedioDePago":"tok_visa_demo"}' "$BASE/turnos/$PAYLOAD_URL/confirmar")
  COD_CONF="${LINEA_CONF%% *}"; TIP_CONF="${LINEA_CONF#* }"; TIP_CONF="${TIP_CONF%%;*}"
  comprobarCodigoDeCliente "turnos/[payload]/confirmar (path): 400 o 404" "$COD_CONF"
  comprobar "turnos/[payload]/confirmar (path): problem+json" application/problem+json "$TIP_CONF"
  comprobar "turnos/[payload]/confirmar (path): sin SQL/stack en el cuerpo" no \
    "$(contienePatron "$(cat "$CUERPO_CONF")" 'org\.hibernate|org\.postgresql|SELECT .* FROM|Caused by:|\.java:[0-9]')"
  rm -f "$CUERPO_CONF"

  comprobar "pagos/[payload] (path): 404"             404 "$(codigo -H "Authorization: Bearer $ADMIN" "$BASE/pagos/$PAYLOAD_URL")"

  # Login con el payload como email: nunca una cuenta real, para no acumular
  # fallos sobre un email que se vuelva a usar en la proxima corrida.
  EMAIL_INYECCION="$PAYLOAD $SUFIJO"
  comprobar "login con email=[payload]: 401" 401 \
    "$(codigo -H "Content-Type: application/json" -d "{\"email\":\"$EMAIL_INYECCION\",\"contrasena\":\"x\"}" "$BASE/usuarios/login")"
done

# Login con el payload como contraseña: se registra una cuenta descartable
# para esto, nunca la del paciente semilla.
EMAIL_VICTIMA="seg-victima-$SUFIJO@mediconecta.test"
curl -s -o /dev/null -H "Content-Type: application/json" \
  -d "{\"nombre\":\"Victima de inyeccion\",\"email\":\"$EMAIL_VICTIMA\",\"rol\":\"PACIENTE\",\"contrasena\":\"cambiar123\"}" \
  "$BASE/usuarios"
for PAYLOAD in "' OR '1'='1" "'; DROP TABLE usuarios;--" "1 OR 1=1"; do
  comprobar "login con contraseña=[payload]: 401" 401 \
    "$(codigo -H "Content-Type: application/json" -d "{\"email\":\"$EMAIL_VICTIMA\",\"contrasena\":\"$PAYLOAD\"}" "$BASE/usuarios/login")"
done

# ---------------------------------------------------------------------------
echo
echo "XSS: registro de usuario y entradas de historia clinica (SCRUM-153)"
# ---------------------------------------------------------------------------
# El frontend no se prueba aca (sin dangerouslySetInnerHTML ni innerHTML en
# todo frontend/src, verificado por codigo): se prueba que el backend
# devuelve el payload intacto, siempre dentro de JSON, nunca como HTML.

XSS1='<script>alert(1)</script>'
XSS2='<img src=x onerror=alert(1)>'

probarXssEnRegistro() { # payload, email
  local payload="$1" email="$2" cuerpo linea cod tip
  cuerpo="$(mktemp)"
  linea=$(curl -s -o "$cuerpo" -w '%{http_code} %{content_type}' -H "Content-Type: application/json" \
    -d "{\"nombre\":\"$payload\",\"email\":\"$email\",\"rol\":\"PACIENTE\",\"contrasena\":\"cambiar123\"}" \
    "$BASE/usuarios")
  cod="${linea%% *}"; tip="${linea#* }"; tip="${tip%%;*}"
  comprobar "registrar con nombre=[xss]: 201"     201 "$cod"
  comprobar "esa respuesta es JSON, no HTML"      application/json "$tip"
  comprobar "el nombre vuelve igual, sin escapar a entidad" si "$(contieneLiteral "$(cat "$cuerpo")" "$payload")"
  rm -f "$cuerpo"
}

probarXssEnRegistro "$XSS1" "seg-xss1-$SUFIJO@mediconecta.test"
probarXssEnRegistro "$XSS2" "seg-xss2-$SUFIJO@mediconecta.test"

# Historia clinica: diagnostico.descripcion y receta.medicamento con XSS.
# registrarConsulta crea la historia sola si el paciente todavia no tiene una.
CUERPO_HC="$(mktemp)"
LINEA_HC=$(curl -s -o "$CUERPO_HC" -w '%{http_code} %{content_type}' -H "Authorization: Bearer $PROF" -H "Content-Type: application/json" \
  -d "{\"diagnostico\":{\"tipo\":\"DIAGNOSTICO\",\"codigoCIE10\":\"J00\",\"descripcion\":\"$XSS1\"},\"recetas\":[{\"tipo\":\"RECETA\",\"medicamento\":\"$XSS2\",\"dosis\":\"500mg\",\"diasTratamiento\":5}]}" \
  "$BASE/historias/paciente/$ID_PACI/consultas")
COD_HC="${LINEA_HC%% *}"; TIP_HC="${LINEA_HC#* }"; TIP_HC="${TIP_HC%%;*}"
comprobar "consulta con descripcion/medicamento=[xss]: 201" 201 "$COD_HC"
comprobar "esa respuesta es JSON, no HTML"                  application/json "$TIP_HC"
comprobar "diagnostico.descripcion vuelve igual"            si "$(contieneLiteral "$(cat "$CUERPO_HC")" "$XSS1")"
comprobar "receta.medicamento vuelve igual"                 si "$(contieneLiteral "$(cat "$CUERPO_HC")" "$XSS2")"
rm -f "$CUERPO_HC"

# ---------------------------------------------------------------------------
echo
echo "Mass assignment: rol e id en el registro (SCRUM-153)"
# ---------------------------------------------------------------------------
# "id": RegistroUsuarioDTO no tiene ese campo, JSON-B lo descarta sin tocar
# nada; se prueba con un registro que si tiene exito (rol=PACIENTE, publico)
# para confirmar que el id que vuelve es el que genero la base, no el mandado.
EMAIL_MASS_ID="seg-mass-id-$SUFIJO@mediconecta.test"
CUERPO_MASS_ID="$(mktemp)"
COD_MASS_ID=$(curl -s -o "$CUERPO_MASS_ID" -w '%{http_code}' -H "Content-Type: application/json" \
  -d "{\"nombre\":\"Mass Assignment Id\",\"email\":\"$EMAIL_MASS_ID\",\"rol\":\"PACIENTE\",\"contrasena\":\"cambiar123\",\"id\":999999}" \
  "$BASE/usuarios")
comprobar "registrar PACIENTE con id=999999: 201"   201 "$COD_MASS_ID"
comprobar "el id devuelto no es el mandado"         no  "$(contieneLiteral "$(cat "$CUERPO_MASS_ID")" "\"id\":999999")"
rm -f "$CUERPO_MASS_ID"

# "rol": sin sesion de administrador, ServicioDeUsuarios.registrarUsuario NO
# lo ignora/baja a PACIENTE en silencio: lo rechaza entero con 403
# (EJBAccessException). Mas estricto que "se ignora", no mas debil.
EMAIL_MASS="seg-mass-$SUFIJO@mediconecta.test"
CUERPO_MASS="$(mktemp)"
LINEA_MASS=$(curl -s -o "$CUERPO_MASS" -w '%{http_code} %{content_type}' -H "Content-Type: application/json" \
  -d "{\"nombre\":\"Mass Assignment\",\"email\":\"$EMAIL_MASS\",\"rol\":\"ADMINISTRADOR\",\"contrasena\":\"cambiar123\",\"id\":999999}" \
  "$BASE/usuarios")
COD_MASS="${LINEA_MASS%% *}"; TIP_MASS="${LINEA_MASS#* }"; TIP_MASS="${TIP_MASS%%;*}"
comprobar "registrar con rol=ADMINISTRADOR sin sesion: 403" 403 "$COD_MASS"
comprobar "esa respuesta es Problem Details"                 application/problem+json "$TIP_MASS"
comprobar "no quedo creado ningun usuario con ese email"     no "$(contieneLiteral "$(cat "$CUERPO_MASS")" "\"email\":\"$EMAIL_MASS\"")"
rm -f "$CUERPO_MASS"

# ---------------------------------------------------------------------------
echo
echo "SOAP: entradas maliciosas al legado de la obra social (SCRUM-153)"
# ---------------------------------------------------------------------------
# PadronDeAfiliados busca en un Map en memoria: un DNI/afiliado con comillas,
# SQL o un string enorme simplemente no matchea ninguna clave. No hay base de
# datos de por medio. (XXE ya esta cubierto en smoke-test.sh, no se duplica.)
SOAP="${SOAP:-${BASE%/api}/legado/obrasocial}"
STRING_ENORME=$(printf 'A%.0s' $(seq 1 10000))

soapMalicioso() { # dni, afiliado, prestacion
  curl -s -H "Content-Type: text/xml; charset=utf-8" -H "SOAPAction: \"\"" --data-binary @- "$SOAP" <<EOF
<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:os="http://legado.obrasocial.example/">
  <soapenv:Body><os:validarCobertura><dni>$1</dni><numeroAfiliado>$2</numeroAfiliado><codigoPrestacion>$3</codigoPrestacion></os:validarCobertura></soapenv:Body>
</soapenv:Envelope>
EOF
}

R1=$(soapMalicioso "30333444' OR '1'='1" "OS-2002" "CONSULTA")
comprobar "DNI con comillas/SQL: SOAP Fault"          si "$(contienePatron "$R1" 'Fault')"
comprobar "DNI con comillas/SQL: codigo Client"       si "$(contienePatron "$R1" '<faultcode[^>]*>[^<]*Client</faultcode>')"
comprobar "DNI con comillas/SQL: sin stack trace Java" no "$(contienePatron "$R1" 'ar\.edu\.uade|java\.lang\.|Caused by:|\.java:[0-9]')"

R2=$(soapMalicioso "30333444" "OS-2002'; DROP TABLE afiliados;--" "CONSULTA")
comprobar "afiliado con SQL: SOAP Fault"              si "$(contienePatron "$R2" 'Fault')"
comprobar "afiliado con SQL: codigo Client"           si "$(contienePatron "$R2" '<faultcode[^>]*>[^<]*Client</faultcode>')"

R3=$(soapMalicioso "$STRING_ENORME" "OS-2002" "CONSULTA")
comprobar "DNI de 10000 caracteres: SOAP Fault"       si "$(contienePatron "$R3" 'Fault')"
comprobar "DNI de 10000 caracteres: sin stack trace"  no "$(contienePatron "$R3" 'ar\.edu\.uade|java\.lang\.|Caused by:')"

comprobar "el legado sigue atendiendo pedidos normales" "true" \
  "$(soapMalicioso "30333444" "OS-2002" "CONSULTA" | sed -n 's/.*<autorizado>\([^<]*\)<\/autorizado>.*/\1/p')"

# ---------------------------------------------------------------------------
echo
echo "Headers de seguridad (SCRUM-153)"
# ---------------------------------------------------------------------------
# EncabezadosDeSeguridad corre tambien en la dispatch ERROR: los 401/403 del
# contenedor tienen que llevar los mismos headers que una respuesta normal.
encabezado() { # header, args de curl...
  local h="$1"; shift
  curl -s -D - -o /dev/null "$@" | grep -i "^$h:" | head -1 | cut -d: -f2- | tr -d '\r' | sed 's/^ //'
}

comprobar "200: X-Content-Type-Options"   nosniff  "$(encabezado 'X-Content-Type-Options' -H "Authorization: Bearer $PACI" "$BASE/turnos/mios")"
comprobar "200: X-Frame-Options"          DENY     "$(encabezado 'X-Frame-Options' -H "Authorization: Bearer $PACI" "$BASE/turnos/mios")"
comprobar "200: Cache-Control en /api"    no-store "$(encabezado 'Cache-Control' -H "Authorization: Bearer $PACI" "$BASE/turnos/mios")"
comprobar "200: CSP presente"             si "$(curl -s -D - -o /dev/null -H "Authorization: Bearer $PACI" "$BASE/turnos/mios" | grep -qi '^Content-Security-Policy:' && echo si || echo no)"
comprobar "200: Permissions-Policy"       "camera=(), microphone=(), geolocation=(), payment=()" \
  "$(encabezado 'Permissions-Policy' -H "Authorization: Bearer $PACI" "$BASE/turnos/mios")"

comprobar "401 del contenedor: X-Content-Type-Options" nosniff "$(encabezado 'X-Content-Type-Options' "$BASE/turnos/mios")"
comprobar "401 del contenedor: X-Frame-Options"         DENY    "$(encabezado 'X-Frame-Options' "$BASE/turnos/mios")"
comprobar "403 del contenedor: X-Content-Type-Options"  nosniff "$(encabezado 'X-Content-Type-Options' -H "Authorization: Bearer $PACI" "$BASE/usuarios")"
comprobar "403 del contenedor: X-Frame-Options"         DENY    "$(encabezado 'X-Frame-Options' -H "Authorization: Bearer $PACI" "$BASE/usuarios")"

# ZAP (regla 10037) marca estos dos por su sola presencia, aunque el valor
# sea vacio: un setHeader(..., "") de EncabezadosDeSeguridad deja la linea en
# la respuesta igual, y eso ya alcanza para la alerta. Por eso el chequeo es
# "la linea no aparece", no "el valor es vacio" (encabezado() no distingue
# un header ausente de uno presente con valor ""). GET comun, como hace ZAP
# (no HEAD).
tieneHeader() { # header, args de curl... -> si/no
  local h="$1"; shift
  curl -s -D - -o /dev/null -X GET "$@" | grep -qi "^$h:" && echo si || echo no
}

comprobar "200: Server ausente"                  no "$(tieneHeader 'Server' -H "Authorization: Bearer $PACI" "$BASE/turnos/mios")"
comprobar "200: X-Powered-By ausente (API)"       no "$(tieneHeader 'X-Powered-By' -H "Authorization: Bearer $PACI" "$BASE/turnos/mios")"

# Los estaticos de /mediconecta/ (index.html, el build de Vite, logo.svg) no
# pasan por RESTEasy: Undertow les agregaba X-Powered-By via el setting=jsp
# del servlet-container (ver documento-final.md), ahora deshabilitado en
# mediconecta-setup.cli.
FRONTEND="${BASE%/api}/"
comprobar "200: Server ausente ($FRONTEND)"       no "$(tieneHeader 'Server' "$FRONTEND")"
comprobar "200: X-Powered-By ausente ($FRONTEND)" no "$(tieneHeader 'X-Powered-By' "$FRONTEND")"

# ---------------------------------------------------------------------------
if [ "$ZAP" = "si" ]; then
  echo
  echo "OWASP ZAP baseline, sin autenticar (SCRUM-153)"
  # Baseline, no full/active scan: un active scan ataca de verdad (registra
  # usuarios, confirma/cancela turnos con ids inventados) y puede ensuciar la
  # base o disparar el limitador de intentos y el circuit breaker. Tampoco se
  # autentica: no se manda ningun token a Docker ni al reporte.
  mkdir -p security/zap
  APP="${BASE%/api}/"
  OBJETIVO=$(printf '%s' "$APP" | sed -E 's#//(127\.0\.0\.1|localhost)#//host.docker.internal#')
  echo "  objetivo: $OBJETIVO"
  echo "  (si tarda mas de 10 minutos o la imagen no soporta -j, sacalo de la linea de abajo y volve a correr)"
  MSYS_NO_PATHCONV=1 docker run --rm -v "$(pwd)/security/zap:/zap/wrk:rw" -t zaproxy/zap-stable \
    zap-baseline.py -t "$OBJETIVO" -j -r zap-baseline-report.html -J zap-baseline-report.json -I < /dev/null
  REPORTE_JSON="security/zap/zap-baseline-report.json"
  if [ -f "$REPORTE_JSON" ]; then
    ALTAS=$(grep -o '"riskcode": *"3"' "$REPORTE_JSON" | wc -l | tr -d ' ')
    comprobar "ZAP baseline: 0 alertas High" 0 "$ALTAS"
    echo "  reporte: security/zap/zap-baseline-report.html"
  else
    printf "  FALLA %-56s %s\n" "ZAP genero el reporte JSON" "no (¿Docker Desktop esta corriendo?)"
    fallos=$((fallos+1))
  fi
fi

if [ "$ZAP_ACTIVO" = "si" ]; then
  echo
  echo "OWASP ZAP active scan autenticado (SCRUM-153)"
  # zap-api-scan.py importa el OpenAPI y corre el active scanner (ataca) sobre
  # cada endpoint. El token de admin se inyecta en toda request con la regla
  # replacer: va en un archivo de propiedades en un temp FUERA del repo, para
  # no escribir el JWT en el arbol del proyecto; se borra al salir. Se usa
  # -configfile (y no -z con la config inline) para que el espacio de
  # "Bearer <jwt>" no se parta al tokenizar las opciones de ZAP.
  mkdir -p security/zap
  HOST_OVERRIDE="http://host.docker.internal:8080"
  AUTH_DIR="$(mktemp -d)"
  trap 'rm -rf "$AUTH_DIR"' EXIT
  PROP="$AUTH_DIR/zap-auth.prop"
  {
    echo "replacer.full_list(0).description=auth"
    echo "replacer.full_list(0).enabled=true"
    echo "replacer.full_list(0).matchtype=REQ_HEADER"
    echo "replacer.full_list(0).matchstr=Authorization"
    echo "replacer.full_list(0).regex=false"
    echo "replacer.full_list(0).replacement=Bearer $ADMIN"
  } > "$PROP"
  chmod 600 "$PROP"
  echo "  objetivo: $HOST_OVERRIDE (base /mediconecta/api del OpenAPI)"
  echo "  (el active scan tarda varios minutos)"
  MSYS_NO_PATHCONV=1 docker run --rm \
    -v "$(pwd)/security/zap:/zap/wrk:rw" \
    -v "$AUTH_DIR:/zap/auth:ro" \
    -t zaproxy/zap-stable \
    zap-api-scan.py -t /zap/wrk/openapi-mediconecta.yaml -f openapi \
    -O "$HOST_OVERRIDE" -z "-configfile /zap/auth/zap-auth.prop" -I \
    -r zap-active-report.html -J zap-active-report.json < /dev/null
  REPORTE_ACTIVO="security/zap/zap-active-report.json"
  if [ -f "$REPORTE_ACTIVO" ]; then
    ALTAS=$(grep -o '"riskcode": *"3"' "$REPORTE_ACTIVO" | wc -l | tr -d ' ')
    comprobar "ZAP active autenticado: 0 alertas High" 0 "$ALTAS"
    echo "  reporte: security/zap/zap-active-report.html (ignorado por git: puede traer el token)"
  else
    printf "  FALLA %-56s %s\n" "ZAP genero el reporte activo" "no (¿Docker Desktop esta corriendo?)"
    fallos=$((fallos+1))
  fi
fi

echo
echo "-----------------------------------------------"
echo "  $ok correctas, $fallos fallidas"
[ "$fallos" -eq 0 ] || exit 1
