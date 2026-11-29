# MediConecta — Guion de la demo final (Entrega Final, 07/12)

Duración objetivo: 30 minutos. Recorre el sistema de punta a punta con los tres roles, ordenado por eje, y muestra cada integración en el momento en que actúa. Responde a la condición eliminatoria **G7, "Demo en vivo"** (numeración del PDF de Criterios de Testing de la Clase 15): "Todo se muestra funcionando en vivo: no alcanza con diagramas, capturas ni código que no se ejecuta". El detalle de cada pedido de Postman y las preguntas esperadas siguen en [`guion-demo-entrega-2.md`](guion-demo-entrega-2.md); el estado de G1 a G9, en [`ensayo-condiciones-g1-g9.md`](ensayo-condiciones-g1-g9.md).

Ejes, según [`plan-de-pruebas.md`](plan-de-pruebas.md) §2 y [`accesibilidad/README.md`](../accesibilidad/README.md): **A** accesibilidad y responsive, **B** calidad (cobertura, mutación, quality gate, estado del turno), **C** carga, **D** seguridad, **E** IA. Los riesgos R1 a R7 son los de la sección de riesgos del mismo plan.

## Pendiente de merge: no mostrar como funcionando

Estas partes dependen de PR todavía abiertos. Si el PR no está mergeado en `main` (y por lo tanto en el tag) el día de la demo, se mencionan como trabajo en curso y **no** se ejecutan:

| PR | Qué agrega | Dónde iría en el recorrido |
|---|---|---|
| #79 | `Idempotency-Key` en reservar y confirmar, `ETag`/`If-Match` en el turno | Paso 2.3, después de la transición inválida |
| #84 | Medición de carga con p95 < 500 ms (eje C) | Paso 2.9 (evidencia). Hoy solo existe [`load-tests/README.md`](../load-tests/README.md) |

El PR #85 (SCRUM-146, timeout de 5 s con fallback ante los sistemas externos caídos, [ADR 0012](adr/0012-fallbacks-ante-sistemas-externos-caidos.md)) ya está mergeado en `main` (`1011783`) y se muestra en el paso 2.4. El timeout de 5 s de la llamada a Claude (eje E) también está en `main` (`ProveedorDeIAClaude.TIMEOUT`, ver [`guia-partes-nuevas.md`](guia-partes-nuevas.md) §2.4).

## 1. Preparación (antes del turno)

### 1.1 Código y claves

1. `git checkout v1.0-final`: el tag que exige la condición G2 sobre `main`. **Al 29/11 el tag todavía no existe** (`git tag -l` vacío); crearlo es una decisión del equipo. Hasta entonces, `main` actualizado.
2. `cp .env.example .env` y completar en `.env` (nunca se commitea, condición G6):
   - `MEDICONECTA_JWT_SECRETO`: 32 caracteres o más. Sin ella el WAR no despliega ([ADR 0005](adr/0005-jwt-en-vez-de-http-basic.md)). Si se deja sin definir, [`docker-compose.yml`](../docker-compose.yml) usa un valor de ejemplo, válido solo para la demo local.
   - `ANTHROPIC_API_KEY` (opcional): con ella la sugerencia de especialidad usa el modelo real (`fuente: IA`); sin ella, el clasificador de respaldo (`fuente: RESPALDO`).
   - Las contraseñas de los usuarios semilla salen de `MEDICONECTA_ADMIN_PASSWORD`, `MEDICONECTA_PROFESIONAL_PASSWORD` y `MEDICONECTA_PACIENTE_PASSWORD` (valor por defecto en `docker-compose.yml`, el mismo que esperan el smoke test y Postman). Se aplican solo con la base vacía.
   - Para poder entrar a la consola de WildFly (puerto 9990, solo desde esta máquina), `WILDFLY_ADMIN_CLAVE`.

### 1.2 Arranque (G1: un solo comando)

```bash
docker compose up --build
```

Listo cuando `docker compose ps` muestra `wildfly` como `healthy` (su healthcheck pide `GET /mediconecta/api/usuarios/profesionales`, que lee de la base) y `recordatorios` arrancado (espera a que `wildfly` esté `healthy`). En `docker compose logs recordatorios` tiene que aparecer `Suscripcion durable activa en jms.topic.TurnoConfirmadoTopic`.

