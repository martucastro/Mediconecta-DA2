---
title: "MediConecta - Matriz de trazabilidad"
---

# Matriz de trazabilidad

Primera versión para el 3.er checkpoint (30/11/2026). Responde al Entregable #2 de los
Criterios de Testing de la cátedra (PDF de la Clase 15, publicado en Teams): cada historia de usuario
con sus criterios de aceptación, el o los tests automatizados que la cubren (clase o archivo) y su
estado. Acompaña al [plan de pruebas](plan-de-pruebas.md) y al [registro de defectos](registro-de-defectos.md).

Las HU y sus criterios salen de [documentacion-funcional.md](documentacion-funcional.md); los tests,
de `src/test`, `frontend/src` y de los scripts de `deploy/`. Toda HU del alcance tiene al menos un
test asociado, o figura explícitamente como **"sin cobertura automatizada"**.

## Convenciones

- **MoSCoW:** Must / Should / Could. Ninguna HU "Must" puede tener un criterio fallando al cierre.
- **Estado de cobertura:** **Cubierta** (unitario + integración), **Parcial** (unitario, falta E2E o
  integración real), **Sin cobertura automatizada** (solo manual o pendiente).
- Los nombres de método de los tests describen el escenario (feliz / alternativo / error); acá se
  cita la clase, que es la unidad de trazabilidad pedida ("ruta/clase").

## Resumen

| Métrica | Valor |
|---|---|
| HU en alcance | 31 (las 30 de la documentación funcional y la sugerencia de especialidad, SCRUM-144) |
| HU con al menos un test automatizado | 31 |
| HU sin cobertura automatizada | 0 |
| Clases de test backend (JUnit) | 63 (581 pruebas; CI sobre `main` en `5dee829`, 29/11/2026) |
| Archivos de test SPA (Vitest) | 7 (77 pruebas, misma corrida) |
| Suites `recordatorios` (Jest) | 3 (27 pruebas, misma corrida) |
| Specs E2E (Playwright, SCRUM-388) | 5 archivos, 7 escenarios, contra `docker compose` |

## Paciente

