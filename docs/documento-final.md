# MediConecta — Documento final consolidado

**Entrega Final: TP Integrador. Sistema completo, integrado y funcionando**

| | |
|---|---|
| Materia | Desarrollo de Aplicaciones II (3.4.218), UADE, comisión Lunes TM |
| Integrantes | Castro, Martina (1167379) · López Scala, Manuel (1165832) · Mantegazza, Juan Pablo (1152457) · Perez Ciccone, Luca (1134329) · Pereyra Metnik, Gonzalo (1075364) |
| Repositorio | https://github.com/martucastro/Mediconecta-DA2 |
| Fecha | 30/11/2026 |

Este documento consolida la arquitectura final de MediConecta: los componentes y sus interfaces, las decisiones de diseño, los patrones aplicados, la estrategia de integración, el comportamiento transaccional ante fallas, la seguridad, las pruebas, lo que aprendió el equipo y lo que queda por hacer. Los nombres de clases, destinos JMS y códigos HTTP están tomados del código. El detalle de cada pieza está en los documentos que se citan: `docs/interfaces-componentes.md`, `docs/adr/`, `docs/arquitectura.md` y `docs/documento-tecnico-entrega-2.md`.

## 1. Introducción y alcance

**Dominio.** MediConecta conecta pacientes con profesionales de la salud para gestionar turnos presenciales y de telemedicina, con cobertura de obra social, cobro del copago y facturación a la obra social. Los actores son el **paciente** (busca, reserva, confirma y cancela turnos, ve su historia y sus notificaciones), el **profesional** (abre disponibilidad, atiende y registra consultas) y el **administrador** (afiliaciones, reembolsos y reclamos). Tres terceros, simulados en el paquete `externos` y alcanzados solo por la red: el **legado de la obra social** (SOAP), la **pasarela de pago** (REST) y el **proveedor de video** (REST).

**Qué se entrega.** Ocho componentes de negocio en Jakarta EE más un noveno en Node.js, y un gateway de IA que sugiere la especialidad por síntomas (§5.6); una SPA en React + TypeScript servida desde el mismo WAR (login, búsqueda, sugerencia de especialidad, hold con copago, mis turnos, agenda del profesional, historia clínica, notificaciones y panel del administrador); el arranque con un solo comando (`docker compose up --build`, con `docker-compose.yml`: PostgreSQL, WildFly con Artemis y los sistemas externos simulados, y el servicio de recordatorios); el script de configuración del servidor (`deploy/mediconecta-setup.cli`), el smoke test (`deploy/smoke-test.sh`), la demo del circuit breaker (`deploy/demo-circuit-breaker.sh`), la colección de Postman (`postman/`), la prueba de carga (`load-tests/`), el pipeline de CI (`.github/workflows/ci.yml`), el guion de la demo (`docs/guion-demo-final.md`), doce ADR (0001 a 0012), la [declaración de uso de IA](declaracion-uso-de-ia.md) y este documento.

**Stack y por qué.** Jakarta EE 11 sobre WildFly 41 (perfil `standalone-full`), PostgreSQL, ActiveMQ Artemis embebido como broker JMS y Apache CXF para SOAP. El criterio fue cubrir de forma nativa lo que pide la cátedra: `@Stateful` y `@Stateless` gestionados por el contenedor, transacciones JTA declarativas, MDB, seguridad declarativa y JAX-WS sin infraestructura adicional. El desempate fue el componente stateful: ninguna otra opción permitida lo ofrece como parte de la especificación. SOAP es opcional en Jakarta EE desde la versión 9; es WildFly quien trae CXF listo. El componente `ServicioDeRecordatorios` está en Node.js + NestJS para el desafío de heterogeneidad (§9).

## 2. Arquitectura

### 2.1 Componentes, interfaces y diagrama

Cada componente vive en `ar.edu.uade.da2.mediconecta.<componente>` y publica una interfaz `@Local` (`<Bean>Local`) en su paquete `negocio`. Es el único contrato que conocen sus consumidores: recursos REST, MDB, observadores CDI y las fachadas de otros componentes. Como un bean con interfaz `@Local` pierde su vista sin interfaz, nadie puede saltearse el contrato. El Javadoc de cada interfaz documenta qué hace cada operación, quién la invoca, su transacción, sus roles y sus excepciones; el resumen por operación está en [`docs/interfaces-componentes.md`](interfaces-componentes.md).

| # | Componente | Bean | Interfaz y operaciones principales | Consumidores |
|---|---|---|---|---|
| 1 | Usuarios | `@Stateless` | `ServicioDeUsuariosLocal`: registrar, autenticar, consultar, listar | `UsuariosResource` y las fachadas de los demás |
| 2 | Turnos | `@Stateful` + `ExpiradorDeHolds` (`@Singleton`) | `ServicioDeTurnosLocal`: disponibilidad, reservar, confirmar, cancelar | `TurnosResource`, Pagos, Telemedicina, Facturación |
| 3 | Historia clínica | `@Stateless` | `ServicioDeHistoriaClinicaLocal`: crear, registrar consulta, listar entradas | `HistoriaClinicaResource` |
| 4 | Obras sociales | `@Stateless` | `ServicioDeObrasSocialesLocal`: cotizar la reserva, presentar reclamo, afiliaciones | `AfiliacionesResource`, `CoberturaEnLaReserva`, `CanalDeReclamosSoap` |
| 5 | Pagos | `@Stateless` | `ServicioDePagosLocal`: cobrar, consultar, reembolsar | `PagosResource`, `CobroAlConfirmar`, `ReembolsoAlCancelar` |
| 6 | Telemedicina | `@Stateless` | `ServicioDeTelemedicinaLocal`: crear sesión, obtener enlace | `TelemedicinaResource`, `SalaAlConfirmar` |
| 7 | Notificaciones | `@Stateless` + `NotificacionMDB` | `ServicioDeNotificacionesLocal`: notificar, listar las mías | `NotificacionMDB`, `NotificacionesResource` |
| 8 | Facturación | `@Stateless` + dos MDB | `ServicioDeFacturacionLocal`: registrar, procesar y anular reclamos | `TurnoConfirmadoFacturacionMDB`, `ReclamoMDB`, `ReclamoAlCancelar`, `ReclamosResource` |
| 9 | Recordatorios (Node.js) | proceso aparte | Tópico `TurnoConfirmado` (AMQP 1.0) y `GET /recordatorios` | Artemis, consulta interna |
| 10 | IA (gateway, SCRUM-144) | `@Stateless` | `ServicioDeIALocal`: sugerir especialidad | `IAResource` |

```mermaid
flowchart TB
    spa["SPA React"] -->|"REST + JWT"| api["API JAX-RS /api<br/>un recurso por componente"]
    subgraph wf["WildFly 41: WAR mediconecta"]
        api --> tur["Turnos (stateful)"]
        api ~~~ usu["Usuarios"]
        api ~~~ hc["Historia clínica"]
        api ~~~ ia["IA (gateway)"]
        tur -->|"evento CDI:<br/>cobertura"| os["Obras sociales"]
        tur -->|"evento CDI:<br/>copago"| pag["Pagos"]
        tur -->|"evento CDI:<br/>sala"| tel["Telemedicina"]
        tur -.->|"publica al commit"| top[["Tópico<br/>TurnoConfirmado"]]
        top -.-> noti["Notificaciones"]
        top -.-> fac["Facturación"]
        fac -.->|"encola"| cola[["Cola<br/>ReclamosFacturacion"]]
        cola -.-> fac
        fac -->|"presentarReclamo"| os
    end
    top -.->|"AMQP 1.0, durable"| rec["Recordatorios<br/>(NestJS)"]
    os -->|"SOAP"| leg[("Legado de la<br/>obra social")]
    pag -->|"REST"| pas[("Pasarela<br/>de pago")]
    tel -->|"REST"| vid[("Proveedor<br/>de video")]
    ia -->|"HTTPS, SDK"| cla[("Claude<br/>(Anthropic)")]
```

Línea continua: llamada síncrona. Línea punteada: mensajería asincrónica. La API llama a la interfaz `*Local` de cada componente; el diagrama solo dibuja la flecha a Turnos. Además, varios componentes resuelven usuarios a través de `ServicioDeUsuariosLocal`, y Pagos, Telemedicina y Facturación leen el turno con `ServicioDeTurnosLocal` (flechas omitidas para no recargar el diagrama). Un componente usa a otro solo a través de su interfaz, nunca leyendo su tabla. La única excepción, deliberada y heredada de la Entrega N.º 1, es que `Turno` conserva dos `@ManyToOne` a `Usuario`; los componentes posteriores guardan solo ids (`Pago.turnoId`, `SesionVideo`).

### 2.2 Capas por componente

Cada componente tiene tres subpaquetes: `presentacion` (recursos JAX-RS, MDB y DTO), `negocio` (EJB, reglas, transacciones, seguridad, observadores y adaptadores) y `datos` (entidades JPA y DAO). Los `ExceptionMapper` transversales viven en el paquete raíz, y el circuit breaker, en `comun.resiliencia`.

| Componente | Presentación | Negocio | Datos |
|---|---|---|---|
| Usuarios | `UsuariosResource`, `AutenticacionJwt` | `ServicioDeUsuarios`, `LimitadorDeIntentos`, `TokenJwt` | `UsuarioDAO` |
| Turnos | `TurnosResource` | `ServicioDeTurnos`, `ExpiradorDeHolds`, `PuntosDeExtension` | `TurnoDAO` |
| Historia clínica | `HistoriaClinicaResource` | `ServicioDeHistoriaClinica`, `EntradaClinicaFactory` | `HistoriaClinicaDAO`, `EntradaClinicaDAO` |
| Obras sociales | `AfiliacionesResource` | `ServicioDeObrasSociales`, `CoberturaEnLaReserva`, `SistemaDeObraSocialSoap` | `AfiliacionDAO`, `AutorizacionDAO` |
| Pagos | `PagosResource` | `ServicioDePagos`, `CobroAlConfirmar`, `CompensacionDeCobro`, `PasarelaDePagoRestClient` | `PagoDAO` |
| Telemedicina | `TelemedicinaResource` | `ServicioDeTelemedicina`, `SalaAlConfirmar`, `ProveedorDeVideoRestClient` | `SesionVideoDAO` |
| Notificaciones | `NotificacionesResource`, `NotificacionMDB` | `ServicioDeNotificaciones` | `NotificacionDAO` |
| Facturación | `ReclamosResource`, `ReclamoMDB`, `TurnoConfirmadoFacturacionMDB` | `ServicioDeFacturacion`, `CanalDeReclamosSoap`, `ReclamoAlCancelar` | `ReclamoDAO` |
| Recordatorios | `suscriptor-turno-confirmado.ts`, `recordatorios.controller.ts` | `servicio-de-recordatorios.ts` | `repositorio-de-recordatorios.ts` (JSON) |
| IA | `IAResource` | `ServicioDeIA`, `GuardrailDeSalida`, `ClasificadorPorPalabrasClave`, `ProveedorDeIAClaude` | No persiste: los síntomas no se guardan |