| Qué | Dónde |
|---|---|
| SPA | http://localhost:8080/mediconecta/ |
| API REST | http://localhost:8080/mediconecta/api |
| WSDL del legado | http://localhost:8080/mediconecta/legado/obrasocial?wsdl |
| Recordatorios (Node) | http://localhost:3000/recordatorios |

### 1.3 Chequeo previo (pre-flight)

En otra terminal, con el mismo secreto del servidor (sin él se saltea el chequeo del token vencido):

```bash
export MEDICONECTA_JWT_SECRETO=<el mismo valor que en .env>
bash deploy/smoke-test.sh --rapido
```

Tiene que terminar con `… correctas, 0 fallidas`. El smoke abre franjas en horarios fijos, así que deja la base usada y **una segunda corrida falla con 409**. Después del chequeo, volver a una base limpia (usuarios semilla, 0 turnos):

```bash
docker compose down -v && docker compose up -d
```

Para los pasos que cambian propiedades de WildFly en caliente (resiliencia, IA), `jboss-cli` corre dentro del contenedor:

```bash
docker compose exec -T wildfly /opt/jboss/wildfly/bin/jboss-cli.sh --connect "<operación>"
```

Los scripts que piden `JBOSS_CLI` (`smoke-test.sh --resiliencia`/`--reinicio`) necesitan un archivo; un envoltorio fuera del repositorio alcanza (no probado todavía contra el contenedor: ensayarlo antes):

```bash
CLI_DIR=$(mktemp -d)
printf '#!/usr/bin/env bash\nexec docker compose exec -T wildfly /opt/jboss/wildfly/bin/jboss-cli.sh "$@"\n' > "$CLI_DIR/jboss-cli.sh"
chmod +x "$CLI_DIR/jboss-cli.sh"
export JBOSS_CLI="$CLI_DIR/jboss-cli.sh"   # correr los scripts desde la raíz del repositorio
```

### 1.4 Si Docker falla: plan B de arranque