| HU | Criterios de aceptación (feliz / alternativo / error) | Tests automatizados | MoSCoW | Estado |
|---|---|---|---|---|
| Registrarme en la plataforma | Alta pública con rol PACIENTE (200) · rol elevado solo si lo pide un ADMINISTRADOR · email duplicado → 400; contraseña con hash, nunca en texto plano | `ServicioDeUsuariosTest`, `ServicioDeUsuariosRegistroLoginTest`, `UsuariosResourceTest`, `PasswordUtilTest` | Must | Cubierta |
| Iniciar sesión | Credenciales correctas → 200 + JWT · credenciales malas o usuario inexistente → 401 sin distinguir cuál · exceso de intentos → 429 | `ServicioDeUsuariosLoginTest`, `LimitadorDeIntentosTest`, `TokenJwtTest`, `AutenticacionJwtTest` | Must | Cubierta |
| Consultar la disponibilidad de un profesional | Autenticado ve solo turnos DISPONIBLE del profesional · anónimo → 401 | `ServicioDeTurnosTest`, `TurnosResourceTest`, `TurnoDAOTest` | Must | Cubierta |
| Reservar un turno (hold temporal) | DISPONIBLE → EN_HOLD con `inicioHold` · hold vence solo a los 5 min · reservar uno no DISPONIBLE → 409 · solo PACIENTE | `ServicioDeTurnosTest`, `TurnoEstadoTest`, `ExpiradorDeHoldsTest`, `CoberturaEnLaReservaTest` | Must | Cubierta |
| Confirmar un turno reservado | Solo el dueño del hold confirma · EN_HOLD → CONFIRMADO + evento `TurnoConfirmado` · ajeno → 403 · ya confirmado o vencido → 409 | `ServicioDeTurnosTest`, `TurnoEstadoTest`, `CobroAlConfirmarTest`, `SalaAlConfirmarTest`, `TurnoConfirmadoFacturacionMDBTest` | Must | Cubierta |
| Cancelar un turno | Solo el dueño cancela · EN_HOLD → DISPONIBLE (libera) · CONFIRMADO → CANCELADO (conserva paciente) · DISPONIBLE/CANCELADO → 409 | `ServicioDeTurnosTest`, `TurnoEstadoTest`, `SalaAlCancelarTest` | Must | Cubierta |
| Consultar mi propia historia clínica | PACIENTE lee solo la suya (compara `pacienteId` vs principal) · ajena → 403 · PROFESIONAL/ADMIN leen cualquiera | `ServicioDeHistoriaClinicaAutorizacionTest`, `ServicioDeHistoriaClinicaTest`, `HistoriaClinicaResourceTest` | Must | Cubierta |
| Pagar el copago de un turno | El pago se persiste primero en TX propia · si la pasarela no responde, queda registrado con el estado correcto · sin endpoint propio (dentro de confirmar) | `ServicioDePagosTest`, `CobroAlConfirmarTest`, `PasarelaDePagoRestClientTest` | Must | Cubierta |
| Consultar el estado de mi pago | PACIENTE solo ve pagos de turnos propios · ajeno → 403 · PROFESIONAL/ADMIN ven cualquiera | `ServicioDePagosAccesoTest`, `ServicioDePagosTest`, `PagosResourceTest` | Should | Cubierta |
| Ver que mi cobertura se valide al reservar | `CoberturaEnLaReserva` observa `TurnoEnReserva` y completa cobertura y copago · legado caído → 503 (no reserva como particular en silencio) · sin afiliación → particular | `CoberturaEnLaReservaTest`, `ServicioDeObrasSocialesTest`, `ObraSocialLegadoTest`, `SistemaDeObraSocialSoapTest` | Must | Cubierta |
| Ver sólo mis propios turnos | PACIENTE ve sus EN_HOLD/CONFIRMADO · PROFESIONAL ve su agenda con `?fecha=` · ADMIN → 403 | `ServicioDeTurnosTest`, `TurnoDTOTest` | Should | Cubierta |
| Recibir una notificación al confirmarse mi turno | `NotificacionMDB` es 2.º suscriptor del tópico · idempotente por `turnoId` · `GET /mias` solo PACIENTE | `ServicioDeNotificacionesTest`, `NotificacionMDBTest` | Should | Cubierta |
| Que se me cobre el copago al confirmar | `CobroAlConfirmar` cobra `copago` con el token del PUT · sin copago, confirma sin cobrar · pasarela 502 o rechazo 409 → confirmación revierte, turno sigue EN_HOLD | `CobroAlConfirmarTest`, `ServicioDeTurnosTest`, `CompensacionDeCobroTest` | Must | Cubierta |
| Recibir una sugerencia de especialidad según mis síntomas (SCRUM-144, [ADR 0011](adr/0011-gateway-de-ia-para-sugerir-especialidad.md)) | Síntomas de 1 a 1000 caracteres → 200 con una especialidad de la lista, `urgente`, `explicacion` y `fuente` · vacíos o más de 1000 → 400 · más de 10 consultas en 10 min → 429 · signos de alarma → `urgente: true` · sin clave, timeout, error, rechazo, circuito abierto o salida inválida → clasificador de respaldo con `fuente: RESPALDO` · solo PACIENTE (profesional → 403, sin token → 401) · `/profesionales?especialidad=` filtra; valor desconocido → 400 · la SPA filtra los profesionales, alerta guardia/107 si es urgente y avisa que la sugerencia del respaldo es aproximada | `ServicioDeIATest`, `GuardrailDeSalidaTest`, `ClasificadorPorPalabrasClaveTest`, `ProveedorDeIAClaudeTest`, `IAResourceTest`, `ServicioDeUsuariosEspecialidadTest`, `UsuariosResourceTest`, `ProfesionalDTOTest`; SPA: `especialidad.test.tsx`; `deploy/smoke-test.sh` (200, 400, 403 y 401 de `/ia/especialidad`) | Must | Cubierta |

## Profesional de salud

