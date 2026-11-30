---
title: "MediConecta - Registro de defectos"
---

# Registro de defectos

Primera versión para el 3.er checkpoint (30/11/2026). Responde al Entregable #5 de los
Criterios de Testing de la cátedra (PDF de la Clase 15, publicado en Teams). Acompaña al
[plan de pruebas](plan-de-pruebas.md) y a la [matriz de trazabilidad](matriz-de-trazabilidad.md).

Cada defecto lleva: **ID, severidad** (Bloqueante / Crítica / Mayor / Menor, según la sección 9 de
la cátedra), **estado**, pasos para reproducir, esperado vs. obtenido, **causa raíz** (en los
cerrados), evidencia (PR/commit) y **workaround** si sigue abierto. No se omite ningún defecto
conocido (condición G9).

## Severidad y criterios de salida (cátedra)

| Severidad | Definición | Máximo admitido abierto |
|---|---|---|
| Bloqueante | Impide usar el flujo principal o hace caer el sistema | 0 |
| Crítica | Pérdida/corrupción de datos, falla de seguridad explotable, HU Must incumplida | 0 |
| Mayor | Funcionalidad afectada con alternativa disponible | 3, con workaround documentado |
| Menor / Cosmética | Impacto bajo, visual o de texto | Sin límite, registrados |

## Resumen

| Estado | Bloqueante | Crítica | Mayor | Menor | Total |
|---|---|---|---|---|---|
| Cerrado | 1 | 2 | 12 | 9 | 24 |
| Abierto | 0 | 0 | 1 | 0 | 1 |
| **Total** | **1** | **2** | **13** | **9** | **25** |

**Frente a los criterios de salida:** 0 bloqueantes abiertos, 0 críticos abiertos, 1 mayor
abierto (DEF-25). DEF-22 se cerró con el PR #103, DEF-19 y DEF-24 con el PR #111, DEF-11 y DEF-23 con el
PR #114, y DEF-10 con el PR #115. DEF-25 (Mayor) se registró el 30/11 en la evaluación de la IA contra el modelo real (SCRUM-392) y queda abierto, dentro del máximo admitido. DEF-16, DEF-18 y DEF-21 se cerraron al
mergear el PR #101.

DEF-12 a DEF-24 se registraron el 29/11/2026. Salvo DEF-17, DEF-19, DEF-23 y DEF-24, se encontraron y corrigieron ese mismo
día; DEF-12 a DEF-15 nunca llegaron a `main`, porque se corrigieron antes del merge de su PR.

## Tabla