Instalación manual del [README](../README.md#requisitos-instalación-manual): PostgreSQL con la base `mediconecta`, WildFly 41 con `standalone-full.xml`, una vez `jboss-cli --connect --file=deploy/mediconecta-setup.cli`, las variables `MEDICONECTA_*_PASSWORD`, `MEDICONECTA_JWT_SECRETO` y `JAVA_TOOL_OPTIONS` en la consola que arranca WildFly, `mvn clean package` y desplegar `target/mediconecta.war` hasta ver `Deployed "mediconecta.war"`. El usuario de aplicación de Node: `add-user -a -u recordatorios -p <RECORDATORIOS_CLAVE> -g recordatorios`; en `recordatorios/`, `npm ci`, `npm run build` y `ARTEMIS_CLAVE=<la misma> npm start`. En ese camino, `JBOSS_CLI=$WILDFLY_HOME/bin/jboss-cli.sh` y los logs salen de la consola de WildFly.

### 1.5 Pestañas y ventanas

- La SPA tres veces, una por rol. La sesión vive en `sessionStorage` por pestaña: abrir cada una escribiendo la URL, no duplicando.
- Postman con la colección [`postman/MediConecta-Demo.postman_collection.json`](../postman/MediConecta-Demo.postman_collection.json) y el entorno [`postman/MediConecta-Demo.postman_environment.json`](../postman/MediConecta-Demo.postman_environment.json) **seleccionado**, con la carpeta `00 - Setup` ya corrida (guarda los JWT en `admin_token`, `profesional_token`, `pacienteA_token`, `pacienteB_token`).
- Una terminal con `docker compose logs -f wildfly` y otra con `docker compose logs -f recordatorios`.
- Una terminal para `curl` con el login ya resuelto:

```bash
BASE=http://localhost:8080/mediconecta/api
token() { curl -s -H 'Content-Type: application/json' \
  -d "{\"email\":\"$1\",\"contrasena\":\"$2\"}" "$BASE/usuarios/login" \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p'; }
PACI=$(token paciente@mediconecta.com "${MEDICONECTA_PACIENTE_PASSWORD:-cambiar123}")
PROF=$(token profesional@mediconecta.com "${MEDICONECTA_PROFESIONAL_PASSWORD:-cambiar123}")
ADMIN=$(token admin@mediconecta.com "${MEDICONECTA_ADMIN_PASSWORD:-cambiar123}")
```

(`cambiar123` es el valor por defecto que define `docker-compose.yml`; si `.env` define otro, exportar las mismas variables antes.)

- El navegador con GitHub Actions, SonarCloud y [`accesibilidad/README.md`](../accesibilidad/README.md) abiertos (pasos 2.7 y 2.8).

Un paciente solo puede tener un hold vigente (SCRUM-132): si una reserva queda sin confirmar, soltarla antes de reservar otra, o la segunda responde 409.

## 2. Recorrido de la demo

### 2.1 Login con JWT y pantallas por rol (unos 2 minutos) — D, G7

| Qué mostrar | Acción | Resultado visible |
|---|---|---|
| Login | SPA, pestaña 1: `profesional@mediconecta.com`; pestaña 2: `paciente@mediconecta.com`; pestaña 3: `admin@mediconecta.com` | El profesional cae en **Mi agenda** (`/agenda`), el paciente en `/home`, el administrador en `/admin` |
| Pantallas por rol | En la pestaña del paciente, escribir `/agenda` en la URL | Vuelve a `/home`. La autorización real es del backend (paso 2.5) |
| El JWT | DevTools → Application → Session Storage, o `curl` del login | `POST /api/usuarios/login` devuelve el usuario más `token` y `expiraEn` (`SesionDTO`). HS256, `sub` = email, `groups` = rol, 60 minutos ([ADR 0005](adr/0005-jwt-en-vez-de-http-basic.md)). Cada pedido lleva `Authorization: Bearer <token>` |

### 2.2 Reserva, cobertura SOAP, confirmación con cobro REST y mensajería (unos 10 minutos) — G7, 3.er checkpoint

| Paso | Rol y herramienta | Qué se hace | Qué se ve |
|---|---|---|---|
| 1 | Profesional, SPA | **Mi agenda**: abrir una franja presencial y una de telemedicina para hoy | Las franjas libres; repetir el horario da el mensaje de conflicto (409). La agenda se actualiza sola cada 15 s |
| 2 | Paciente, SPA | **Reservar un turno** → profesional → horario presencial → reservar | Pantalla del hold: cobertura "Autorizada · 70 %", copago $ 6.000 y cuenta regresiva desde 05:00. Cobertura por **SOAP**: en el log, `Autorización AUT-OS-2002-CONSULTA registrada…` |
| 3 | Paciente, SPA | MEDIO DE PAGO "Tarjeta de prueba (se aprueba)" → **Confirmar turno** | "TURNO CONFIRMADO". Cobro por **REST**: log `Pasarela externa: solicitud de cobro por 6000.00 ARS`. En la pestaña del profesional el turno pasa solo a `CONFIRMADO` |
| 4 | Paciente, SPA | **Notificaciones** y **Mi historia clínica** | "Tu turno #X quedo confirmado…" (la escribió un MDB). La historia todavía no existe: "Se abre en tu primera consulta" |
| 5 | Profesional, SPA | En la agenda, **Historia clínica** del paciente → **Abrir historia clínica** → registrar una consulta (CIE-10, diagnóstico y una receta) | "Consulta registrada." y la entrada en la historia. El paciente la ve al recargar. Una receta sin medicamento da el mensaje de validación (400) |
| 6 | Administrador, SPA | `/admin` | **Reclamos a obras sociales**: el reclamo del turno en `Enviado`, con monto y número de presentación. Filtro por estado y paginado |
| 7 | Paciente, SPA | Reservar y confirmar la franja de telemedicina | Copago $ 4.500 y **Unirse a la consulta**: el proveedor de video (**REST**) creó la sala dentro de la confirmación |

**Después del commit: tópico y cola.** La confirmación publica `TurnoConfirmado` en el **tópico** dentro de su transacción; los suscriptores lo reciben recién al commit, cada uno con su copia y en su propio hilo (`Thread-N (activemq-client-global)` en el log, no `default task-N`):

| Suscriptor | Tecnología | Evidencia |
|---|---|---|
| `NotificacionMDB` | Jakarta EE (MDB) | `Notificacion simulada para paciente …: Tu turno #X quedo confirmado…` y la fila en `GET /api/notificaciones/mias` |
| `TurnoConfirmadoFacturacionMDB` | Jakarta EE (MDB) | El reclamo `PENDIENTE`; encola el pedido en la **cola** `ReclamosFacturacion` |
| `ServicioDeRecordatorios` | Node.js + NestJS, AMQP 1.0 | En `docker compose logs -f recordatorios`: `TurnoConfirmado recibido: turno X…` y `Recordatorio programado para el turno X…`; `curl "http://localhost:3000/recordatorios?turnoId=X"` |

`ReclamoMDB` consume la **cola** (un solo consumidor, reintentos y DLQ propia), presenta el reclamo al legado por SOAP (`presentarReclamo`) y lo deja `ENVIADO`: es lo que muestra el panel del paso 6.

Suscripción durable de Node: `docker compose stop recordatorios`, confirmar otro turno, `docker compose start recordatorios`; el evento llega al reconectar.

**Contratos.** El WSDL publica `validarCobertura`, `autorizarPrestacion` y `presentarReclamo`, cada una con su `wsdl:fault`. Postman, carpeta `06`: los cuatro planes y un afiliado inexistente, que vuelve como SOAP Fault con `faultcode` `Client`; la API lo traduce a 400.

### 2.3 Transición inválida → 409 y Problem Details (unos 2 minutos) — B (estado del turno), G7

Con el id `X` del turno confirmado en el paso 2.2 (lo muestra la pantalla de confirmación o `GET $BASE/turnos/mios`):

```bash
curl -i -X PUT -H "Authorization: Bearer $PACI" -H 'Content-Type: application/json' \
  -d '{"tokenMedioDePago":"tok_visa_demo"}' "$BASE/turnos/X/confirmar"
```

Resultado: `409`, `Content-Type: application/problem+json` (RFC 9457) y `"detail":"No se puede confirmar un turno que está confirmado"` (`EstadoTurno.transicionInvalida`, mapeado por `ConflictoDeNegocioMapper`). Criterio B: "Toda transición inválida probada y devuelve 409".

Otro Problem Details, de un 404: `curl -i -H "Authorization: Bearer $ADMIN" "$BASE/no-existe"` → `application/problem+json`, no el `index.html` de la SPA.

### 2.4 Resiliencia (unos 6 minutos) — riesgos R1, R2, R4 y R7

Postman, carpeta `08`, en orden. Los comandos de `jboss-cli` están en la descripción de cada pedido `NOTA`; con Docker, cada uno va dentro de `docker compose exec -T wildfly /opt/jboss/wildfly/bin/jboss-cli.sh --connect "…"`.

| Caso | Cómo | Qué se ve |
|---|---|---|
| Pasarela caída o tarjeta rechazada | SPA o `08a`: `caer_demo` / `rechazar_demo` | 502 / 409. El turno sigue `EN_HOLD` y no hay ningún pago `APROBADO` |
| Legado caído en la reserva | `08b`: `:add` de `mediconecta.obrasocial.url` | **200** con `coberturaPendiente: true` y el copago provisorio igual al arancel; el turno queda `EN_HOLD`. Al volver el legado, `RevalidadorDeCoberturas` (cada 10 s) completa el copago real. Confirmar mientras sigue pendiente da 503 y no cobra (SCRUM-146) |
| Legado caído al reclamar | `08c`: romper, confirmar (200), restaurar antes de los ~30 s | El reclamo suma `intentos` y después queda `ENVIADO`: la cola reintenta sola |
| Proveedor de video caído | `08d`: `:add` de `mediconecta.video.simular-caida` y confirmar telemedicina | **200 (degradado)**: el turno queda `CONFIRMADO` y la sala `PENDIENTE`, sin enlace; no hay nada que reembolsar. Al volver el proveedor, `ReintentoDeSalas` (cada 15 s) crea la sala y el paciente pagó una sola vez (SCRUM-146) |
| Hold vencido | Una reserva sin confirmar de Paciente B | A los 5 minutos vuelve a `DISPONIBLE`: `Hold vencido (temporizador)…` (`ExpiradorDeHolds`) |

**Circuit breaker.** Los adaptadores externos usan `CircuitBreaker` (umbral 3, 10 s abierto). Con el `JBOSS_CLI` del paso 1.3:

```bash
bash deploy/smoke-test.sh --rapido --resiliencia
```

Muestra el legado caído (la reserva sigue con la cobertura pendiente y confirmar da 503 sin cobrar), el video caído (confirmar da 200 con la sala pendiente, que se crea al volver el proveedor) y, con el circuito de la pasarela abierto, que un token que aprueba también da 502 sin llamarla; en el log, `Circuit breaker '…': ABIERTO…` y después `…: CERRADO, el sistema externo volvio.` Como el smoke ensucia la base, correrlo al final del bloque o después de la demo principal.

> **`deploy/demo-circuit-breaker.sh`** (JWT desde DEF-16; escenario degradado de SCRUM-146): con el sistema levantado con `docker compose`, `JBOSS_CLI` apunta a un script que ejecute `docker compose exec -T wildfly /opt/jboss/wildfly/bin/jboss-cli.sh "$@"` (el del paso 1.3). Tira el proveedor de video y confirma cuatro turnos de telemedicina: cada confirmación da **200 (degradado)**, el turno queda `CONFIRMADO` y la sala `PENDIENTE`. Con el circuito abierto, otro paciente reserva y confirma un turno presencial, y mis turnos, listar usuarios y disponibilidad responden 200. Al volver el proveedor, `ReintentoDeSalas` (cada 15 s) crea las cuatro salas pendientes, el paciente tiene su enlace, pagó una sola vez y no hubo reembolsos. El 29/11, contra `docker compose up --build`, dio 15 correctas y 0 fallidas. Con `SERVER_LOG` (ruta del `server.log`) suma dos chequeos del log, la apertura del circuito (una vez) y su cierre: 17 en total. La colección vieja `deploy/MediConecta.postman_collection.json` sigue con HTTP Basic y da 401: usar la de `postman/`, que ya usa JWT.

Antes de seguir: `:read-children-names(child-type=system-property)` no debe listar ninguna propiedad de simulación.

Si preguntan por la pérdida de mensajes: `bash deploy/smoke-test.sh --rapido --reinicio` corta los dos consumidores del tópico, confirma un turno, hace `reload` de WildFly y comprueba que aparecen la notificación (una sola) y el reclamo. (`demo/13-reinicio-sin-perdida.ps1` depende de un `_lib.ps1` que no está en el repositorio: no usarlo.)

### 2.5 Seguridad (unos 4 minutos) — D

| Caso | Acción | Resultado |
|---|---|---|
| 401 sin token | `curl -i "$BASE/turnos/mios"` | `401`, `application/problem+json` y `WWW-Authenticate: Bearer realm="MediConecta"` (el SPA, que manda `X-Requested-With: XMLHttpRequest`, no lo recibe) |
| 401 con token alterado | `curl -i -H "Authorization: Bearer esto-no-es-un-jwt" "$BASE/turnos/mios"` | `401` Problem Details |
| 403 por rol | `curl -i -H "Authorization: Bearer $PACI" "$BASE/usuarios"` | `403`: listar usuarios es del administrador. También Postman, carpeta `01` |
| 429 en el login | 6 logins seguidos con un email inventado y clave mala: `for i in 1 2 3 4 5 6; do curl -s -o /dev/null -w '%{http_code}\n' -H 'Content-Type: application/json' -d '{"email":"demo-bloqueo@mediconecta.com","contrasena":"mal"}' "$BASE/usuarios/login"; done` | Cinco `401` y después `429` (SCRUM-127: 5 fallos bloquean el email 15 minutos). Nunca con una cuenta semilla, para no bloquearla |
| BOLA en la historia clínica | `curl -i -H "Authorization: Bearer $PACI" "$BASE/historias/paciente/<id de otro usuario>"` (por ejemplo, el `id` del administrador que devuelve su login) | `403`: "Un paciente solo puede consultar su propia historia clinica." (`ServicioDeHistoriaClinica.verificarQuePuedeLeerLaHistoria`). Con el `id` propio, `200` o `404` si aún no tiene historia |
| XXE en el canal SOAP | `bash deploy/smoke-test.sh --rapido` corre el bloque "Sistema legado: protección contra XXE (SCRUM-140)"; en vivo, un `<!DOCTYPE>` con `<!ENTITY x SYSTEM "file:///etc/hostname">` y `&x;` como `dni` contra `/mediconecta/legado/obrasocial` | SOAP Fault, sin el contenido del archivo |
| Batería completa | `bash deploy/security-test.sh` | Inyección SQL/JPQL, XSS en registro e historia clínica, mass assignment de `id` y `rol`, entradas maliciosas al SOAP y encabezados de seguridad. Termina con `… correctas, 0 fallidas`. Se puede repetir sobre la misma base. `--zap` agrega el baseline de OWASP ZAP (0 alertas High) |

### 2.6 IA a través de su gateway (unos 4 minutos) — E, 3.er checkpoint

Detalle completo en [`guia-partes-nuevas.md`](guia-partes-nuevas.md) §2.9.

| Paso | Acción | Resultado visible |
|---|---|---|
| 1 | Paciente, SPA, **Reservar un turno** (`/disponibilidad`). En "¿No sabés qué especialista necesitás?", escribir "tengo palpitaciones y me falta el aire" → **Sugerir especialidad** | "Te sugerimos: Cardiología", la explicación y el selector filtrado: solo la "Cardióloga de prueba" (`cardiologa@mediconecta.com`) |
| 2 | Mismo resultado | **Alerta urgente** (`role="alert"`): no esperar un turno, ir a una guardia o llamar al **107**. "falta el aire" es un signo de alarma (`ClasificadorPorPalabrasClave.esUrgente`): fuerza `urgente` aunque el modelo no lo marque |
| 3 | **Ver todos los profesionales** | El filtro se quita sin otra llamada |
| 4 | Log de WildFly | `IA especialidad: fuente=IA especialidad=CARDIOLOGIA urgente=true latenciaMs=…`. **Nunca** el texto de los síntomas (eje D) |
| 5 | Por API: `curl -s -H "Authorization: Bearer $PACI" -H 'Content-Type: application/json' -d '{"sintomas":"se me hinchan los párpados y me lagrimean"}' "$BASE/ia/especialidad"` | `200` con `especialidad`, `urgente`, `explicacion` y `fuente`. Con `$PROF`: `403`; sin token: `401`; `{"sintomas":"  "}`: `400`. Todos Problem Details |

**`fuente: IA` contra `RESPALDO`.**

- Con `ANTHROPIC_API_KEY` en `.env`: `fuente: IA`, sin nota de respaldo y con la explicación redactada por el modelo.
- Sin clave, o en vivo sin reiniciar: apuntar a un modelo inexistente (se lee en cada llamada) y repetir el paso 1:

  ```bash
  docker compose exec -T wildfly /opt/jboss/wildfly/bin/jboss-cli.sh --connect "/system-property=mediconecta.ia.modelo:add(value=modelo-inexistente)"
  ```

  Se ve la nota "El asistente no está disponible ahora, así que esta sugerencia es aproximada.", una explicación que empieza con "Por las palabras de tu descripción", `"fuente":"RESPALDO"` en la API y `fuente=RESPALDO … error=IANoDisponibleException` en el log. Tres fallas seguidas abren el circuito de la IA 30 s. Restaurar con `/system-property=mediconecta.ia.modelo:remove`.
- Cada paciente tiene 10 consultas cada 10 minutos (`mediconecta.ia.limite`); después, `429` con su mensaje propio. Ensayar con Paciente B para no agotar al paciente semilla.

### 2.7 Accesibilidad y responsive (unos 2 minutos) — A

- DevTools → modo dispositivo a 360, 768 y 1280 px sobre `/disponibilidad` y la agenda: sin scroll horizontal; a 360 px el menú baja de línea en vez de esconder "Notificaciones" y "Cerrar sesión".
- Evidencia: la tabla de [`accesibilidad/README.md`](../accesibilidad/README.md) (Lighthouse 100/100 mobile y desktop en las diez pantallas; axe-core 4.14.1 con 0 violaciones a los tres anchos) y [`accesibilidad/resultados-lighthouse.json`](../accesibilidad/resultados-lighthouse.json).
- En vivo, si sobra tiempo: Lighthouse de Chrome sobre la pantalla de login (categoría Accesibilidad).

### 2.8 Calidad y CI (unos 2 minutos) — B, G3

- **GitHub Actions**: la corrida de [`ci.yml`](../.github/workflows/ci.yml) sobre el tag `v1.0-final` (el workflow corre en todo `push`, también el del tag) en verde: Vitest, Jest, build con tests de backend y cobertura, PIT y análisis de SonarCloud.
- **SonarCloud**: el quality gate aprobado (badge del [README](../README.md); la CI corre con `sonar.qualitygate.wait=true`, así que un gate rojo deja la CI en rojo).
- **Artefactos de la corrida**: `jacoco-report` (cobertura de líneas y ramas) y `pit-report` (mutation score), y el "Resumen de cobertura" del job.

### 2.9 Carga — C

**Pendiente de merge (#84).** No se muestra una medición de p95 < 500 ms hasta que el PR esté en `main`. Si preguntan: [`load-tests/README.md`](../load-tests/README.md) y la consecuencia del JWT sobre PBKDF2 por pedido ([ADR 0005](adr/0005-jwt-en-vez-de-http-basic.md)).

### 2.10 Cierre

Frase: "Lo que decide si el turno se confirma (cobertura, cobro y sala) es síncrono y está dentro de la transacción; lo que reacciona a un turno ya confirmado (notificación, reclamo y recordatorio) es asincrónico, corre después del commit y uno de sus suscriptores está escrito en otra tecnología. La IA entra por un gateway propio, con límite, guardrail y respaldo, y nunca recibe datos que identifiquen al paciente."

## 3. Plan B por paso

| Paso | Si falla en vivo | Qué hacer |
|---|---|---|
| 1.2 Arranque | `docker compose up` no llega a `healthy` | `docker compose logs wildfly`. Puerto 8080 ocupado: detener el WildFly local. Sin salida en 5 minutos: arranque manual (1.4) |
| 2.1 Login | 401 con la clave correcta | La base se sembró con otras contraseñas: `docker compose down -v` y volver a levantar (las `MEDICONECTA_*_PASSWORD` solo se aplican con la base vacía) |
| 2.1 Login | 401 en todos los pedidos después de loguear | `MEDICONECTA_JWT_SECRETO` cambió entre el login y el pedido, o pasaron 60 minutos: volver a iniciar sesión |
| 2.2 Reserva | 409 al reservar | El paciente ya tiene un hold: confirmarlo o liberarlo. O la franja ya existe: elegir otro horario |
| 2.2 SPA | La SPA no responde | El mismo recorrido en Postman: carpetas 00, 01, 02, 02b, 03, 05, 06, 07 y 09 |
| 2.2 Mensajería | No aparece la notificación o el recordatorio | Esperar unos segundos (corre después del commit). Node: `docker compose logs recordatorios` y `docker compose restart recordatorios` |
| 2.3 409 | Responde otra cosa | Plan B: cancelar dos veces el mismo turno (`PUT $BASE/turnos/X/cancelar`): la segunda da `409` "No se puede cancelar un turno que está cancelado" |
| 2.4 Resiliencia | `jboss-cli` no conecta dentro del contenedor | Mostrar Postman `08` sin la falla provocada y la salida del smoke `--resiliencia` del ensayo |
| 2.4 Resiliencia | Quedó una propiedad de simulación activa | `:read-children-names(child-type=system-property)` y `:remove` de cada una |
| 2.5 Seguridad | El 429 no aparece | Se usó un email que ya estaba bloqueado o el contador ya avanzó: repetir con otro email inventado |
| 2.6 IA | Siempre `RESPALDO` con clave | La clave no llegó al proceso: revisar `.env` y `docker compose up -d wildfly`. El circuito puede estar abierto 30 s. Igual se demuestra el gateway: límite, guardrail, respaldo y alerta 107 funcionan sin el modelo |
| 2.6 IA | `429` | El paciente agotó sus 10 consultas: usar Paciente B |
| 2.8 CI | Sin red o GitHub caído | Capturas no alcanzan para G7, pero sirven de apoyo: correr en vivo `mvn test`, `cd frontend && npm test` y `cd recordatorios && npm test` |
| Todo | El servidor no levanta | Mostrar el arranque manual del ensayo; la salida guardada del smoke test es solo apoyo (G7 exige ejecución en vivo) |

## 4. Checklist de 5 minutos antes

1. `docker compose ps`: `wildfly` `healthy`, `db` `healthy`, `recordatorios` arriba; `curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/mediconecta/api/usuarios/profesionales` da `200`.
2. Base limpia (después del pre-flight se corrió `docker compose down -v && docker compose up -d`) y en el log de Node `Suscripcion durable activa…`.
3. Las tres pestañas de la SPA logueadas, Postman con el entorno seleccionado y `00 - Setup` corrida, y `$PACI`, `$PROF` y `$ADMIN` cargados en la terminal (no vacíos: `echo ${#PACI}`).
4. Sin propiedades de simulación: `docker compose exec -T wildfly /opt/jboss/wildfly/bin/jboss-cli.sh --connect ":read-children-names(child-type=system-property)"`.
5. GitHub Actions del tag, SonarCloud y `accesibilidad/README.md` abiertos; los PR #79 y #84 revisados: si alguno se mergeó, actualizar la sección "Pendiente de merge".