| HU | Criterios de aceptación | Tests automatizados | MoSCoW | Estado |
|---|---|---|---|---|
| Iniciar sesión | Mismo mecanismo (JWT) que el paciente | `ServicioDeUsuariosLoginTest`, `AutenticacionJwtTest`, `TokenJwtTest` | Must | Cubierta |
| Abrir una franja horaria | Solo PROFESIONAL (`@RolesAllowed`) · PACIENTE → 403 · sin horario o en el pasado → 400 · a más de 2 años → rechazo | `ServicioDeTurnosTest` | Must | Cubierta |
| Ver mi propia agenda | Mismo endpoint de disponibilidad, filtrado por `profesionalId` | `ServicioDeTurnosTest`, `TurnosResourceTest` | Should | Cubierta |
| Crear la historia clínica de un paciente | Solo PROFESIONAL (`@RolesAllowed("PROFESIONAL")`) | `ServicioDeHistoriaClinicaTest`, `ServicioDeHistoriaClinicaAutorizacionTest` | Must | Cubierta |
| Agregar una entrada a una historia | El tipo lo decide `EntradaClinicaFactory` · receta sin medicamento/dosis/días → 400 | `EntradaClinicaFactoryTest`, `ServicioDeHistoriaClinicaTest` | Should | Cubierta |
| Registrar una consulta (diagnóstico + recetas) | Todo en una TX (`REQUIRED`) · receta inválida revierte lo ya persistido | `ServicioDeHistoriaClinicaTest` | Should | Cubierta |
| Consultar la historia de cualquier paciente | PROFESIONAL y ADMIN sin restricción de "paciente propio" | `ServicioDeHistoriaClinicaAutorizacionTest`, `HistoriaClinicaResourceTest` | Should | Cubierta |

## Administrador de clínica

| HU | Criterios de aceptación | Tests automatizados | MoSCoW | Estado |
|---|---|---|---|---|
| Iniciar sesión | JWT | `ServicioDeUsuariosLoginTest`, `AutenticacionJwtTest` | Must | Cubierta |
| Listar todos los usuarios | Protegido en dos capas (web.xml + `@RolesAllowed`) · solo ADMIN | `ServicioDeUsuariosTest`, `UsuariosResourceTest` | Should | Cubierta |
| Dar de alta profesionales y administradores | Rol elevado solo si quien llama es ADMIN (chequeo en `registrarUsuario`); si no, queda PACIENTE | `ServicioDeUsuariosTest`, `ServicioDeUsuariosRegistroLoginTest` | Should | Cubierta |
| Reembolsar un pago | Solo ADMIN (`@RolesAllowed(ADMINISTRADOR)`) · pago inexistente → 404 | `ServicioDePagosTest`, `ServicioDePagosAccesoTest`, `PagosResourceTest` | Should | Cubierta |
| Revisar los reclamos de facturación | El reclamo se genera solo al confirmar (no hay POST) · agotados los reintentos → EN_REVISION_MANUAL · solo ADMIN (403/401) | `ServicioDeFacturacionTest`, `ReclamoMDBTest`, `CanalDeReclamosSoapTest` | Should | Cubierta |
| Afiliar a un paciente a una obra social | `registrarAfiliacion` con `@RolesAllowed("ADMINISTRADOR")`, probado, sin endpoint JAX-RS expuesto (solo seed) | `ServicioDeObrasSocialesTest`, `AfiliacionesResourceTest`, `PadronDeAfiliadosTest` | Could | Cubierta (negocio) |

## Sistemas externos

| HU | Criterios de aceptación | Tests automatizados | MoSCoW | Estado |
|---|---|---|---|---|
| Obra social: consulta de cobertura (SOAP) | Devuelve cobertura/porcentaje/copago · nunca número de autorización · no persiste | `ObraSocialLegadoTest`, `SistemaDeObraSocialSoapTest`, `PrestacionTest` | Must | Cubierta |
| Obra social: pedido de autorización (SOAP) | Afiliado/DNI/prestación inválidos → SOAP Fault `Client` (no respuesta de negocio) | `ObraSocialLegadoTest`, `SistemaDeObraSocialSoapTest` | Should | Cubierta |
| Obra social: presentación de un reclamo (SOAP) | Valida formato y correspondencia de la autorización · autorización ajena → Fault `Client` | `ObraSocialLegadoTest`, `CanalDeReclamosSoapTest` | Should | Cubierta |
| Pasarela de pago: pedido de cobro (REST) | Procesa y devuelve confirmación o rechazo | `PasarelaDePagoRestClientTest`, `ServicioDePagosTest` | Must | Cubierta |
| Pasarela de pago: pedido de reembolso (REST) | Revierte un cobro ya procesado | `PasarelaDePagoRestClientTest`, `CompensacionDeCobroTest` | Should | Cubierta |