### 2.3 Stateful y stateless

**Stateless.** Usuarios, Historia clínica, Obras sociales, Pagos, Telemedicina, Notificaciones, Facturación y el gateway de IA son `@Stateless`: cada operación es autocontenida, no hay una conversación que recordar entre llamadas y el estado de negocio es durable en sus tablas. El pool del contenedor los reutiliza entre pedidos.

**Stateful, con honestidad.** `ServicioDeTurnos` es `@Stateful` porque turnos es el único proceso que es una conversación: reservar, y después confirmar o cancelar. El contenedor gestiona su ciclo de vida (`@PostConstruct` y `@PreDestroy` lo registran en el log). Pero el estado de la conversación **no** vive en el bean, y lo decimos ([ADR 0001](adr/0001-estado-del-hold-en-la-fila-del-turno.md)): `TurnosResource` es `@RequestScoped` e inyecta el bean, así que hay una instancia por pedido, y la que confirma no es la que reservó. El único campo propio, `turnoEnCursoId`, se escribe al reservar y **nadie lo lee**. La verdad del hold está en la fila del turno (`EN_HOLD` e `inicioHold`), para que sobreviva a un reinicio, se vea desde los pedidos de otros pacientes (el lock pesimista de la fila los serializa) y se pueda confirmar desde otra pestaña o dispositivo. La expiración vive en `ExpiradorDeHolds`, un `@Singleton`, porque la especificación no permite timers en un stateful: un temporizador no persistente por turno (5 minutos) y un barrido `@Schedule` por minuto como respaldo. **Por qué sigue siendo `@Stateful`:** la consigna pide un componente stateful, el contenedor aporta el ciclo de vida y el bean agrupa las operaciones de la conversación. Con el estado en la base, un `@Stateless` alcanzaría; es una razón de la consigna, no técnica.

## 3. Decisiones de diseño

Las decisiones de arquitectura están registradas como doce ADR en [`docs/adr/`](adr/README.md), en formato Nygard, con las alternativas descartadas y sus costos. La tabla resume las cuatro con más consecuencias para la integración; las demás son 0005 (JWT en vez de HTTP Basic, §7), 0006 (patrón State en `Turno`), 0007 a 0010 (DAO, fachada, factory y circuit breaker, §4) y 0011 (gateway de IA, §5.6).

| ADR | Decisión | Alternativa principal descartada, y por qué | Lo que cuesta |
|---|---|---|---|
| [0001](adr/0001-estado-del-hold-en-la-fila-del-turno.md) | El hold vive en la fila del turno; la expiración, en un `@Singleton` | El hold en la memoria del bean: invisible para los demás pedidos, perdido en un reinicio y ausente en la instancia que confirma | Un `@Stateful` que casi no usa su estado; dos mecanismos de expiración |
| [0002](adr/0002-topico-para-avisar-cola-para-el-reclamo.md) | Tópico `TurnoConfirmado` para avisar; cola `ReclamosFacturacion` para el reclamo | Procesar el reclamo en el suscriptor del tópico: la política de reentrega se configura por dirección y rige para todas las suscripciones, así que el reclamo no tendría reintentos ni DLQ propios | Consistencia eventual; cada consumidor debe ser idempotente |
| [0003](adr/0003-puntos-de-extension-con-eventos-cdi-sincronicos.md) | Los pasos que pueden vetar un turno son observadores CDI síncronos `MANDATORY` | JMS o `@ObservesAsync`: llegan después del commit y ya no pueden impedir la confirmación | El rollback no alcanza a la pasarela ni al video: cobro huérfano (§6) |
| [0012](adr/0012-fallbacks-ante-sistemas-externos-caidos.md) | Un fallback por integración ante un sistema externo caído (SCRUM-146) | Dejar que todo falle con rollback: el flujo afectado deja de funcionar. Cobrar el copago provisorio: obliga a un reembolso parcial | Cobertura provisoria visible, sala diferida sin aviso al paciente, dos procesos `@Schedule` más |
| [0004](adr/0004-adapter-para-el-legado-soap.md) | Adapter propio para el legado SOAP, con timeouts y clasificación de faults | Usar el stub SOAP desde el negocio: los tipos SOAP se filtran y cada llamador clasificaría los faults a su manera | Una capa más; el código `Client` del fault depende de CXF |

Otras decisiones, sin ADR propio: la SPA se sirve desde el mismo WAR (un origen, sin CORS) y el filtro `RutasDelFrontend` devuelve 200 en sus rutas; los componentes se referencian por id y no por entidad; todos los errores de la API responden Problem Details, RFC 9457 (§7).

## 4. Patrones aplicados

Cada patrón resuelve un problema concreto del sistema. Ninguno está "porque sí": donde no había un problema, no se aplicó. Por ejemplo, el ticket de pagos sugería Strategy, pero `ServicioDePagos` no elige entre varias estrategias en tiempo de ejecución, así que no lo hay.

**DAO.** *Dónde:* diez DAO `@Stateless`, uno o dos por componente (`UsuarioDAO`, `TurnoDAO`, `PagoDAO`, `ReclamoDAO`…). *Problema:* separar las consultas JPA de las reglas de negocio. *Por qué:* algunos métodos de acceso tienen semántica transaccional propia que no debe mezclarse con el negocio. `TurnoDAO.buscarParaActualizar` toma el lock pesimista y relee la fila. `PagoDAO.guardarEnNuevaTransaccion` y `ReclamoDAO.registrarIntentoFallido` usan `REQUIRES_NEW`, que solo funciona porque la llamada cruza el proxy del DAO. Además, en las pruebas los DAO se reemplazan con dobles.

**Facade.** *Dónde:* las nueve interfaces `*Local` (§2.1). *Problema:* cada componente tiene varias piezas (servicio, DAO, factory, adaptadores) y otros componentes lo usan. *Por qué:* la fachada fija qué se puede invocar, con qué rol y en qué transacción. Por ejemplo, `registrarConsulta` persiste un diagnóstico y sus recetas de forma atómica; si un consumidor llamara a los DAO por separado, esa garantía se perdería.

**Adapter.** *Dónde:* tres ports con una implementación cada uno: `SistemaDeObraSocial` → `SistemaDeObraSocialSoap`, `PasarelaDePagoAdapter` → `PasarelaDePagoRestClient` y `ProveedorDeVideoAdapter` → `ProveedorDeVideoRestClient`. Facturación agrega un cuarto, `CanalDeReclamos` → `CanalDeReclamosSoap`, y el gateway de IA un quinto, `ProveedorDeIA` → `ProveedorDeIAClaude`, la única clase que importa el SDK de Anthropic. *Problema:* los terceros tienen otro vocabulario (`approved`, `hostUrl`, faults SOAP) y otro protocolo. *Por qué:* cada adaptador concentra la traducción al dominio y la clasificación de las fallas (rechazo frente a caída), que es justamente lo que decide entre 400, 409, 502 o 503. Fuera de `externos/obrasocial` y `obrassociales/negocio/soap`, ningún archivo importa JAX-WS.

**Factory.** *Dónde:* `EntradaClinicaFactory`. *Problema:* elegir entre `Antecedente`, `Diagnostico` y `Receta` y validar los campos obligatorios de cada tipo. *Por qué:* las validaciones son incompatibles entre sí (una receta exige medicamento, dosis y días de tratamiento; un diagnóstico, código CIE-10). Un `switch` repetido en `agregarEntrada` y `registrarConsulta` las duplicaría, y un dato inválido llegaría como 500 de la base en lugar de 400.

**Observer (eventos CDI).** *Dónde:* `ServicioDeTurnos` dispara `TurnoEnReserva`, `TurnoEnConfirmacion` y `TurnoEnCancelacion`. Los observadores viven en cada componente, ordenados por `@Priority` según `PuntosDeExtension`: cobertura (100); cobro (100) y sala (200); anulación del reclamo (100), cierre de la sala (150) y reembolso (200, último a propósito). Además, `CompensacionDeCobro` observa `CobroAprobado` con `TransactionPhase.AFTER_FAILURE`. *Problema:* cuatro componentes necesitaban intervenir en el mismo método y desarrollarse en paralelo. *Por qué:* turnos anuncia y no importa a nadie. Al ser síncronos y `MANDATORY`, una falla revierte el paso entero ([ADR 0003](adr/0003-puntos-de-extension-con-eventos-cdi-sincronicos.md)).

**Publish/Subscribe y Point-to-Point (JMS).** *Dónde:* el tópico `TurnoConfirmado` y la cola `ReclamosFacturacion` (§5). *Problema:* son dos problemas distintos: varios interesados en un mismo hecho, y un trabajo que se hace exactamente una vez, con reintentos. Por eso hay dos canales y no uno reutilizado.

**Circuit Breaker.** *Dónde:* `comun.resiliencia.CircuitBreaker`, con un circuito por sistema externo dentro de cada adaptador: `SistemaDeObraSocialSoap`, `PasarelaDePagoRestClient` y `ProveedorDeVideoRestClient`. Funciona así:

- **Estados.** Pasa de CERRADO a ABIERTO tras 3 fallas consecutivas de tipo "no disponible", queda abierto 10 s y después pasa a SEMIABIERTO: deja pasar una sola llamada de prueba, que lo cierra o lo vuelve a abrir.
- **Qué cuenta como falla.** Solo la falta de respuesta: timeout, conexión rechazada, 5xx o respuesta vacía. Un rechazo de negocio (un pago rechazado, un fault `Client`) no lo abre.
- **Configuración.** El umbral y el tiempo son propiedades de sistema (`mediconecta.<obrasocial|pasarela|video>.cb.umbral` y `.cb.abiertoMs`) que se leen en cada llamada, así que se cambian en caliente con `jboss-cli`.
- **IA.** `ProveedorDeIAClaude` usa la misma clase con su propio circuito (`mediconecta.ia.cb.umbral`, 3, y `mediconecta.ia.cb.abiertoMs`, 30 000 ms; ADR 0011).

*Problema:* con un tercero caído, cada pedido esperaba el timeout completo con un hilo, una transacción y la fila del turno retenidos. *Por qué:* con el circuito abierto, el adaptador falla al instante con la misma excepción "no disponible", así que los mappers y los contratos HTTP no cambian. El tiempo abierto (10 s) es menor que la ventana de reintentos de la cola de reclamos (unos 30 s): un reclamo no agota sus intentos solo porque el circuito estaba abierto. *Por qué una clase propia y no `@CircuitBreaker` de MicroProfile Fault Tolerance:* el servidor arranca con `standalone-full.xml`, que no trae ese subsistema. Habilitarlo obligaba a cambiar la configuración del servidor de cada integrante, y la clase propia se prueba sin contenedor (`CircuitBreakerTest`).