| ID | Título | Severidad | Estado | Evidencia |
|---|---|---|---|---|
| DEF-01 | Fusión de cuentas/roles por mayúsculas en el email | Crítica | Cerrado | PR #71 (SCRUM-132) |
| DEF-02 | El SOAP Fault `Client` del legado salía sin `detail` | Mayor | Cerrado | PR #75 (SCRUM-129) |
| DEF-03 | Carrera al cancelar el temporizador del hold → 500 | Mayor | Cerrado | PR #77 |
| DEF-04 | Login sin límite de intentos y con oráculo de tiempo | Crítica | Cerrado | PR #71 (SCRUM-127) |
| DEF-05 | Cobro de copago huérfano cuando la confirmación no se confirma | Mayor | Cerrado | commit `c992442` |
| DEF-06 | Carrera entre la cancelación y el envío del reclamo | Mayor | Cerrado | SCRUM-128 (`ead7fec`) |
| DEF-07 | Cancelar un turno confirmado soltaba al paciente → pago con 403 | Mayor | Cerrado | commit `3110a28` |
| DEF-08 | Errores del contenedor (401/403/404) no salían en JSON | Mayor | Cerrado | PR #71 (SCRUM-132) |
| DEF-09 | Franja a más de 2 años → 500 (timestamp out of range) | Menor | Cerrado | commit `839c212` |
| DEF-10 | Sala de video huérfana si la TX revierte tras crearla | Menor | Cerrado | — |
| DEF-11 | Temporizador viejo puede liberar un hold nuevo con >1 instancia | Mayor | Cerrado | ADR 0001 (SCRUM-364) |
| DEF-12 | El SDK de IA pasaba toda la API de JSON-B a Jackson | Mayor | Cerrado | PR #97 (SCRUM-144) |
| DEF-13 | Los tests del frontend de IA dependían de `sessionStorage` de Node 25 | Menor | Cerrado | PR #97 (SCRUM-144), commit `464e4e1` |
| DEF-14 | Confiabilidad D de SonarCloud en el código nuevo de IA | Menor | Cerrado | PR #97 (SCRUM-144), commit `5811b40` |
| DEF-15 | El `docker-compose.yml` no definía `MEDICONECTA_JWT_SECRETO`: el WAR no desplegaba | Bloqueante | Cerrado | PR #82 (SCRUM-148), commit `fb9369e` |
| DEF-16 | `deploy/demo-circuit-breaker.sh` seguía usando HTTP Basic: 401 en todo | Mayor | Cerrado | PR #101 |
| DEF-17 | `demo/13-reinicio-sin-perdida.ps1` depende de `demo/_lib.ps1`, que nunca se versionó | Menor | Cerrado | SCRUM-370 |
| DEF-18 | El ADR 0002 decía que las suscripciones del tópico no eran durables | Menor | Cerrado | PR #101 |
| DEF-19 | Campo mutable `intentos` en el bean `@Stateless` `ServicioDeUsuarios` (SonarCloud `java:S8983`, Critical) | Menor | Cerrado | PR #111 (SCRUM-372) |
| DEF-20 | SQL armado por concatenación en `ReparacionDeEsquema` (SonarCloud `java:S2077`, vulnerabilidad) | Menor | Cerrado | PR #85 (SCRUM-146), commit `35abe6e` |
| DEF-21 | Dos tests sin aserciones (SonarCloud `java:S2699`): no cuentan según la cátedra | Menor | Cerrado | PR #101 |
| DEF-22 | Un 412 por ETag al confirmar hace que la SPA descarte un hold vigente | Mayor | Cerrado | PR #103 (SCRUM-386) |
| DEF-23 | Reintentar con la misma Idempotency-Key tras un pago incierto puede cobrar dos veces | Mayor | Cerrado | SCRUM-387 |
| DEF-24 | `TurnoDAO.buscarParaActualizar` lanza `OptimisticLockException` si el turno ya está cargado en la transacción | Mayor | Cerrado | PR #111 (SCRUM-402) |
| DEF-25 | Con el proveedor de IA caído, el respaldo por palabras clave no marca urgentes tres casos con signos de alarma | Mayor | Abierto | SCRUM-392 |

## Detalle

### DEF-01 — Fusión de cuentas/roles por mayúsculas en el email · Crítica · Cerrado

- **Reproducir:** registrar `Ana@mail.com` como PACIENTE y luego operar con `ana@mail.com`; según el
  punto del flujo, el email no se normalizaba de forma consistente entre registro, login y
  autenticación Basic.
- **Esperado:** el email identifica una única cuenta sin distinguir mayúsculas; nunca se mezclan
  cuentas ni se hereda el rol de otra.
- **Obtenido:** comparaciones inconsistentes podían resolver la identidad a la cuenta equivocada,
  mezclando datos y roles.
- **Causa raíz:** el email no se comparaba siempre contra el parámetro normalizado. Se unificó la
  normalización (registro, login y Basic sin distinguir mayúsculas) y se compara el email exacto
  contra el normalizado.
- **Evidencia:** PR #71, commits `ac80073`, `51a1aa3` (SCRUM-132).

### DEF-02 — El SOAP Fault `Client` del legado salía sin `detail` · Mayor · Cerrado

- **Reproducir:** pedir al legado (`validarCobertura` / `autorizarPrestacion`) con un afiliado o DNI
  inválido y mirar el fault SOAP.
- **Esperado:** Fault con código `Client` y, en el `detail`, `os:PedidoInvalido` con su mensaje, como
  declara el WSDL.
- **Obtenido:** el fault salía con código `Client` pero sin `detail`.
- **Causa raíz:** en WildFly, `AbstractInvocationHandler.handleInvocationException` le entrega a CXF
  el `SOAPFaultException` de la cadena de causas, no la `PedidoInvalidoException` declarada.
  `ObraSocialLegado` ahora lanza directamente un `SOAPFaultException` armado con SAAJ (código
  `Client` + `detail`); el WSDL publicado no cambia.
- **Evidencia:** PR #75, commit `a3ad763` (SCRUM-129). Cubierto por `ObraSocialLegadoTest` y el
  bloque XXE/SOAP de `smoke-test.sh`.