## Historias transversales

| HU | Criterios de aceptación | Tests automatizados | MoSCoW | Estado |
|---|---|---|---|---|
| Operar el sistema desde una interfaz web | Login conectado a la API real, redirige por rol · reservar, confirmar con copago, cancelar y ver "Mis turnos" · profesional abre disponibilidad y la ve en su agenda · sugerencia de especialidad por síntomas (SCRUM-388) | SPA: `api.test.ts`, `fechas.test.ts`, `paginado.test.ts`, `historia.test.ts`, `reclamos.test.ts`, `proximoTurno.test.ts`, `especialidad.test.tsx` (unitario); **E2E (Playwright, SCRUM-388), contra la app real con `docker compose`:** `e2e/tests/01-login-roles.spec.ts`, `02-reservar-confirmar-turno.spec.ts`, `03-cancelar-turno.spec.ts`, `04-abrir-disponibilidad.spec.ts`, `05-sugerencia-especialidad.spec.ts` | Should | Cubierta |
| Atender o atenderse por videoconsulta | Proveedor de video simulado (`POST /api/externo/salas`, `.../telemedicina/turno/{id}`) · sala creada al confirmar un turno TELEMEDICINA · cancelar cancela la sala · enganche por SPA planificado (SCRUM-95) | `ServicioDeTelemedicinaTest`, `ProveedorDeVideoRestClientTest`, `SalaAlConfirmarTest`, `SalaAlCancelarTest`, `ProveedorDeVideoExternoResourceTest` | Could | Cubierta (backend) |

## Cobertura transversal (no atada a una sola HU)

| Aspecto | Tests |
|---|---|
| Formato de errores Problem Details (RFC 9457) | `ProblemDetailsTest`, `ConflictoDeNegocioMapperTest`, `DatosInvalidosMapperTest`, `ErrorInesperadoMapperTest`, `ObraSocialNoDisponibleMapperTest`, `PasarelaNoDisponibleMapperTest`, `ErroresJsonTest`, `JsonEstrictoTest` |
| Resiliencia (circuit breaker, timeouts) | `CircuitBreakerTest`; `smoke --resiliencia`, `demo-circuit-breaker.sh` |
| Headers de seguridad y rutas de la SPA | `EncabezadosDeSeguridadTest`, `RutasDelFrontendTest` |
| Reparación de esquema al desplegar | `ReparacionDeEsquemaTest` |
| Recordatorios (componente aparte) | `repositorio-de-recordatorios.spec.ts`, `servicio-de-recordatorios.spec.ts`, `suscriptor-turno-confirmado.spec.ts` |
| E2E de punta a punta (SCRUM-388) | 5 escenarios con Playwright (`e2e/`), solo Chromium, contra la app real levantada con `docker compose`: login por rol, reservar + confirmar con copago, cancelar, abrir disponibilidad y sugerencia de especialidad (IA en modo respaldo). Job `e2e-playwright` en `.github/workflows/ci.yml`, en cada push |

## Huecos declarados

- **Cancelar un turno ya confirmado:** la SPA no tiene ningún botón para eso (solo "Liberar el
  turno" mientras está `EN_HOLD`, que es lo que cubre el escenario 3 de E2E); no hay caso E2E de un
  `CONFIRMADO → CANCELADO` disparado desde la interfaz.
- **Afiliar a un paciente:** cubierta en negocio, pero sin endpoint expuesto, así que no hay caso de
  API (ni Postman ni smoke) end-to-end; se ejercita por el seed.
- La trazabilidad fina (criterio por criterio en formato Gherkin, con Id de caso y evidencia) es el
  Entregable #3 (especificación de casos), a completar sobre esta base.