**Idempotency-Key y concurrencia optimista con ETag (SCRUM-141).** *Dónde:* `comun.idempotencia.ServicioDeIdempotencia`, con la tabla `claves_idempotencia`, en `POST /api/turnos` y `PUT /api/turnos/{id}/confirmar`; y `@Version` en `Turno`, que viaja como ETag en las respuestas de turnos. *Problema:* reservar y confirmar no son idempotentes. Si se corta la red, el paciente no sabe si el pedido llegó, y reintentar podía reservar de nuevo o cobrar el copago dos veces. Además, una pantalla desactualizada podía actuar sobre un turno que ya había cambiado: liberar desde `HoldPage` un turno recién confirmado en otra pestaña lo cancelaba. *Por qué:* con la clave, que genera el cliente, el servidor reconoce el reintento y devuelve la respuesta guardada sin ejecutar otra vez. El ETag con `If-Match` es el mecanismo de HTTP para "actuar solo si nadie cambió el recurso" (RFC 9110), y la versión ya la mantiene JPA. El detalle está en §6.

## 5. Estrategia de integración

### 5.1 Criterio síncrono o asincrónico

El canal sale de cuatro preguntas: si quien llama necesita la respuesta para decidir si el flujo sigue; cuánto acoplamiento temporal se tolera; si hay uno o varios interesados; y si el contrato lo impone un tercero. La línea divisoria: **lo que decide si el flujo sigue es síncrono y comparte la transacción del paciente; lo que reacciona a un hecho ya confirmado es asincrónico y corre en su propia transacción.**

| Integración | Canal | Modo | Por qué |
|---|---|---|---|
| Cobertura al reservar → legado | SOAP (WSDL) | Síncrono | El legado impone SOAP; el copago depende de la respuesta |
| Cobro y reembolso del copago → pasarela | REST / JSON | Síncrono | Sin cobro aprobado no hay confirmación |
| Sala de video → proveedor | REST / JSON | Síncrono | Todo turno de telemedicina confirmado tiene su enlace |
| Turno confirmado → 3 suscriptores | Tópico JMS (AMQP para Node) | Asincrónico | Hecho consumado con varios interesados independientes |
| Reclamo → legado | Cola JMS + SOAP | Asincrónico | Una vez, con reintentos y DLQ; el paciente no espera a la obra social |
| SPA → API | REST + JWT | Síncrono | Cliente propio; JSON nativo |
| Turnos → otros componentes | Evento CDI `@Observes` | Síncrono, misma transacción | Tienen que poder vetar el paso |
| Sugerencia de especialidad → Claude | HTTPS (SDK `anthropic-java`) | Síncrono, sin transacción (`NOT_SUPPORTED`) | El paciente espera la sugerencia; con 5 s de timeout y respaldo local (§5.6) |

Las tres integraciones síncronas con terceros comparten la misma defensa:

- **timeouts explícitos;**
- **clasificación de la falla:** un rechazo (400 o 409) no se reintenta, y una caída (502 o 503) sí;
- **un circuit breaker por sistema (§4):** con el tercero caído, se deja de esperarlo.

### 5.2 SOAP: el legado de la obra social

`externos.obrasocial.ObraSocialLegado` es un endpoint JAX-WS publicado por CXF en `/mediconecta/legado/obrasocial?wsdl`, con una copia en [`docs/obrasocial.wsdl`](obrasocial.wsdl). Tiene tres operaciones: `validarCobertura`, `autorizarPrestacion` y `presentarReclamo`. Un pedido inválido devuelve el fault declarado `PedidoInvalidoException` (`@WebFault`), con faultcode `Client` y el detalle `PedidoInvalido` en `<detail>`. El Adapter `SistemaDeObraSocialSoap` crea el cliente con `Service.create` sin descargar el WSDL, usa un puerto por llamada y lo cierra en un `finally`, y fija 2 s de conexión y 5 s de respuesta (propiedades de sistema que se leen en cada llamada). Clasifica lo que vuelve en tres casos:

- Una respuesta, con o sin cobertura, se convierte en una `Cobertura`.
- Un fault `Client` es `DatosInvalidosException`, que responde 400.
- Cualquier otra falla (fault `Server`, conexión rechazada, timeout, respuesta vacía o el circuito abierto) es `ObraSocialNoDisponibleException`, que responde 503 con `Retry-After: 30`. Al reservar, `cotizarReserva` la atrapa y la reserva sigue con la cobertura pendiente de validación (fallback de SCRUM-146, [ADR 0012](adr/0012-fallbacks-ante-sistemas-externos-caidos.md)); al confirmar un turno pendiente, sigue siendo 503 y no se cobra.

El afiliado de prueba OS-5005 tarda 30 s; a los 5 s la reserva sigue con el turno `EN_HOLD`, `coberturaPendiente = true` y el copago provisorio igual al arancel. Antes respondía 503. `RevalidadorDeCoberturas` (cada 10 s) completa el copago real cuando el legado vuelve, y `CoberturaAlConfirmar` revalida antes de cobrar: no se cobra un copago provisorio.

### 5.3 REST: pasarela de pago y proveedor de video

Los dos clientes usan Jakarta REST, con timeouts y URL leídas en cada llamada (`mediconecta.pasarela.url`, `mediconecta.video.url`).

- **Pasarela de pago.** `POST /api/externo/pagos` cobra y `POST /api/externo/pagos/{transactionId}/reembolsos` reembolsa. Los timeouts son 2 s de conexión y 5 s de respuesta.
    - Un `rejected` o un 4xx son un rechazo: el `Pago` queda `RECHAZADO` y el paciente recibe 409. Las excepciones son 408 y 429, que cuentan como caída.
    - Un 5xx, un 408 o 429, un error de red, un timeout o el circuito abierto son `PasarelaNoDisponibleException`: 502. Al confirmar, `CobroAlConfirmar` la cambia por `TurnoReservadoSinCobroException` (fallback de SCRUM-146): sigue siendo 502, pero el cuerpo dice que no se cobró nada, que el turno sigue reservado y hasta cuándo (`reservaVenceEn`), con `Retry-After: 30`. No se cobra a ciegas.
    - **El cobro incierto.** Si el pedido de cobro salió pero no hubo respuesta (timeout de lectura o conexión cortada), no se sabe si se cobró. El `Pago` queda `INCIERTO` (en `REQUIRES_NEW`, con un `WARNING`) y el paciente recibe 502. No hay id de transacción para reembolsar, así que el administrador no puede reembolsarlo (409) y debe conciliarlo con la pasarela.
    - Un cobro aprobado sin id de transacción se rechaza como respuesta inválida, porque no se podría reembolsar.
- **Proveedor de video.** `POST /api/externo/salas` crea la sala, con 3 s de conexión y 5 s de lectura, porque corre con la fila del turno bloqueada.
    - Un 4xx es `ConflictoDeNegocioException`: 409.
    - Un 5xx, un timeout o el circuito abierto son `ProveedorDeVideoNoDisponibleException`: 503 con `Retry-After: 30`. Al confirmar, `crearSesion` la atrapa (fallback de SCRUM-146): el turno se confirma, la `SesionVideo` queda `PENDIENTE` sin enlaces y `ReintentoDeSalas` (cada 15 s) crea la sala cuando el proveedor vuelve.
    - `crearSesion` es idempotente por turno.

El diagrama muestra la confirmación de un turno de telemedicina con copago: las dos llamadas REST, la publicación en el tópico y la compensación si la transacción no llega a confirmarse.

```mermaid
sequenceDiagram
    actor P as Paciente
    participant ST as ServicioDe<br/>Turnos
    participant SP as CobroAlConfirmar<br/>+ ServicioDePagos
    participant GW as Pasarela<br/>(REST)
    participant SA as SalaAlConfirmar<br/>+ Telemedicina
    participant PV as Proveedor de<br/>video (REST)
    participant CC as Compensacion<br/>DeCobro
    P->>ST: PUT /turnos/{id}/confirmar con token
    Note over ST: JTA REQUIRED, lock, hold propio y vigente
    ST->>SP: fire TurnoEnConfirmacion (prioridad 100)
    Note over SP: Pago PENDIENTE (REQUIRES_NEW)
    SP->>GW: POST /api/externo/pagos (2 s y 5 s)
    alt rejected o 4xx
        GW-->>SP: rechazo
        SP--xP: Pago RECHAZADO (REQUIRES_NEW), rollback, 409
    else 5xx, red o timeout
        SP--xP: rollback, 502 con el turno reservado y reintento ofrecido, el Pago queda PENDIENTE, o INCIERTO si el pedido salió
    else approved con transactionId
        GW-->>SP: approved
        Note over SP: fire CobroAprobado
        ST->>SA: mismo evento, prioridad 200
        SA->>PV: POST /api/externo/salas (3 s y 5 s)
        alt proveedor caído
            Note over SA,PV: SesionVideo PENDIENTE, la confirmación sigue (SCRUM-146)
            ST-->>P: 200, CONFIRMADO; ReintentoDeSalas crea la sala después
        else sala o commit fallan
            SA--xP: rollback, 500: el turno sigue EN_HOLD
            Note over PV,CC: AFTER_FAILURE, fuera de la TX
            CC->>GW: POST .../reembolsos
            Note over PV,CC: Pago REEMBOLSADO, o COMPENSACION_PENDIENTE con WARNING (REQUIRES_NEW)
        else sala creada
            PV-->>SA: roomId, hostUrl, guestUrl
            Note over ST: CONFIRMADO, cancela el timer y envía al tópico
            ST-->>P: 200, un único COMMIT: turno, Pago APROBADO, sala y mensaje
        end
    end
```

### 5.4 Tópico `TurnoConfirmado`: tres suscriptores, dos stacks

`ServicioDeTurnos.confirmarTurno` publica un `MapMessage` (`turnoId`, `pacienteId`, `profesionalId`, `fechaHora`) con un `JMSContext` que el contenedor enlista en la transacción JTA: el mensaje sale recién en el commit, y si hay rollback no sale. `ServicioDeTurnos` no conoce a ningún suscriptor. Cada suscriptor recibe su propia copia y la procesa en su transacción. Si uno falla, Artemis reentrega a **esa suscripción**, con 10 intentos, una demora de 1 s que se duplica hasta 30 s y después la DLQ general; los demás suscriptores no se enteran.