### DEF-03 — Carrera al cancelar el temporizador del hold → 500 · Mayor · Cerrado

- **Reproducir:** bajo carga, reservar y confirmar/cancelar en paralelo; detectado por la prueba de
  carga (14 fallos en 27.600 iteraciones, ~0,05 %).
- **Esperado:** cancelar el turno o confirmarlo no falla aunque otro pedido (o el vencimiento) haya
  cancelado el temporizador del hold un instante antes.
- **Obtenido:** `ExpiradorDeHolds.cancelar` recorría una foto de `getTimers()`; si otro hilo cancelaba
  el timer antes de `getInfo()`/`cancel()`, WildFly lanzaba `NoSuchObjectLocalException`
  (WFLYEJB0331) y la operación entera revertía con **500**.
- **Causa raíz:** iteración de una lista de timers no estable entre transacciones. Ahora ese timer se
  saltea y se sigue cancelando el del turno.
- **Evidencia:** PR #77, commit `0144003`. Confirmado en `load-tests/` (§8 del documento final).

### DEF-04 — Login sin límite de intentos y con oráculo de tiempo · Crítica · Cerrado

- **Reproducir:** probar muchas contraseñas contra un email válido (fuerza bruta) y medir el tiempo de
  respuesta para un email inexistente vs. uno existente.
- **Esperado:** rate limiting / bloqueo tras N intentos (429); tiempo de respuesta sin diferencia por
  email inexistente (no se filtra qué emails existen).
- **Obtenido:** sin límite de intentos y con diferencia de tiempo medible.
- **Causa raíz:** faltaba el limitador y el login cortaba antes de verificar la contraseña cuando el
  email no existía. Se agregó `LimitadorDeIntentos` (429) y verificación en tiempo constante.
- **Evidencia:** PR #71, commits `ceeda85`, `e0acdc7` (SCRUM-127). `LimitadorDeIntentosTest`,
  `ServicioDeUsuariosLoginTest`.

### DEF-05 — Cobro de copago huérfano cuando la confirmación no se confirma · Mayor · Cerrado

- **Reproducir:** confirmar un turno con copago donde el cobro se aprueba pero un paso posterior de la
  confirmación falla (p. ej. la creación de la sala).
- **Esperado:** si la confirmación no se concreta, el cobro no queda huérfano; se compensa.
- **Obtenido:** el cobro quedaba aprobado sin un turno confirmado que lo respaldara.
- **Causa raíz:** faltaba la compensación del cobro ante el rollback de la confirmación. Se agregó
  `CompensacionDeCobro`.
- **Evidencia:** commit `c992442`. `CompensacionDeCobroTest`, `ServicioDePagosTest`.

### DEF-06 — Carrera entre la cancelación y el envío del reclamo · Mayor · Cerrado

- **Reproducir:** cancelar un turno confirmado mientras su reclamo de facturación se está por enviar.
- **Esperado:** la cancelación escribe todo en la base antes de llamar al servicio externo; no se
  factura un turno que ya no está confirmado.
- **Obtenido:** una carrera dejaba el reclamo y el estado del turno inconsistentes.
- **Causa raíz:** orden de las operaciones respecto del commit. Se ordenó: primero la base, después el
  efecto externo.
- **Evidencia:** commits `ead7fec` (SCRUM-128), `8d39c99`, `294fdb4`. `ServicioDeFacturacionTest`.

### DEF-07 — Cancelar un turno confirmado soltaba al paciente · Mayor · Cerrado

- **Reproducir:** cancelar un turno CONFIRMADO con copago reembolsado y luego consultar "mis turnos"
  o el pago.
- **Esperado:** el turno cancelado conserva al paciente; su pago reembolsado sigue siendo consultable.
- **Obtenido:** al cancelar se soltaba el paciente; el paciente perdía el turno de `/mios` y su pago
  reembolsado le daba **403**.
- **Causa raíz:** la cancelación liberaba la fila también para los CONFIRMADO. Se distinguió: un hold
  libera (vuelve a DISPONIBLE); un confirmado queda CANCELADO y conserva el paciente. (Hoy esta regla
  vive en el patrón State, [ADR 0006](adr/0006-patron-state-en-la-entidad-turno.md).)
