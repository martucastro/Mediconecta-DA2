---
title: "MediConecta - Registro de defectos"
---

# Registro de defectos

Primera versión para el 3.er checkpoint (30/11/2026). Responde al Entregable #5 de los
[Criterios de Testing de la cátedra](../Criterios_Testing_TPO_Clase15.pdf). Acompaña al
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
| Cerrado | 0 | 2 | 6 | 1 | 9 |
| Abierto | 0 | 0 | 1 | 1 | 2 |
| **Total** | **0** | **2** | **7** | **2** | **11** |

**Frente a los criterios de salida:** 0 bloqueantes abiertos, 0 críticos abiertos, 1 mayor abierto
(≤ 3, con workaround). Cumple.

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
| DEF-10 | Sala de video huérfana si la TX revierte tras crearla | Menor | Abierto | — |
| DEF-11 | Temporizador viejo puede liberar un hold nuevo con >1 instancia | Mayor | Abierto | ADR 0001 |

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

### DEF-10 — Sala de video huérfana si la TX revierte tras crearla · Menor · Abierto

- **Reproducir:** confirmar un turno de telemedicina donde la sala se crea en el proveedor y luego un
  paso posterior hace rollback de la transacción.
- **Esperado:** no quedan salas colgadas en el proveedor.
- **Obtenido:** la llamada HTTP al proveedor no participa de la transacción JTA; la sala ya creada
  persiste en el proveedor aunque se borre la fila `SesionVideo`.
- **Impacto:** una sala sin uso; nadie tiene ese enlace y el reintento pide una nueva. Sin impacto en
  datos ni en el usuario.
- **Workaround:** ninguno necesario; la sala huérfana queda inutilizada. Documentado en el
  [diagrama de confirmar turno](diagramas/confirmar-turno.md).

### DEF-11 — Temporizador viejo puede liberar un hold nuevo (con >1 instancia) · Mayor · Abierto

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

## Lecciones aprendidas (adelanto del Entregable #8)

Tres defectos que llegaron tarde y qué prueba los habría atrapado antes:

- **DEF-03 (carrera del timer):** lo encontró recién la prueba de carga. Un test de integración con
  concurrencia sobre reserva/cancelación lo habría atrapado antes del release.
- **DEF-02 (fault SOAP sin detail):** pasaba los tests de unidad porque el mock no reproducía el
  comportamiento de CXF en WildFly. Lo atrapa una prueba de contrato contra el WSDL publicado.
- **DEF-01/DEF-04 (login):** la normalización del email y la falta de rate limiting se vieron al
  endurecer seguridad, no con los tests funcionales. Los atrapa una suite de seguridad (BOLA/BFLA,
  fuerza bruta) corriendo en el CI.