- `NotificacionMDB` valida el mensaje y llama a `notificarTurnoConfirmado`, que es idempotente por turno. El envío está simulado con un log, y el paciente lo ve en `GET /api/notificaciones/mias`.
- `TurnoConfirmadoFacturacionMDB` (`@RunAs(ADMINISTRADOR)`, porque un MDB no tiene un usuario autenticado) llama a `registrarReclamo`. El reclamo se crea solo si el turno sigue `CONFIRMADO`, tiene cobertura autorizada y todavía no tiene reclamo. En la misma transacción se encola en `ReclamosFacturacion`.
- `ServicioDeRecordatorios` (NestJS) se suscribe por **AMQP 1.0** con `rhea`, en una suscripción **durable** autenticada con SASL PLAIN. Programa un recordatorio 24 h antes del turno y lo expone en `GET /recordatorios`.

Los dos MDB del tópico usan suscripciones **durables** (`subscriptionDurability=Durable`, cada uno con su `clientId` y su `subscriptionName`): un mensaje publicado mientras uno no está conectado, por ejemplo con WildFly reiniciándose, queda en el journal de Artemis y se entrega al volver. La entrega es "al menos una vez", así que los consumidores son idempotentes: `Reclamo.turnoId` y `Notificacion.turnoId` son `UNIQUE`, y si dos entregas del mismo mensaje chocan, el duplicado se descarta sin error. `smoke-test.sh --reinicio` lo demuestra (`demo/13-reinicio-sin-perdida.ps1` no corre desde un clon limpio porque depende de un archivo que nunca se versionó: DEF-17 del [registro de defectos](registro-de-defectos.md)). Facturación es un suscriptor del tópico, y no un observador de `TurnoEnConfirmacion`, por un motivo preciso. Encolar el reclamo desde un observador no lo dejaría salir antes del commit (el `JMSContext` está enlistado), así que no habría reclamos para turnos sin confirmar. El problema real es que ese observador correría dentro de la transacción del paciente: su falla revertiría la confirmación y su trabajo la demoraría.

```mermaid
sequenceDiagram
    participant ST as ServicioDe<br/>Turnos
    participant TP as Tópico<br/>TurnoConfirmado
    participant NM as Notificacion<br/>MDB
    participant FM as TurnoConfirmado<br/>FacturacionMDB
    participant RC as Recordatorios<br/>(NestJS)
    participant Q as Cola Reclamos<br/>Facturacion
    ST->>TP: send(MapMessage) dentro de la TX
    Note over ST,TP: sale recién al COMMIT
    par copia 1, TX propia
        TP--)NM: onMessage
        Note over NM: Notificacion idempotente por turno
    and copia 2, TX propia, RunAs ADMINISTRADOR
        TP--)FM: onMessage
        FM--)Q: si CONFIRMADO, con cobertura y sin reclamo: Reclamo PENDIENTE y encola su id
    and copia 3, AMQP 1.0, durable
        TP--)RC: mensaje como mapa AMQP
        Note over RC: guarda el recordatorio para 24 h antes del turno
    end
```

### 5.5 Cola `ReclamosFacturacion`: reintentos, DLQ y revisión manual

`ReclamoMDB` lee `reclamoId` y `JMSXDeliveryCount` y llama a `procesarReclamo`, que presenta el reclamo al legado por el puerto `CanalDeReclamos` (SOAP). Este puerto distingue dos fallas:

- **Rechazo definitivo** (`ReclamoRechazadoException`, de un fault `Client`): el reclamo pasa directo a `EN_REVISION_MANUAL`.
- **Falla transitoria** (`CanalDeReclamosNoDisponibleException`): el intento se registra en `REQUIRES_NEW`, para que sobreviva al rollback, y la excepción se relanza para que Artemis reentregue. La cola tiene 5 intentos, con una demora de 2 s que se duplica hasta 30 s. En el quinto, el reclamo pasa a `EN_REVISION_MANUAL` y el mensaje se confirma.

`ReclamosFacturacionDLQ` recibe solo lo que falla cinco veces por un error no previsto, como una base caída: es la red de seguridad del broker, no el camino de negocio. El administrador ve los reclamos en el panel `/admin` de la SPA.

```mermaid
sequenceDiagram
    participant Q as Cola Reclamos<br/>Facturacion
    participant RM as Reclamo<br/>MDB
    participant SF as ServicioDe<br/>Facturacion
    participant LG as Legado SOAP<br/>(CanalDeReclamosSoap)
    participant DLQ as Reclamos<br/>FacturacionDLQ
    Q--)RM: onMessage(reclamoId), JMSXDeliveryCount
    RM->>SF: procesarReclamo(id, intento)
    alt ya no está PENDIENTE (ANULADO, ENVIADO, en revisión)
        Note over SF: se ignora: reentrega o turno cancelado
    else PENDIENTE
        SF->>LG: presentarReclamo(dni, afiliado, autorización)
        alt presentado
            Note over SF: UPDATE ... WHERE estado = PENDIENTE: ENVIADO. Si lo anularon: EN_REVISION_MANUAL
        else fault Client: rechazo definitivo
            Note over SF: EN_REVISION_MANUAL, no relanza
        else no disponible, intento menor a 5
            SF--xRM: registra el intento (REQUIRES_NEW) y relanza
            Q--)RM: reentrega a +2, +4, +8 y +16 s
        else no disponible en el intento 5
            Note over SF: EN_REVISION_MANUAL, el mensaje se confirma
        end
    end
    opt error no previsto en las 5 entregas
        Q--)DLQ: Artemis mueve el mensaje
    end
```

### 5.6 IA: sugerencia de especialidad por síntomas (eje E)

El paciente describe sus síntomas en la pantalla de reserva y `POST /api/ia/especialidad` le sugiere una especialidad de una lista cerrada de 11, que filtra el listado de profesionales (`GET /api/usuarios/profesionales?especialidad=`). La decisión y sus alternativas están en el [ADR 0011](adr/0011-gateway-de-ia-para-sugerir-especialidad.md). El gateway es `ServicioDeIA` (`@Stateless`, `@RolesAllowed("PACIENTE")`, `NOT_SUPPORTED`), y hace, en orden:

- **Entrada:** síntomas de 1 a 1000 caracteres; si no, 400.
- **Límite por usuario:** 10 consultas cada 10 minutos por paciente; si no, 429.
- **Llamada al modelo:** `ProveedorDeIAClaude`, con el SDK oficial `anthropic-java` (3.14.0), modelo `claude-opus-5-5` por defecto (`mediconecta.ia.modelo`), 5 s de timeout y circuit breaker. Solo viaja el texto de los síntomas, delimitado entre `<sintomas>` y `</sintomas>` y tratado como datos, no como instrucciones (contra prompt injection).
- **Guardrail de salida:** `GuardrailDeSalida` acepta solo `especialidad` de la lista, `urgente` booleano y `explicacion` de 1 a 300 caracteres.
- **Respaldo:** sin `ANTHROPIC_API_KEY`, con timeout, error, rechazo del modelo, circuito abierto o salida inválida, responde `ClasificadorPorPalabrasClave`. La respuesta siempre es 200 e indica `fuente`: `IA` o `RESPALDO`.
- **Signos de alarma:** si el texto los tiene ("dolor de pecho", "falta de aire" y similares), `urgente` sale en `true` aunque el modelo no lo marque, y la SPA indica ir a una guardia o llamar al 107.

Los síntomas no se guardan ni se escriben en el log. Las pruebas reemplazan el modelo con dobles: ninguna prueba ni el CI llaman a la API real (plan de pruebas §1). Al sumar el SDK apareció un problema que ninguna prueba de unidad detectaba: su Jackson hacía que WildFly apagara JSON-B en toda la API (`WFLYRS0018`). Lo encontró el smoke test contra un despliegue real, y `web.xml` fija `resteasy.preferJacksonOverJsonB = false` (DEF-12 del registro de defectos).

## 6. Transacciones y comportamiento ante fallas

El flujo crítico tiene tres pasos. **Reservar** toma el lock del turno, consulta la cobertura por SOAP y deja el hold. **Retener** dura 5 minutos: el hold es durable en la fila y lo expira el contenedor. **Confirmar** cobra el copago y crea la sala por REST, cambia el turno a `CONFIRMADO` y publica en el tópico. Reservar, confirmar y cancelar son, cada uno, una transacción JTA declarativa (`@TransactionAttribute(REQUIRED)` en `ServicioDeTurnos`):

- Los observadores son `@Transactional(MANDATORY)`: solo corren dentro de la transacción del turno, y fuera de una el contenedor los rechaza.
- Los rastros que deben sobrevivir al rollback usan `REQUIRES_NEW`: el `Pago` pendiente o rechazado, el intento fallido de un reclamo y el resultado de una compensación.
- Las llamadas remotas que no persisten nada usan `NOT_SUPPORTED`: `validarCobertura` y `presentarReclamo`.
- Las excepciones de negocio son `@ApplicationException(rollback = true)`: atraviesan el `fire()` sin envolverse en `EJBException` y llegan intactas a su `ExceptionMapper`.

El evento se dispara antes de cambiar el estado. Ante cualquier falla, el turno sigue `EN_HOLD`, con su timer vivo, y el paciente puede reintentar mientras dure el hold. `confirmarTurno` verifica primero que el hold sea del caller (403, sin revelar el estado de un turno ajeno) y después el estado y el vencimiento (409). Desde el PR #72, un paciente retiene un solo hold vigente: si ya tiene otro, la reserva responde 409.

| Punto de falla | Respuesta | Estado tras el rollback | Fuera de la transacción |
|---|---|---|---|
| Legado caído (o su circuito abierto) al reservar | 200, con `coberturaPendiente` | `EN_HOLD`, copago provisorio igual al arancel | La cobertura se revalida en segundo plano |
| Legado caído al confirmar un turno con la cobertura pendiente | 503 con `Retry-After` | `EN_HOLD`, sin cobro | Nada |
| Hold vencido | 409 | Turno liberado por `ExpiradorDeHolds` | La autorización del legado queda emitida |
| Pago rechazado o 4xx de la pasarela | 409 | `EN_HOLD`; `Pago` `RECHAZADO` | Sin cobro |
| Pasarela caída, timeout de conexión o circuito abierto | 502, con el turno reservado y el reintento ofrecido | `EN_HOLD`; `Pago` `PENDIENTE` | Sin cobro |
| Cobro enviado y sin respuesta | 502 | `EN_HOLD`; `Pago` `INCIERTO` | **Desconocido:** conciliación manual con la pasarela |
| Video caído | 200 | `CONFIRMADO`, sala `PENDIENTE` | Nada: el copago queda firme y la sala se crea después |
| La sala o el commit fallan **después** del cobro | 500 | `EN_HOLD`, sin sala | **Compensado:** `Pago` `REEMBOLSADO`, o `COMPENSACION_PENDIENTE` |
| Falla de un suscriptor después del commit | Reentrega | `CONFIRMADO`, intacto | Nada sobre la confirmación |
| Cancelar un `CONFIRMADO` con la pasarela caída | 502 | Sigue `CONFIRMADO`, reclamo sin cambios | Sin reembolso |
| Reintento con la misma `Idempotency-Key` | La respuesta guardada, con `Idempotent-Replayed: true` | Sin cambios: no se vuelve a ejecutar | Sin un segundo cobro |
| La misma `Idempotency-Key` con otro pedido | 422 | Sin cambios | Nada |
| `If-Match` con una versión vieja al confirmar o cancelar | 412 | Sin cambios | Sin cobro ni reembolso |