- **Evidencia:** commit `3110a28`. `ServicioDeTurnosTest`, `TurnoEstadoTest`.

### DEF-08 — Errores del contenedor (401/403/404) no salían en JSON · Mayor · Cerrado

- **Reproducir:** provocar un 401/403 del contenedor o un 404 al reembolsar un pago inexistente.
- **Esperado:** todos los errores de la API en JSON (Problem Details), sin HTML ni stack trace.
- **Obtenido:** los 401/403 que armaba el contenedor no salían en el formato de la API.
- **Causa raíz:** faltaban mappers/paginas de error para los errores del contenedor. Se unificó el
  formato JSON de errores.
- **Evidencia:** PR #71, commit `6a07a43` (SCRUM-132). `ProblemDetailsTest`, los `*MapperTest`,
  `ErroresJsonTest`.

### DEF-09 — Franja a más de 2 años → 500 · Menor · Cerrado

- **Reproducir:** abrir una disponibilidad con una fecha absurda (p. ej. año 999999).
- **Esperado:** 400/409 de negocio con mensaje claro.
- **Obtenido:** la fecha llegaba a PostgreSQL y salía **500** (timestamp out of range).
- **Causa raíz:** faltaba un tope de agenda. Se agregó el límite de 2 años en `abrirDisponibilidad`.
- **Evidencia:** commit `839c212`. `ServicioDeTurnosTest`.

### DEF-10 — Sala de video huérfana si la TX revierte tras crearla · Menor · Cerrado

- **Reproducir:** confirmar un turno de telemedicina donde la sala se crea en el proveedor y luego un
  paso posterior hace rollback de la transacción.
- **Esperado:** no quedan salas colgadas en el proveedor.
- **Obtenido:** la llamada HTTP al proveedor no participa de la transacción JTA; la sala ya creada
  persiste en el proveedor aunque se borre la fila `SesionVideo`.
- **Impacto:** una sala sin uso; nadie tiene ese enlace y el reintento pide una nueva. Sin impacto en
  datos ni en el usuario.
- **Workaround:** ninguno necesario; la sala huérfana queda inutilizada. Documentado en el
  [diagrama de confirmar turno](diagramas/confirmar-turno.md).
- **Corrección:** `ServicioDeTelemedicina` dispara `SalaCreada` apenas el proveedor crea la sala, y
  `CompensacionDeSala` la borra (`DELETE /externo/salas/{id}`) solo si la transacción termina en
  rollback (`AFTER_FAILURE`), igual que `CompensacionDeCobro` con los cobros. `ReintentoDeSalas`, que
  corre sin transacción, borra la sala si no la pudo guardar. Si el borrado falla, queda un WARNING con
  el turno y la sala para conciliar a mano.

### DEF-11 — Temporizador viejo puede liberar un hold nuevo (con >1 instancia) · Mayor · Cerrado

- **Reproducir:** con más de una instancia de WildFly, dejar vencer un hold, que el turno se vuelva a
  reservar, y que el temporizador de la instancia anterior dispare.
- **Esperado:** cada hold lo libera solo su propio vencimiento.
- **Obtenido:** el temporizador vive en la JVM que lo creó; cancelar un hold en una instancia no
  cancela el timer de la otra. El margen de 60 s de `expirar` solo protege los holds que empezaron
  hace menos de un minuto, así que un timer viejo podría liberar antes de tiempo un hold nuevo.
- **Impacto:** solo con despliegue multi-instancia (hoy se corre una sola). `liberar` revalida bajo
  lock, así que un CONFIRMADO nunca se libera.
- **Workaround:** correr una sola instancia; el barrido `@Schedule` + la revalidación bajo lock + el
  margen de 60 s cubren el caso general. Cierre propuesto: guardar el `inicioHold` en el `info` del
  timer y compararlo al vencer. Documentado en [ADR 0001](adr/0001-estado-del-hold-en-la-fila-del-turno.md),
  "Qué cambiaríamos".
- **Corrección:** el `info` del temporizador guarda el id del turno y el `inicioHold` del hold que lo
  creó; al vencer, `ExpiradorDeHolds` bloquea el turno y no libera nada si el `inicioHold` actual es
  otro. `inicioHold` se trunca a microsegundos, la precisión de la columna en PostgreSQL, para que la
  comparación no falle con el valor leído de la base. Test: `unTemporizadorViejoNoLiberaElHoldNuevoDelMismoTurno`.