**El cobro huérfano, compensado (PR #72).** El rollback JTA alcanza a PostgreSQL y al `JMSContext`, pero no a una llamada HTTP ya completada. En la Entrega N.º 2, si la pasarela aprobaba y después fallaba la sala o el commit, el dinero quedaba cobrado. Ahora la compensación funciona así:

1. `ServicioDePagos.cobrar` deja el rastro `PENDIENTE` en `REQUIRES_NEW` antes de llamar a la pasarela.
2. Si la pasarela aprueba, dispara `CobroAprobado`, que lleva ids y no la entidad.
3. `CompensacionDeCobro` lo observa con `AFTER_FAILURE`: el contenedor lo invoca solo si la transacción terminó en rollback. Fuera de la transacción, pide el reembolso y guarda el resultado con `PagoDAO.registrarCompensacion` (`REQUIRES_NEW`):
    - si el reembolso se confirma, el pago queda `REEMBOLSADO`;
    - si no, queda `COMPENSACION_PENDIENTE`, con un `WARNING`, y el administrador lo devuelve con `PUT /api/pagos/{id}/reembolso`;
    - si tampoco se puede escribir en la base, queda un `SEVERE` con los datos para conciliar a mano.

La compensación termina antes de que el paciente reciba la respuesta. Si reintenta, paga una sola vez. Como el esquema se genera con `hbm2ddl=update`, que no actualiza los `CHECK` de los enum, `ReparacionDeEsquema` los repara al arrancar, para que el estado nuevo no falle en una base existente.

**La carrera entre la cancelación y el reclamo (SCRUM-128, PR #72).** Cancelar un turno confirmado mientras su reclamo se procesa podía dejar un estado inconsistente. Ahora los cambios de estado son `UPDATE ... WHERE estado = <esperado>` y devuelven si tocaron la fila. No se toma un lock antes, porque `registrarIntentoFallido` escribe la misma fila en `REQUIRES_NEW` y se esperaría a sí mismo. Las reglas son tres:

- `procesarReclamo` marca `ENVIADO` solo si el reclamo sigue `PENDIENTE`. Si lo anularon mientras se presentaba, pasa a `EN_REVISION_MANUAL`, con el número de presentación.
- `anularReclamo` intenta, en orden: `PENDIENTE` → `ANULADO`; `ENVIADO` → `EN_REVISION_MANUAL`; y, si ya estaba en revisión, le agrega la marca "no presentar".
- Un intento fallido ya no devuelve a `PENDIENTE` un reclamo `ANULADO`.

**La cancelación, reordenada.** Para un `CONFIRMADO`, `cancelarTurno` primero marca el turno `CANCELADO` y después dispara `TurnoEnCancelacion`: se anula el reclamo, se cierra la sala y, último, se reembolsa el copago. `reembolsarCopagoDelTurno` hace `flush` antes de llamar a la pasarela, así una falla al escribir sale antes de devolver el dinero. El reembolso confirmado se guarda en `REQUIRES_NEW`. Queda un límite: si el commit falla después del reembolso, el turno vuelve a `CONFIRMADO` con el pago ya `REEMBOLSADO`, y un reintento no reembolsa dos veces.

**Reintentos seguros e `If-Match` (SCRUM-141).** Reservar y confirmar aceptan el encabezado `Idempotency-Key`. `ServicioDeIdempotencia.ejecutar` corre en una sola transacción, que es la misma de la operación:

1. Busca la clave del usuario autenticado. Si ya existe con la misma huella, devuelve la respuesta guardada (estado, cuerpo y ETag) con `Idempotent-Replayed: true` y no ejecuta nada. Si existe con otra huella, responde 422.
2. Si no existe, la inserta con `flush`, ejecuta la operación (`ServicioDeTurnos` se une a esa transacción) y guarda la respuesta en la misma fila.

De ahí salen tres propiedades:

- **Un error revierte también la clave.** Solo quedan guardadas las respuestas exitosas, y el reintento después de un error vuelve a ejecutar. Esa falla no dejó ningún efecto que haya que proteger.
- **No hay una ventana entre "la operación se hizo" y "la clave se guardó".** Una caída del servidor no deja la reserva hecha y la clave sin registrar.
- **Dos pedidos simultáneos con la misma clave no ejecutan los dos.** El segundo `INSERT` espera en el índice `UNIQUE (usuario, clave)` hasta que el primero termina, falla y responde 409. Su reintento ya encuentra la respuesta guardada.

La huella es el SHA-256 de la operación y sus datos, incluido el token del medio de pago: alcanza para reconocer un pedido distinto y no deja el token en la base. Las claves se borran a las 24 horas, con un `@Schedule`. Como la operación corre dentro de una transacción que ya existe, el contenedor envuelve las excepciones de sistema de `ServicioDeTurnos` en `EJBTransactionRolledbackException`. El servicio desenvuelve el `EJBAccessException` para que "el turno es de otro paciente" siga respondiendo 403 y no 500.

El control de versión funciona así:

- **`@Version` en `Turno`.** La columna se declara `NOT NULL DEFAULT 0`, para que `hbm2ddl=update` complete los turnos existentes al agregarla.
- **ETag `"<versión>"`.** Viaja en las respuestas de reservar, confirmar y cancelar, y en el nuevo `GET /api/turnos/{id}`. Ese GET solo lo pueden usar el paciente del turno, su profesional o un administrador; un turno inexistente responde igual que uno ajeno (403). Con `If-None-Match` responde 304 sin cuerpo, y lleva `Cache-Control: private, no-cache`.
- **`If-Match` en confirmar y cancelar.** La versión se compara en el servicio con el lock de la fila ya tomado, así nadie puede cambiar el turno entre la comparación y el cambio. Va después de verificar que el turno es del caller, para que un 412 no revele que un turno ajeno cambió, y antes de mirar el estado. Si no coincide, responde 412 sin cambiar nada. `If-Match: *` y la ausencia del encabezado significan "sin precondición".
- **`flush` antes de devolver el turno.** JPA incrementa la versión recién al hacer `flush`. Sin forzarlo, el ETag de la respuesta salía con la versión anterior y el `If-Match` siguiente del cliente fallaba siempre con 412.

En el frontend, `concurrencia.ts` genera una clave por operación lógica (el turno y, al confirmar, el medio de pago) y la reusa en cada reintento hasta que sale bien. Si el paciente cambia el medio de pago, es otra operación y lleva otra clave, para no recibir 422. Confirmar y liberar mandan `If-Match` con la versión que trae el DTO, y `HoldPage` trata el 412 como un turno que cambió: venció y se liberó, o se confirmó o canceló en otra pestaña.

**Demo de resiliencia (PR #60, #37 y #74).** `deploy/smoke-test.sh --resiliencia` y la carpeta `08` de Postman provocan cada falla con propiedades de sistema por `jboss-cli`, la muestran y la revierten:

- pasarela caída: 502, con el turno `EN_HOLD`, y el cuerpo ofrece reintentar (SCRUM-146);
- legado caído al reservar: 200, con la cobertura pendiente y el copago provisorio; confirmar da 503 hasta que el legado vuelve y se revalida solo (SCRUM-146);
- legado caído al reclamar: la confirmación da 200 y el reclamo reintenta hasta `ENVIADO`;
- video caído: el turno se confirma con la sala `PENDIENTE` y la sala se crea sola cuando el proveedor vuelve, sin cobros que compensar (SCRUM-146).

El smoke termina con el circuito de la pasarela. Tras tres cobros con la pasarela caída, una confirmación con una tarjeta válida también da 502, sin llamar a la pasarela. A los 11 s, la llamada de prueba confirma el turno. `deploy/demo-circuit-breaker.sh` hace lo mismo con el proveedor de video: con el circuito abierto, las confirmaciones de telemedicina siguen respondiendo 200 al instante, con la sala pendiente, mientras los turnos presenciales y el resto de la API siguen respondiendo 200. En todos los casos, el resto de la plataforma sigue funcionando.

## 7. Seguridad

**Autenticación (SCRUM-145, ADR 0005).** El login (`POST /usuarios/login`, público) valida la contraseña con PBKDF2 y HMAC-SHA256, salt por usuario (`PasswordUtil`), y devuelve un JWT firmado HS256 (`TokenJwt`): `sub` el email, `groups` el rol, `iat`/`exp` con vencimiento de 60 minutos. `AutenticacionJwt` verifica ese token en cada pedido protegido (firma, algoritmo exactamente HS256, vencimiento) y notifica el login al contenedor sin consultar la base: la firma y el vencimiento ya certifican la identidad. Omite `WWW-Authenticate` en los pedidos AJAX de la SPA para evitar el popup del navegador; para el resto, ese encabezado dice `Bearer`.

**Autorización en dos capas.** `web.xml` restringe por URL y método con `security-constraint`, y cada operación de negocio declara `@RolesAllowed`. Donde la regla depende del dato, se decide con el `SessionContext`:

- el hold es del paciente que confirma;
- el pago es del paciente o del profesional del turno;
- la historia clínica es la propia.

Un rol no permitido produce `EJBAccessException`, que se traduce en 403; sin credenciales válidas, 401.

| Operación sensible | Regla |
|---|---|
| Reservar, confirmar y cancelar un turno | PACIENTE, dueño del hold; 403 antes que 409 |
| Abrir disponibilidad, escribir la historia clínica | PROFESIONAL, con el caller como autor |
| Pagos | Paciente o profesional del turno; reembolsar, solo ADMINISTRADOR |
| Listar usuarios, registrar afiliaciones, ver reclamos | ADMINISTRADOR; un usuario consulta solo su propio id |
| Sugerencia de especialidad por IA | PACIENTE; 10 consultas cada 10 minutos, después 429 |

**Endurecimiento (PR #71, SCRUM-127 y SCRUM-132).**

- **Límite de intentos.** `LimitadorDeIntentos`: 5 fallos en 15 minutos bloquean ese email con 429. Lo aplica el login; con JWT no hay otro endpoint donde probar contraseñas, porque `AutenticacionJwt` no valida credenciales, solo tokens ya firmados.
- **Sin enumeración de cuentas.** Un email inexistente igual verifica PBKDF2 contra un hash de relleno. Los mensajes de error son genéricos, y en pagos un no administrador recibe el mismo 403 si el pago no existe o si es ajeno.
- **Email y mayúsculas.** El email se guarda en minúsculas y las consultas normalizan el parámetro, tanto al loguear como al verificar el `sub` del JWT.
- **JSON estricto.** `JsonEstricto` rechaza con 400 un número decimal donde va un entero, un desborde o un número donde va un texto.

**XXE en la integración SOAP (SCRUM-140).** Ni el endpoint del legado ni el cliente que consume sus respuestas resuelven DTD ni entidades externas. No hay código propio para esto: el CXF 4.1.8 de WildFly 41 deshabilita DTD y entidades externas por defecto (`StaxUtils`), salvo que alguien active `org.apache.cxf.stax.allowInsecureParser`, y el repo no la activa. Además, el binding SOAP rechaza un `<!DOCTYPE>` antes de leer el cuerpo (`Received event DTD, instead of START_ELEMENT`), así que la protección no depende de esa sola propiedad. Un sobre con DOCTYPE vuelve como SOAP Fault de código Client y HTTP 500, sin leer el archivo ni pedir la URL. Hasta ahora ninguna prueba lo demostraba: `deploy/smoke-test.sh` envía sobres hostiles a `/legado/obrasocial` (entidad `file:///`, entidad por URL y entidad interna), y con `--resiliencia` apunta el cliente a `deploy/LegadoHostil.java`, que contesta con una entidad externa dirigida a sí mismo, y comprueba que nunca recibe ese pedido. La regla operativa es no definir `org.apache.cxf.stax.allowInsecureParser` en ningún entorno. `/legado/obrasocial` sigue sin `security-constraint`, a propósito: simula a un tercero.

**Formato de error (SCRUM-132; Problem Details, RFC 9457, desde SCRUM-137).** Toda respuesta de error es `application/problem+json`, con `type` fijo en `about:blank`, `title` (el nombre estándar del código HTTP), `status`, `detail` (el mensaje, en español) e `instance` (el path del pedido, cuando se puede obtener). Se mantiene `error` como campo de extensión con el mismo mensaje que `detail`, para no romper a quien ya lo lee. Por ejemplo, un 403:

```json
{
  "type": "about:blank",
  "title": "Forbidden",
  "status": 403,
  "detail": "No tiene permisos para realizar esta operación.",
  "instance": "/api/pagos/1/reembolso",
  "error": "No tiene permisos para realizar esta operación."
}
```

Lo arma un único helper, `ProblemDetails`, que usan los mappers de excepción y los pocos lugares que construyen la respuesta a mano, incluidos los 401 y 403 del contenedor, que antes eran HTML de Undertow y ahora pasan por `ErrorDeSeguridadServlet` (`error-page` en `web.xml`).

**Encabezados de seguridad y CSP (SCRUM-153).** `EncabezadosDeSeguridad` (`@WebFilter("/*")`) agrega a toda respuesta `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: same-origin`, `Permissions-Policy: camera=(), microphone=(), geolocation=(), payment=()` y una Content-Security-Policy de mismo origen (`default-src 'self'`), sin dominios externos porque no hace falta: no hay CDN de fuentes ni scripts (Vite empaqueta todo del propio origen) y el enlace de Jitsi se abre con `<a target="_blank">`, nunca en un iframe (por eso `Permissions-Policy` niega los cuatro: este origen no necesita cámara, micrófono, geolocalización ni cobrar). `style-src` admite `'unsafe-inline'` porque varios componentes de React usan `style={{...}}`; `script-src` se mantiene estricto (`'self'` solo). No incluye HSTS porque el entorno local corre sobre HTTP plano. El filtro corre también en la dispatch `ERROR`, no solo `REQUEST`: los 401/403 que arma el contenedor (`AutenticacionJwt` sin token válido, o un `auth-constraint` de `web.xml` sin el rol del caller) se resuelven con una redirección interna a `ErrorDeSeguridadServlet`, que es una dispatch distinta a la del pedido original, y sin cubrirla esos dos códigos quedarían sin estos encabezados. Las respuestas de `/api/*` llevan además `Cache-Control: no-store`, porque pueden traer datos de un usuario autenticado. `EncabezadosDeSeguridad` no toca `Server` ni `X-Powered-By`: un `setHeader(..., "")` deja esa línea en la respuesta igual, vacía, y ZAP (regla 10037, "Server Leaks Information via...") marca estos dos encabezados por su sola presencia, no por su valor. Verificado en vivo con `curl -s -D - -o /dev/null`: la respuesta real traía `X-Powered-By: ` y `Server: ` vacíos, puestos por el propio filtro.

**`X-Powered-By` y `Server` resueltos de raíz, no vaciados (SCRUM-153).** El primer escaneo de ZAP encontró `X-Powered-By` en `/mediconecta/` (index, los `.js`/`.css` del build de Vite, `logo.svg`), pero no en `/api/*`. No es un filtro propio: `jboss-cli --command="/subsystem=undertow/servlet-container=default/setting=jsp:read-resource"` mostró `x-powered-by => true`, el valor de fábrica de WildFly. Ese flag hace que Undertow agregue el encabezado a toda respuesta servida por el pipeline de servlets de un deployment con soporte JSP habilitado —al servlet por defecto que sirve los estáticos también, no solo a un `.jsp` real— en un punto posterior al `FilterChain`, por eso `EncabezadosDeSeguridad` no lo podía pisar ahí (sí podía en `/api`, porque JAX-RS no pasa por ese mismo pipeline). `deploy/mediconecta-setup.cli` ahora lo deshabilita (`write-attribute(name=x-powered-by, value=false)`, con guarda idempotente si el `setting` dejara de existir). `Server` nunca lo manda Undertow por defecto; no hace falta ningún cambio de configuración para que falte. Con el `setting` en `false` y el filtro sin tocar ninguno de los dos, ninguna línea llega a existir en la respuesta, en vez de existir vacía: así ZAP ya no tiene nada que marcar.

**Pruebas de inyección, XSS, mass assignment y SOAP malicioso (SCRUM-153).** `deploy/security-test.sh` repite contra la API desplegada los mismos payloads de inyección SQL/JPQL (`' OR '1'='1`, `'; DROP TABLE usuarios;--`, `1 OR 1=1`) como query param, como segmento de path y como email o contraseña del login, y confirma en cada caso que la conversión de tipo de JAX-RS o el `setParameter` de los 10 DAO cortan el payload antes de tocar el negocio (400 en un `@QueryParam` mal tipado, 404 en un `@PathParam`, 401 en un login con el payload como credencial), sin stack traces ni SQL en el cuerpo de la respuesta. Para XSS, registra usuarios y una consulta de historia clínica (diagnóstico y receta) con `<script>alert(1)</script>` y `<img src=x onerror=alert(1)>`, y verifica que el backend los devuelve intactos pero siempre dentro de JSON (`application/json`), nunca interpretados como HTML; la mitigación real está en el frontend, que no usa `dangerouslySetInnerHTML` ni `innerHTML` en ningún componente. Para mass assignment, confirma que un `id` en el cuerpo del registro no pisa el que genera la base, y que un `rol` distinto de PACIENTE sin sesión de administrador no se ignora en silencio como se asumía al principio, sino que `ServicioDeUsuarios.registrarUsuario` lo rechaza entero con 403 (`EJBAccessException`): más estricto que "se ignora", no más débil. Para el legado SOAP, manda DNI y número de afiliado con comillas, SQL y una cadena de 10 000 caracteres a `validarCobertura`; como `PadronDeAfiliados` busca en un `Map` en memoria sin ninguna base de datos de por medio, un payload así simplemente no matchea ninguna clave y vuelve un SOAP Fault `Client`, sin stack trace, y el legado sigue atendiendo pedidos normales después.

**Escaneo OWASP ZAP (SCRUM-153).** `deploy/security-test.sh --zap` corre el baseline de ZAP (`zap-baseline.py`, imagen `zaproxy/zap-stable`, con Ajax Spider) sin autenticarse, y deja el reporte HTML y JSON en `security/zap/` (se revisó que ninguno de los dos contenga tokens, contraseñas ni `Bearer`: la única coincidencia de "Authorization" es texto descriptivo de la regla de caché de ZAP, no un valor capturado). El baseline por diseño no descubre la SPA ni la API JSON como lo haría un usuario real: no sigue un `fetch` ni ejecuta rutas de React Router sin enlaces `<a href>` tradicionales. Esa cobertura la da `deploy/security-test.sh` contra los endpoints reales, no el spider.

**Resultado real de la corrida (SCRUM-153), con el WAR recompilado (filtro corregido) y `mediconecta-setup.cli` ya aplicado.** Contra el WildFly 41 local: **0 alertas High, 9 WARN, 59 PASS**.

| ID ZAP | Alerta | Dónde | Por qué |
|---|---|---|---|
| 10020, 10021, 10038, 10063 | Anti-clickjacking Header, X-Content-Type-Options Header Missing, CSP Header Not Set, Permissions Policy Header Not Set | Solo la página de bienvenida de WildFly (`/`, `/robots.txt`, `/sitemap.xml`, `wildfly.css`, `wildfly_logo.png`, `bkg.gif`, etc.) | No es la app: es el `ROOT.war` de fábrica de WildFly, fuera del alcance de `EncabezadosDeSeguridad` (mapeado a `/mediconecta/*`) |
| 10055 | CSP: style-src unsafe-inline | `/mediconecta/` | Aceptado: varios componentes de React usan `style={{...}}` (§7) |
| 90004 | Cross-Origin-Embedder-Policy Header Missing or Invalid | — | Informational/aceptado: la app no usa `SharedArrayBuffer` ni se embebe en un `iframe`; el aislamiento de origen cruzado no aplica |
| 10027 | Information Disclosure - Suspicious Comments | `/mediconecta/assets/index-*.js` | Informational: comentarios de licencias de librerías en el bundle minificado de Vite, no secretos |
| 10109 | Modern Web Application | `/mediconecta/` | Informational: ZAP detecta que es una SPA |
| 10049 | Non-Storable Content | — | Informational: describe el cacheo esperado, no una falla |

**`X-Powered-By` (10037) y `Server` ya no aparecen en ningún lado**, ni en `/mediconecta/` ni en la página de bienvenida: la regla 10037 desapareció del todo del reporte. **`Permissions-Policy` en `/mediconecta/` quedó corregido y verificado**: el único resabio de 10063 es en la página de bienvenida de WildFly (no la app, ver fila de arriba), fuera del alcance del filtro.

## 8. Calidad y pruebas

| Suite | Herramienta | Resultado observado |
|---|---|---|
| Backend: fachadas, adaptadores (con faults simulados), observadores, MDB, mappers, simuladores, gateway de IA e idempotencia, sin contenedor ni red | JUnit 5 y Mockito (`mvn verify`) | **690 pruebas, 0 fallas**, en 74 clases |
| SPA: API, fechas, paginado, historia, reclamos, próximo turno, panel de especialidad y concurrencia | Vitest | **83 pruebas** en 8 archivos |
| `ServicioDeRecordatorios` | Jest | **27 pruebas** en 3 suites |
| Cobertura de la capa de negocio (`*.negocio`), con gate 80/70 en el build | JaCoCo | **86,2 % de líneas** (1196/1387) y **86,5 % de ramas** (530/613); "All coverage checks have been met" |
| Mutación, con gate del 60 % | PIT | **87 %**: 627 mutaciones, 543 muertas; test strength 94 % |
| Análisis estático | SonarCloud (Quality Gate) | "QUALITY GATE STATUS: PASSED" |
| Accesibilidad y responsive de la SPA (SCRUM-154): diez pantallas, en mobile y desktop | Lighthouse 12.8 y axe-core 4.14 (WCAG 2.2 AA) | **100** de accesibilidad en las diez pantallas; **0 violaciones** de axe y 0 elementos cortados a 360, 768 y 1280 px (`accesibilidad/README.md`) |

Las seis primeras filas salen de la corrida de CI `46315197306` sobre `main` en `5dee829`, del 29/11/2026, que pasó completa en 3 min 33 s. Las cifras de cobertura se calcularon con la fórmula del paso "Resumen de cobertura" del CI sobre el `jacoco.csv` de esa corrida. El pipeline (`.github/workflows/ci.yml`) corre en cada push y PR a `main`: Vitest, Jest, `mvn verify` con el gate de JaCoCo, PIT y SonarCloud con `-Dsonar.qualitygate.wait=true`.

**Verificación en ejecución** contra WildFly 41, con una base nueva y `main` en `fe1495e` (PR #74 y la verificación de integración):

| Prueba | Resultado |
|---|---|
| `bash deploy/smoke-test.sh` | 120 correctas, 0 fallidas |
| `deploy/smoke-test.sh --resiliencia` | 162 correctas, 0 fallidas (corrida en vivo del 2026-11-28, con los pasos de fallback de SCRUM-146) |
| `newman run` (carpetas 00–03, 05–07, 08a y 09) | 74 pedidos, 121 aserciones, 0 fallidas |
| `deploy/demo-circuit-breaker.sh` | 17 correctas, 0 fallidas (corrida en vivo del 2026-11-28, reescrito para el fallback del video) |
| XXE contra el legado (SCRUM-140), bloque "proteccion contra XXE" de `deploy/smoke-test.sh` | 7 correctas, 0 fallidas: Fault Client, entidad sin resolver (`file:///`, URL e interna) y el legado sigue atendiendo |
| XXE del lado del cliente (SCRUM-140), paso 3b de `--resiliencia` con `deploy/LegadoHostil.java` | 5 correctas, 0 fallidas: la reserva falla y el legado hostil nunca recibe el pedido de la entidad |
| Recorridos de la SPA en un navegador headless | 8 de 8 |
| `deploy/security-test.sh --zap` (SCRUM-153: inyección, XSS, mass assignment, SOAP malicioso, encabezados, incluido en la misma corrida que el baseline) | **76 correctas, 0 fallidas**; ZAP: **0 High, 9 WARN, 59 PASS** (detalle en §7) |

La sección "Idempotency-Key y ETag" del smoke y la carpeta `10` de Postman (SCRUM-141) se agregaron después de esta verificación y todavía no se corrieron contra el servidor.

**Integración real.** `deploy/smoke-test.sh` recorre la API desplegada. Cubre seguridad y roles, turnos y holds, SOAP, telemedicina, cobro al confirmar, mensajería (sondea, porque los MDB consumen después del commit), afiliaciones, el formato Problem Details de los errores, la idempotencia y los ETag (SCRUM-141) y, con `--resiliencia`, las fallas controladas. La colección `postman/MediConecta-Demo.postman_collection.json` tiene 12 carpetas y 126 pedidos, del `00 - Setup` al `10 - Idempotency-Key y ETag (SCRUM-141)`, con su entorno.

**Revisión.** Los PR de código del sprint final pasaron una revisión automática antes del merge (§13). Los hallazgos que no bloqueaban quedaron registrados como trabajo futuro (§11).

**Carga (PR #76).** `load-tests/reserva-turnos.js` (k6) mide el flujo disponibilidad → reservar → cancelar. El detalle, con todas las corridas, está en `load-tests/README.md`.

**Carga objetivo (SCRUM-152).** Los Criterios de Testing piden 50 usuarios concurrentes durante 5 minutos sobre los 3 endpoints críticos, con p95 < 500 ms y menos de 1 % de errores. Es el escenario por defecto del script, y sus umbrales bajaron de 800 y 1000 ms a 500 ms. Lo que limitaba la medición 3 (p95 de 1074 ms con 50 VUs en un nodo) era PBKDF2 en cada pedido con HTTP Basic, unos 38 ms por verificación. Con JWT (SCRUM-145), PBKDF2 corre solo en el login, y cada pedido valida la firma HS256 del token. **La medición de la carga objetivo con JWT está pendiente**, y se corre contra el `docker compose` de SCRUM-148.

**Mediciones 1 y 2: sin mejora.** Se corrieron una y dos instancias en la misma máquina, sin repartir la CPU. La segunda instancia no sumó throughput: todas las corridas dieron entre 28 y 32 reservas/s. Cada pedido verifica PBKDF2, y Windows (EcoQoS) confinó las dos JVM a los 4 E-cores, así que se repartieron la misma CPU.

**Medición 3: dos nodos iguales.** Se armó un modelo de escalado horizontal en un i7-12700K:

- **Nodos:** cada WildFly fijado por afinidad a 4 P-cores propios.
- **Carga:** k6 en los E-cores.
- **Base:** un PostgreSQL compartido.
- **Corridas:** dos por configuración, de 5000 reservas cada una; se informa el promedio.

| VUs | Reservas/s (1 → 2 nodos) | Flujo p50 en ms (1 → 2) | Flujo p95 en ms (1 → 2) |
|---|---|---|---|
| 20 | 62,1 → 109,3 (+76 %) | 296 → 162 | 520 → 229 |
| 50 | 58,4 → 112,6 (+93 %) | 830 → 381 | 1074 → 690 |
| 100 | 56,3 → 105,7 (+88 %) | 1710 → 815 | 1985 → 1013 |

El componente escala porque el hold vive en la fila del turno: no hubo ningún 409. El límite es la CPU de cada nodo, por PBKDF2 en cada pedido, y no la base: PostgreSQL pasó de 0,1 a 0,4 núcleos.

El modelo tiene límites:

- los nodos comparten caché, memoria y disco, y no hay red entre ellos;
- hay una sola máquina para la base y k6;
- las corridas usaron el build `fe1495e`, anterior a #77. Por eso los errores (0 a 0,21 % de los pedidos) son todos un 500 de la carrera de `ExpiradorDeHolds.cancelar` que la prueba encontró y #77 corrigió.

En máquinas separadas, los números serían algo distintos.

**Después de esas corridas.** La tabla de verificación en ejecución es del build `fe1495e`. Con la autenticación JWT (SCRUM-145) llegaron cambios que esa tabla no refleja: `deploy/demo-circuit-breaker.sh` seguía autenticando con HTTP Basic y respondía 401 (DEF-16 del registro de defectos). Ya pasado a JWT, el 29/11 dio 15 correctas y 0 fallidas contra `docker compose`: son las 17 de la tabla menos los dos chequeos del log del servidor, que solo corren si se define `SERVER_LOG`. El despliegue del PR #97 (IA) registró, según su descripción, 146 correctas y 0 fallidas en el smoke test. El arranque con `docker compose up --build` (PR #82) quedó con todos los servicios sanos en 116 s en una corrida manual del 29/11, con imágenes base ya descargadas (condición G1 en el [ensayo de G1 a G9](ensayo-condiciones-g1-g9.md)).

## 9. Desafíos opcionales

| Desafío (§7 de la consigna) | Qué se hizo | Evidencia |
|---|---|---|
| Resiliencia ante fallas | Timeouts en los tres clientes externos; clasificación entre rechazo y caída; un circuit breaker por tercero (PR #37); fallback por integración con el sistema caído (SCRUM-146, [ADR 0012](adr/0012-fallbacks-ante-sistemas-externos-caidos.md)): cobertura pendiente, sala diferida y pago sin cobrar con reintento; la confirmación no depende del legado (reclamo por cola); compensación del cobro huérfano | §6; `deploy/smoke-test.sh --resiliencia` (162/0); `deploy/demo-circuit-breaker.sh` (15/0 el 29/11 contra `docker compose`, 17/0 con `SERVER_LOG`); carpeta `08` de Postman |
| Heterogeneidad tecnológica | `ServicioDeRecordatorios` en Node.js + NestJS, integrado con el tópico por AMQP 1.0. Se eligió AMQP porque por STOMP el `MapMessage` llega como bytes del formato interno de Artemis | `recordatorios/README.md`; `docs/arquitectura.md`; PR #69 y #70 (verificado contra un WildFly propio: durabilidad con Node caído, reconexión tras un `reload`, clave errónea rechazada) |
| Escalabilidad horizontal | Como el hold vive en la base (ADR 0001), dos WildFly con el mismo WAR comparten PostgreSQL. Con dos nodos iguales, el throughput subió entre 76 y 93 % y la latencia bajó a la mitad | §8; `load-tests/README.md` (PR #76) |
| ADR | Doce ADR (0001 a 0012) con alternativas y consecuencias | `docs/adr/` e índice en `docs/adr/README.md` (PR #66, #95 y #97, entre otros) |

## 10. Aprendizajes del equipo y qué cambiaríamos

### 10.1 Aprendizajes

1. **El contenedor tiene reglas que el compilador no ve.**
    - La primera versión del hold usaba `TimerService` dentro del `@Stateful`: compilaba y devolvía 500 en la primera reserva, porque la especificación no lo permite.
    - Su `cancelar` recorría `getTimers()` sin filtrar y cancelaba los temporizadores de todos los pacientes.
    - `REQUIRES_NEW` solo tiene efecto si la llamada cruza el proxy de otro bean: por eso los rastros viven en los DAO.
2. **La atomicidad de JTA termina en la red.** Diseñamos la confirmación como una transacción única, y en la Entrega N.º 2 tuvimos que documentar como límite conocido que el cobro HTTP quedaba afuera del rollback. Aprendimos a ordenar los efectos externos al final (el reembolso tiene la prioridad 200 a propósito, y hay un `flush` antes de llamar a la pasarela) y a compensar lo que no se puede ordenar.
3. **La concurrencia aparece al ejecutar, no en las pruebas de unidad.**
    - El barrido de holds pisaba una confirmación recién confirmada: se resolvió releyendo la fila al tomar el lock.
    - La cancelación competía con el envío del reclamo: se resolvió con `UPDATE` condicionales. Un lock no servía, porque el `REQUIRES_NEW` sobre la misma fila se habría esperado a sí mismo.
4. **Los valores por defecto engañan.** Cada uno de estos casos se descubrió probando contra el servidor real:
    - `hbm2ddl=update` no actualiza los `CHECK` de un enum.
    - Yasson convierte `1.5` en `1` y `"5"` en `5`.
    - Un cliente SOAP o REST sin timeouts explícitos retiene el hilo, la transacción y la fila del turno mientras el tercero no conteste.
    - STOMP no traduce un `MapMessage`.
5. **La documentación también se verifica contra el código.** Al redactar los ADR encontramos afirmaciones incorrectas en los documentos anteriores, que este documento ya no repite:
    - que un reintento del tópico les llegaría a todos los suscriptores, cuando Artemis reentrega por suscripción;
    - que un observador podía encolar un reclamo para un turno sin confirmar, cuando el `JMSContext` está enlistado;
    - que el bean stateful usaba su estado, cuando `turnoEnCursoId` nunca se lee.
6. **Integrar temprano es más barato.** Cinco PR del equipo llegaron a estar hasta 108 commits detrás de `main`. Rescatarlos exigió varios merges y resolver conflictos en `web.xml`, `App.tsx` y el smoke test. La lección: PR chicos, mergeados seguido.

### 10.2 La decisión de arquitectura que cambiaríamos

**Cobrar el copago con una sola llamada dentro de la transacción de la confirmación.** Lo decidimos así (ADR 0003) para que un rechazo vetara la confirmación en el mismo pedido, y para la base y JMS funciona. Pero el cobro es un efecto externo que el rollback no deshace. Cerrar ese hueco costó un observador `AFTER_FAILURE`, un estado nuevo (`COMPENSACION_PENDIENTE`), rastros en `REQUIRES_NEW`, la reparación del esquema y reordenar la cancelación: un PR de 33 archivos y unas 1.700 líneas agregadas (#72). Y todavía queda un caso límite en la cancelación.

Si empezáramos de nuevo, diseñaríamos el pago en dos fases desde el principio:

- en la confirmación, **preautorizar** el copago;
- **capturarlo** con un observador `AFTER_SUCCESS`, ya con el commit hecho;
- si la captura falla, reintentarla por una cola, como el reclamo.

Así el efecto externo irreversible ocurre solo después del commit, y la peor falla es una preautorización que vence sola, no dinero que hay que devolver. El costo: la pasarela simulada necesitaría dos operaciones, y la captura, sus propios reintentos.

**Lo que no cambiaríamos:** el hold en la fila del turno (ADR 0001). Es lo que hoy permite escalar a dos instancias y sobrevivir a un reinicio.

## 11. Trabajo futuro

Estos son los límites conocidos, todos documentados en el código, en los ADR o en los PR:

- **Temporizadores por instancia (ADR 0001).** El timer de un hold vive en la JVM que lo creó. Con un balanceador round-robin, la cancelación puede caer en la otra instancia, y el timer viejo sigue vivo: puede liberar antes de tiempo un hold nuevo del mismo turno. Solución: guardar `inicioHold` en el `info` del timer y compararlo al vencer. El estado del circuit breaker también es por instancia.
- **Sin invalidación de sesión server-side (SCRUM-145, ADR 0005).** El JWT no tiene lista de revocación ni refresh token: cerrar sesión en el frontend borra el token del navegador, pero el token sigue siendo válido en el servidor hasta que vence por su cuenta. El vencimiento corto (60 minutos) es el único límite a cuánto dura un token filtrado.
- **Sin clave de idempotencia hacia la pasarela.** Desde SCRUM-141, un reintento del paciente con la misma `Idempotency-Key` ya no vuelve a cobrar. Pero MediConecta no le manda una clave a la pasarela: un pago `INCIERTO` se concilia a mano, y una confirmación nueva, con otra clave, hace un cobro nuevo aunque el anterior se haya hecho. Una clave por intento de cobro hacia la pasarela lo resolvería.
- **Mensajería por instancia.** Artemis está embebido en cada WildFly, así que con dos instancias las colas y el tópico no se comparten. Haría falta un broker externo o un clúster.
- **Suscripciones durables huérfanas.** Los dos MDB del tópico usan suscripciones durables (SCRUM-136). Si se cambia un `clientId` o un `subscriptionName`, la suscripción anterior queda en el broker acumulando mensajes que nadie consume, y hay que borrarla a mano con jboss-cli.
- **Recordatorios de turnos cancelados.** No existe un evento `TurnoCancelado`, así que un recordatorio se envía aunque el turno se haya cancelado. Además, `registrar` devuelve la primera coincidencia, la API de Node no tiene autenticación (escucha solo en `127.0.0.1`) y los dos stacks dependen de la misma zona horaria.
- **Limitador de login en memoria.** Es por instancia, se pierde al reiniciar y tiene un tope de 10.000 emails. Con varios nodos debería vivir en la base o en una caché compartida.
- **Dos holds simultáneos.** El lock es del turno y no del paciente: dos reservas concurrentes del mismo paciente todavía pueden pasar las dos.
- **Sin `UNIQUE` en `usuarios.email`.** La unicidad del email la verifica `registrarUsuario` antes de insertar, así que dos registros simultáneos con el mismo email podrían pasar los dos.
- **Sala cancelada.** Después de cancelar un turno de telemedicina, `GET /api/telemedicina/turno/{turnoId}` responde 404, igual que un turno sin sala: no distingue la sala cancelada.
- **Canal real de notificación.** Las notificaciones y los recordatorios se "envían" con un log. Falta un canal de email o SMS.
- **Cancelación con el commit fallido.** Si el commit falla después del reembolso, el turno queda `CONFIRMADO` con el pago `REEMBOLSADO`.
- **Efectos externos sin compensar.** Quedan la sala creada en el proveedor cuando falla un paso posterior y la autorización del legado cuando el hold vence. El legado no tiene operación de anulación.
- **Configuración duplicada.** `ServicioDeFacturacion.MAX_INTENTOS` y `max-delivery-attempts` tienen que coincidir a mano.
- **IA (ADR 0011).** El límite de consultas por paciente vive en la memoria de cada nodo, como el del login. El respaldo por palabras clave es básico: orienta, pero acierta menos que el modelo. Cada sugerencia del modelo tiene costo por tokens.

## 12. Participación del equipo

`git shortlog -sn --no-merges` sobre `main` cuenta 232 commits sin merges entre el 07/09 y el 17/11. Algunos integrantes aparecen con dos identidades de git, que se suman:

| Integrante | Identidades de git | Commits |
|---|---|---|
| Mantegazza, Juan Pablo | "Juan Pablo Mantegazza" (118) y "Juampiman" (41) | 159 |
| Castro, Martina | "martucastro" | 28 |
| López Scala, Manuel | "Manu" | 19 |
| Perez Ciccone, Luca | "Luca Perez Ciccone" | 16 |
| Pereyra Metnik, Gonzalo | "Gonzalo Pereyra Metnik" | 10 |

El conteo no mide toda la participación. Los PR de Martina (#38 y #40), de Gonzalo (#34) y el circuit breaker de Manuel (#37) se pusieron al día con `main` sin reescribir su historia, y el otro de Manuel (#60) se integró tal cual: todos conservan su autoría. Además, 108 de los commits de "Juan Pablo Mantegazza" son del 15 al 17/11: corresponden a la auditoría de la Entrega N.º 2 y al sprint final, hechos con Claude Code desde su sesión (§13).

## 13. Declaración de uso de inteligencia artificial generativa

Según lo pide la cátedra, declaramos el uso de **Claude Code** (Anthropic), un asistente de programación basado en modelos de lenguaje, durante todo el proyecto.

- **Durante el cuatrimestre.** Se usó para redactar y consolidar la documentación, contrastándola con el código; para revisar código y detectar inconsistencias entre la documentación y la implementación; y para generar código repetitivo (DTO, pruebas de unidad y scripts de verificación).
- **Entrega N.º 2 (15 y 16/11).** Se usó para auditar la plataforma con pruebas contra la aplicación desplegada y para implementar las correcciones, integradas en los PR #50 a #59.
- **Sprint final (desde el 17/11).** El uso fue intensivo y con orquestación de varios agentes. Una sesión coordinadora repartía tareas acotadas a agentes que trabajaban en copias aisladas del repositorio (git worktrees) y se usó para:
    - **implementar los PR #66 a #72 y #74 a #77:**
        - los ADR, las interfaces `*Local` y la presentación de obras sociales;
        - el panel del administrador;
        - el componente NestJS y su corrección de persistencia;
        - el endurecimiento de seguridad y la compensación del cobro huérfano;
        - el smoke final, el detalle del fault SOAP, la prueba de carga y la carrera del expirador;
    - **rescatar los PR del equipo** (#34, #38, #40 y #37), mergeando `main` en sus ramas sin reescribir su historia y, en el caso de #37, llevando el circuit breaker a los adaptadores actuales;
    - **correr las verificaciones:** el smoke, newman, la demo del circuit breaker y las mediciones de k6;
    - **revisar automáticamente cada PR** antes del merge, con cuatro enfoques: riesgo, resiliencia, legibilidad y confiabilidad;
    - **redactar este documento**, verificado contra el código.

**IA dentro del producto.** Además del desarrollo, el sistema usa un modelo de lenguaje en tiempo de ejecución: Claude (`claude-opus-5-5` por defecto) por el SDK `anthropic-java`, solo a través del gateway de §5.6 ([ADR 0011](adr/0011-gateway-de-ia-para-sugerir-especialidad.md)).

**Detalle verificable.** La [declaración de uso de IA](declaracion-uso-de-ia.md) registra lo que consta en el repositorio: 42 commits con el trailer `Co-Authored-By` de tres modelos (Claude Opus 5.5, Claude Opus 5 (1M context) y Claude Sonnet 5), 47 de 100 PR con el pie de Claude Code, los casos en que algo estaba mal y cómo se detectó, y la tabla que cada integrante completa con herramienta y versión, prompt representativo, qué aceptó y qué descartó. Los dos rastros son un piso: los commits del sprint final hechos desde la sesión de Juan Pablo no llevan el trailer. Ninguno de los 45 PR mergeados con el pie de Claude Code tiene una revisión registrada en GitHub: los mergeó la cuenta "Juampiman", y la revisión automática de cada PR la hizo también un modelo de IA.

El equipo fijó el alcance y las prioridades, revisó e integró cada cambio, y cada PR incluye sus pruebas automatizadas. Las decisiones de arquitectura (el stack, los componentes, el criterio síncrono o asincrónico y las registradas en los ADR) son del equipo y se tomaron durante el cuatrimestre. Cada integrante debe poder explicar y defender individualmente cualquier parte del código o del diseño, incluido lo producido con asistencia de IA.