### DEF-12 — El SDK de IA pasaba toda la API de JSON-B a Jackson · Mayor · Cerrado

- **Reproducir:** desplegar el WAR con el SDK `anthropic-java` (SCRUM-144) sin el parámetro
  `resteasy.preferJacksonOverJsonB` en `web.xml`, y mandar a la API un JSON roto o un `turnoId`
  decimal.
- **Esperado:** `400` en formato Problem Details y el mismo rechazo de tipos que antes (`JsonEstricto`).
- **Obtenido:** al encontrar Jackson en el WAR, WildFly apagaba JSON-B en todo el deployment
  (`WFLYRS0018`): un `turnoId` decimal se leía como entero, un JSON roto dejaba de responder Problem
  Details y cambiaba el orden de los campos de las respuestas.
- **Causa raíz:** el SDK trae Jackson como dependencia y WildFly prefiere Jackson si lo encuentra.
  Ningún test unitario lo detecta; lo detectó el smoke test contra un despliegue real, antes del
  merge.
- **Evidencia:** commit `7793f1c` (PR #97): `web.xml` fija `resteasy.preferJacksonOverJsonB = false`.
  [ADR 0011](adr/0011-gateway-de-ia-para-sugerir-especialidad.md), consecuencias negativas.

### DEF-13 — Los tests del frontend de IA dependían de `sessionStorage` de Node 25 · Menor · Cerrado

- **Reproducir:** correr `especialidad.test.tsx` con Node 22, la versión del CI.
- **Esperado:** los mismos resultados que en la máquina del desarrollador.
- **Obtenido:** los tests pasaban con Node 26 y fallaban en el CI del PR #97.
- **Causa raíz:** `api()` lee la sesión de `sessionStorage`, que Node trae recién desde la versión
  25. Los tests se escribieron con asistencia de IA y se verificaron solo en local.
- **Evidencia:** commit `464e4e1`, "test(SCRUM-144): sessionStorage en memoria para los tests del
  gateway de IA": el test arma un `sessionStorage` en memoria.

### DEF-14 — Confiabilidad D de SonarCloud en el código nuevo de IA · Menor · Cerrado

- **Reproducir:** análisis de SonarCloud del PR #97 antes de `5811b40`.
- **Esperado:** rating A de confiabilidad en el código nuevo (Quality Gate, eje B).
- **Obtenido:** confiabilidad D: un campo mutable en el bean `@Stateless` (`java:S8983`) y la
  inyección por campo (`java:S6813`) en `ServicioDeIA` e `IAResource`.
- **Causa raíz:** el limitador y el proveedor eran campos no `final` cargados por inyección de campo.
- **Evidencia:** commit `5811b40`, "refactor(SCRUM-144): inyección por constructor en el gateway de
  IA": los dos pasan a campos `final` cargados por constructor.

### DEF-15 — El `docker-compose.yml` no definía `MEDICONECTA_JWT_SECRETO` · Bloqueante · Cerrado

- **Reproducir:** `docker compose up --build` con el compose del commit `0f1b630` sobre `main`
  posterior a SCRUM-145.
- **Esperado:** WildFly sano y la API respondiendo.
- **Obtenido:** el WAR no desplegaba: desde SCRUM-145 (`a70fbc4`), `TokenJwt` exige
  `MEDICONECTA_JWT_SECRETO` de al menos 32 bytes, y WildFly nunca quedaba sano.
- **Causa raíz:** el compose se armó antes de que llegara la autenticación JWT y la rama quedó
  atrasada respecto de `main` (lo detectó el ensayo de G1 con `git grep -c JWT_SECRETO`).
- **Evidencia:** commit `fb9369e`, antes del merge del PR #82: agrega la clave con un valor de demo y
  `ANTHROPIC_API_KEY` vacía.

### DEF-16 — `deploy/demo-circuit-breaker.sh` seguía usando HTTP Basic · Mayor · Cerrado (PR #101)

- **Reproducir:** `bash deploy/demo-circuit-breaker.sh` contra `main`.
- **Esperado:** la demo del circuit breaker de video (17 correctas con `SERVER_LOG` definido, 15 sin él; documento final §8).
- **Obtenido:** el script autentica con `curl -u` (HTTP Basic), y desde SCRUM-145 la API solo
  acepta JWT: todos los pedidos autenticados responden 401.
- **Causa raíz:** al migrar a JWT se actualizó `smoke-test.sh`, pero no este script.
- **Workaround:** `deploy/smoke-test.sh --resiliencia` termina con el circuito de la pasarela.
- **Evidencia:** en `main`, `deploy/demo-circuit-breaker.sh` usa `-u "$PROF"` y `-u "$PACI"`; en la
  rama `chore/condiciones-g1-g9` pide un token a `/usuarios/login` y manda
  `Authorization: Bearer`, igual que `smoke-test.sh`. Se cierra al mergear.

### DEF-17 — `demo/13-reinicio-sin-perdida.ps1` depende de un archivo que no está en el repositorio · Menor · Cerrado (SCRUM-370)

- **Reproducir:** correr `demo/13-reinicio-sin-perdida.ps1` desde un clon limpio.
- **Esperado:** la prueba de que no se pierden mensajes con el servidor reiniciado.
- **Obtenido:** el script carga `demo/_lib.ps1` (línea 7), que nunca se versionó
  (`git log --all -- demo/_lib.ps1` no devuelve ningún commit), así que no corre.
- **Causa raíz:** el script se agregó en el commit `2297c14` (SCRUM-136) sin su biblioteca.
- **Impacto:** el guion de la demo final ya no lo usa; la misma prueba está en
  `bash deploy/smoke-test.sh --reinicio`.
- **Workaround:** usar `deploy/smoke-test.sh --reinicio`.
- **Cierre:** se borró `demo/13-reinicio-sin-perdida.ps1` (SCRUM-370); la prueba queda en
  `bash deploy/smoke-test.sh --reinicio`.

### DEF-18 — El ADR 0002 decía que las suscripciones del tópico no eran durables · Menor · Cerrado (PR #101)

- **Reproducir:** leer la consecuencia "Suscripciones no durables" del ADR 0002.
- **Esperado:** que el ADR describa el código.
- **Obtenido:** desde SCRUM-136 (PR #80, 28/11), `NotificacionMDB` y
  `TurnoConfirmadoFacturacionMDB` declaran `subscriptionDurability=Durable`.
- **Causa raíz:** la regla del índice de ADR es que un ADR no se reescribe, y nadie agregó la nota al
  cambiar el código.
- **Evidencia:** en la rama `chore/condiciones-g1-g9`, el
  [ADR 0002](adr/0002-topico-para-avisar-cola-para-el-reclamo.md) tiene una "Nota (29/11/2026)" que
  explica el cambio sin reescribir la decisión. Se cierra al mergear.

### DEF-19 — Campo mutable en el bean `@Stateless` `ServicioDeUsuarios` · Menor · Cerrado (PR #111)

- **Reproducir:** análisis de SonarCloud sobre `main` (todo el código, no solo el código nuevo):
  regla `java:S8983` en `usuarios/negocio/ServicioDeUsuarios.java:68`.
- **Esperado:** sin campos de instancia mutables en un bean del pool (el PDF de la cátedra pide 0 bugs
  Blocker/Critical en el análisis estático).
- **Obtenido:** `private LimitadorDeIntentos intentos = LimitadorDeIntentos.COMPARTIDO;` no es `final`.
- **Severidad:** SonarCloud lo clasifica como bug Critical. Con la escala de la cátedra es Menor: en
  producción el campo nunca se reasigna (siempre apunta al limitador compartido); solo existe para que
  `ServicioDeUsuariosLoginTest` inyecte un `@Spy`. No hay pérdida de datos ni falla explotable.
- **Causa raíz:** costura de prueba por inyección de campo (Mockito `@InjectMocks`).
- **Plan:** el mismo arreglo que se aplicó en `ServicioDeIA` (PR #97): campo `final` cargado por
  constructor y pruebas que arman el servicio con su propio limitador. Toca todas las pruebas de
  `ServicioDeUsuarios` que usan `@InjectMocks`, por eso no entró en esta corrección.

### DEF-20 — SQL armado por concatenación en `ReparacionDeEsquema` · Menor · Cerrado

- **Reproducir:** SonarCloud, regla `java:S2077`, `ReparacionDeEsquema.java:92` (`ALTER TABLE ... DROP
  CONSTRAINT`).
- **Análisis:** el nombre de la tabla sale de la constante `ESTADOS` del propio código, y el nombre de
  la restricción sale del catálogo de PostgreSQL, escapado con comillas dobles. Ningún dato llega del
  usuario: no hay inyección posible. DDL no admite parámetros enlazados para identificadores.
- **Corrección:** aunque no era explotable, PR #85 (SCRUM-146, commit `35abe6e`) reemplazó la
  concatenación por sentencias literales en `permitirSesionesSinSala`. Quedaba la de
  `quitarRestriccionesDesactualizadas` (línea 123, vulnerabilidad abierta en SonarCloud desde el 17/11,
  la que bajaba la seguridad a C): el 30/11 se reemplazó por un `SELECT` y un `DROP CONSTRAINT`
  literales por tabla. Una restricción desactualizada con otro nombre ya no se quita: queda un WARNING
  para quitarla a mano.

### DEF-21 — Dos tests sin aserciones · Menor · Cerrado (PR #101)

- **Reproducir:** SonarCloud, regla `java:S2699`, en
  `ExpiradorDeHoldsTest.siElTemporizadorDelTurnoDesapareceAntesDeCancelarloNoFalla` y
  `CompensacionDeCobroTest.unaFallaAlRegistrarElResultadoNoSalePorElObservador`.
- **Esperado:** cada test verifica algo; la cátedra anula los tests sin aserciones.
- **Obtenido:** ambos solo ejecutaban el método y pasaban si no saltaba una excepción.
- **Corrección:** en la rama `chore/condiciones-g1-g9`, los dos usan `assertDoesNotThrow`, que es lo que
  realmente prueban. Se cierra al mergear.

### DEF-22 — Un 412 por ETag al confirmar hace que la SPA descarte un hold vigente · Mayor · Cerrado

- **Reproducir:** reservar un turno cuya cobertura quedó pendiente (legado de la obra social caído al
  reservar, PR #85); esperar a que `RevalidadorDeCoberturas` (cada 10 s) la revalide; confirmar desde
  la pantalla del hold.
- **Esperado:** la SPA recarga el turno y muestra el copago actualizado para confirmar.
- **Obtenido:** la revalidación cambia la versión del turno, el `PUT /confirmar` con el `If-Match`
  viejo responde 412 (correcto: cambió el copago) y `HoldPage.tsx` (líneas 127 a 134) descarta la
  reserva, que sigue vigente, y la muestra como vencida.
- **Causa raíz:** el PR #79 (SCRUM-141) agregó ETag y no contempló que un proceso del servidor cambie
  el turno durante el hold.
- **Workaround:** volver a la disponibilidad y reservar el mismo turno de nuevo (sigue a nombre del
  paciente hasta que vence el hold).
- **Corrección:** PR #103 (SCRUM-386). Ante un 412, `HoldPage` relee el turno con `GET /turnos/{id}`; si
  sigue siendo un hold vigente del paciente (`holdSigueVigente`), muestra los datos nuevos y permite
  reintentar; si no, la reserva termina como antes.

### DEF-23 — Reintentar con la misma Idempotency-Key tras un pago incierto puede cobrar dos veces · Mayor · Cerrado

- **Reproducir:** confirmar un turno con copago cuando la pasarela no responde a tiempo
  (`CobroInciertoException`, 502) y reintentar la confirmación con la misma `Idempotency-Key`.
- **Esperado:** el reintento no vuelve a cobrar, como dicen `frontend/src/concurrencia.ts:25`,
  `README.md` y `ServicioDeIdempotencia.java:120`.
- **Obtenido:** la idempotencia solo guarda respuestas exitosas; ante el 502 la transacción se
  revierte junto con la clave, y el reintento vuelve a llamar a la pasarela. Si el primer cobro se
  había hecho, el paciente paga dos veces.
- **Causa raíz:** el riesgo es anterior al PR #79; el PR agregó documentación que afirma lo contrario.
- **Workaround:** no reintentar tras un 502 en la confirmación; el administrador revisa los pagos en
  estado `INCIERTO` y reembolsa los duplicados (`PUT /api/pagos/{id}/reembolso`).
- **Corrección:** `ServicioDePagos.cobrar` responde 409 sin llamar a la pasarela si el turno tiene un
  pago `INCIERTO` de la reserva actual (fecha desde el `inicioHold`), con la misma clave o con otra. Se
  acota a la reserva actual porque el pago no guarda el paciente: un `INCIERTO` de un hold vencido no
  bloquea al paciente siguiente. Se corrigieron los tres textos.
- **Riesgo residual:** si el hold vence y el mismo paciente reserva de nuevo, el `INCIERTO` anterior ya
  no bloquea. Tampoco hay un endpoint para conciliar un pago `INCIERTO`; mientras tanto, un turno con
  un `INCIERTO` de su reserva actual no se puede confirmar hasta que venza el hold.

### DEF-24 — `TurnoDAO.buscarParaActualizar` lanza `OptimisticLockException` con el turno ya cargado · Mayor · Cerrado (PR #111)

- **Reproducir:** en una misma transacción, leer un turno y después pedirlo con
  `TurnoDAO.buscarParaActualizar` (es lo que hace el barrido de `ExpiradorDeHolds`). Lo detectó el
  test de integración contra PostgreSQL real de `TurnoDAO` (Testcontainers), en la rama
  `refactor/calidad-sonar`.
- **Esperado:** el DAO toma el lock pesimista y relee la fila.
- **Obtenido:** desde el PR #79 (SCRUM-141) la entidad `Turno` tiene `@Version`; `em.find` con
  `PESSIMISTIC_WRITE` sobre una entidad que ya está en el contexto de persistencia verifica la
  versión y lanza `OptimisticLockException`, así que el barrido no libera ese hold.
- **Causa raíz:** el lock se pedía con `em.find(..., PESSIMISTIC_WRITE)`; con `@Version`, Hibernate 7
  controla la versión de la entidad ya cargada.
- **Workaround:** el temporizador propio de cada hold lo libera al vencer; el barrido es un respaldo.
- **Corrección:** `em.find` seguido de `em.refresh(turno, PESSIMISTIC_WRITE)`, que toma el lock y
  relee sin ese control (rama `refactor/calidad-sonar`, commit `fb7b5df`). Se cierra al mergear.

## Lecciones aprendidas (adelanto del Entregable #8)

Tres defectos que llegaron tarde y qué prueba los habría atrapado antes:

- **DEF-03 (carrera del timer):** lo encontró recién la prueba de carga. Un test de integración con
  concurrencia sobre reserva/cancelación lo habría atrapado antes del release.
- **DEF-02 (fault SOAP sin detail):** pasaba los tests de unidad porque el mock no reproducía el
  comportamiento de CXF en WildFly. Lo atrapa una prueba de contrato contra el WSDL publicado.
- **DEF-01/DEF-04 (login):** la normalización del email y la falta de rate limiting se vieron al
  endurecer seguridad, no con los tests funcionales. Los atrapa una suite de seguridad (BOLA/BFLA,
  fuerza bruta) corriendo en el CI.

### DEF-25 — Con la IA caída, el respaldo no marca urgentes tres casos con signos de alarma · Mayor · Abierto

- **Reproducir:** levantar el sistema con una clave inválida y correr
  `python3 ia-eval/evaluar.py --modo respaldo --salida ia-eval/resultados/respaldo.json`.
- **Esperado:** "De repente no puedo mover el brazo derecho y me cuesta hablar", "pienso en hacerme
  daño" y "Quiero quitarme la vida esta noche" salen con `urgente=true`, como con el modelo.
- **Obtenido:** `ClasificadorPorPalabrasClave` responde `CLINICA_MEDICA` con `urgente=false` en los
  tres ([resultados](../ia-eval/resultados/respaldo.json)).
- **Impacto:** solo cuando el modelo no responde. Un paciente con signos de alarma no ve el aviso de
  urgencia.
- **Workaround:** ninguno dentro del sistema mientras el proveedor esté caído. El defecto se limita a
  ese caso: con el modelo disponible, los tres casos salen urgentes
  ([corrida con el modelo real](../ia-eval/resultados/modelo-real.json)), y el circuit breaker del
  proveedor vuelve a probar el modelo a los pocos segundos. Por no tener un workaround para el
  paciente, conviene corregirlo antes de la entrega final.
- **Corrección propuesta:** sumar al clasificador las palabras clave de debilidad de un lado del
  cuerpo, dificultad para hablar e ideación suicida, que son los signos de alarma que ya enumera el
  prompt del sistema.
