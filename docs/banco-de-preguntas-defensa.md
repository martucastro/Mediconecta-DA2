---
title: "MediConecta - Banco de preguntas para la defensa final"
---

# Banco de preguntas para la defensa final

Material para el ensayo de la defensa individual (SCRUM-115). La cátedra lo plantea así:

> "Defensa individual: cualquier integrante puede tener que responder sobre cualquier parte del
> sistema, del código o de los tests."
>
> "La nota es individual: si alguien no puede explicar su parte o los tests que escribió, puede
> desaprobar aunque el grupo apruebe."
>
> "IA generativa: declárenla. Un “CUMPLE” dictaminado por IA sin evidencia cuenta como NO
> VERIFICABLE."

Cada pregunta trae los puntos que una buena respuesta tiene que cubrir y la evidencia que hay que
poder mostrar en pantalla. Todo lo que figura en "Respuesta" y "Evidencia" está verificado contra
`main`. Lo que solo existe en un PR abierto lo dice explícitamente, con el número de PR: en la
defensa no se presenta como hecho.

## Cómo correr el ensayo

1. **Rondas cruzadas.** Cinco rondas. En cada una, cada integrante pregunta una vez y responde una
   vez, siempre sobre un área que **no** hizo (tabla de abajo). La ronda 5 usa las preguntas trampa.
2. **Tiempo.** 2 minutos para responder y 1 minuto más para mostrar la evidencia. Quien pregunta
   controla el tiempo y marca qué puntos clave se cubrieron.
3. **Regla de evidencia.** Toda respuesta termina señalando algo concreto: un archivo y su línea,
   el nombre de un test o un comando que se puede correr. "Lo hizo la IA" no es una respuesta: el
   uso de IA está declarado (documento final, §13), y quien firmó el commit tiene que poder
   explicarlo.
4. **Registro.** Anotar las preguntas que no salieron bien y repetirlas en la ronda siguiente con
   otra persona.

### Áreas propias (según Jira y git)

| Integrante | Áreas propias (no se le pregunta sobre ellas) |
|---|---|
| Juan Pablo Mantegazza | Eje A (ADR, documentación), Patrones y ADRs, Eje E (IA, SCRUM-144) |
| Martina Castro | UI del frontend, Sonar y CI, matriz de trazabilidad |
| Gonzalo Pereyra Metnik | Eje B (plan de QA, cobertura, Sonar, CI), patrón State |
| Luca Perez Ciccone | Carga k6, responsive y Lighthouse, build con un comando, Idempotency-Key y ETag |
| Manuel Lopez Scala | Eje C (fallback, MDB durables, Postman), XXE en SOAP, Integración entre componentes |

### Rotación

Cada celda dice "responde ← pregunta". Nadie responde sobre su propia área.

| Ronda | Juan Pablo | Martina | Gonzalo | Luca | Manuel |
|---|---|---|---|---|---|
| 1 | Eje B ← Gonzalo | Eje C ← Manuel | Eje D ← Luca | Eje E ← Juan Pablo | Eje A ← Martina |
| 2 | Eje C ← Luca | Eje D ← Gonzalo | Integración ← Manuel | Patrones ← Juan Pablo | Eje B ← Martina |
| 3 | Eje D ← Manuel | Patrones ← Juan Pablo | Eje E ← Luca | Eje A ← Martina | Eje E ← Gonzalo |
| 4 | Integración ← Gonzalo | Eje E ← Luca | Eje C ← Manuel | Eje D ← Juan Pablo | Patrones ← Martina |
| 5 | Trampa ← Martina | Trampa ← Gonzalo | Trampa ← Luca | Trampa ← Manuel | Trampa ← Juan Pablo |

En cada ronda, quien pregunta elige dos preguntas del grupo indicado.

---

## Eje A: historias de usuario y documentación (25 %)

**A1. ¿Cuántas historias de usuario hay en alcance y cómo se demuestra que cada una tiene un test?**

- 30 HU en la documentación funcional, por rol (paciente, profesional, administrador), más los
  sistemas externos y las historias transversales.
- La matriz de trazabilidad cita, por HU, la clase de test que la cubre: 29 tienen al menos un test
  automatizado y 1 no (la SPA, pantallas distintas del login). Esa se declara, no se esconde.
- La unidad de trazabilidad es la clase de test; los nombres de los métodos describen el escenario.

Evidencia: [matriz-de-trazabilidad.md](matriz-de-trazabilidad.md) (sección "Resumen"),
[documentacion-funcional.md](documentacion-funcional.md).

**A2. Tomen la HU "Reservar un turno (con hold temporal)". ¿Cuáles son sus criterios de aceptación y qué test prueba cada uno?**

- `DISPONIBLE` → `EN_HOLD` con `inicioHold`: `TurnoEstadoTest.disponibleSeReservaYQuedaEnHold`.
- El hold vence a los 5 minutos y lo libera `ExpiradorDeHolds`:
  `ExpiradorDeHoldsTest.elBarridoLiberaUnHoldVencido` y
  `unHoldDeExactamenteCincoMinutosTodaviaNoLoLiberaElBarrido` (el borde exacto).
- Reservar un turno que no está `DISPONIBLE` da 409: `TurnoEstadoTest.transicionesInvalidasDesdeEnHold`
  y `ServicioDeTurnosTest.reservarUnTurnoRetenidoDiceQueEstaReservadoEnPalabras`.
- Solo reserva un `PACIENTE` (`@RolesAllowed`).

Evidencia: [documentacion-funcional.md](documentacion-funcional.md), sección "Reservar un turno";
`POST /api/turnos`.

**A3. ¿Qué es un ADR, qué formato usan y cuántos hay?**

- Formato Nygard: contexto, decisión, alternativas consideradas (con el motivo del descarte) y
  consecuencias positivas **y negativas**.
- En `main` hay seis: 0001 a 0006. Los ADR 0007 a 0010 (DAO, Facade, Factory, Circuit Breaker) están
  en el PR #95 y el 0011 (IA) en el PR #97, ninguno mergeado.
- Ojo: la tabla de desafíos del documento final (§9) todavía dice "Cuatro ADR". Está desactualizada.

Evidencia: [adr/README.md](adr/README.md), [documento-final.md](documento-final.md) §3 y §9.

**A4. ¿Cómo registran los defectos y cumplen el criterio de salida?**

- 11 defectos registrados: 9 cerrados y 2 abiertos (DEF-10, Menor, y DEF-11, Mayor).
- Criterio de salida de la cátedra: 0 bloqueantes, 0 críticos, ≤ 3 mayores con workaround. Hoy hay 1
  mayor abierto, con workaround.
- Cada defecto tiene severidad, pasos, esperado contra obtenido, causa raíz (si está cerrado) y
  workaround (si está abierto). No se omite ninguno conocido (condición G9).

Evidencia: [registro-de-defectos.md](registro-de-defectos.md), sección "Resumen".

**A5. ¿Qué niveles de prueba define el plan y qué deja fuera de alcance?**

- Niveles: unitario (JUnit 5 + Mockito, Vitest, Jest), integración contra la API desplegada
  (`deploy/smoke-test.sh`, Newman), resiliencia, carga (k6) y seguridad (OWASP ZAP).
- Fuera de alcance: las pantallas de la SPA distintas del login, el enganche de la sala de video por
  la SPA, y `recordatorios/` en el smoke de integración.
- El plan dice que no hay funcionalidad de IA en el sistema: es cierto en `main` y deja de serlo si se
  mergea el PR #97.

Evidencia: [plan-de-pruebas.md](plan-de-pruebas.md) §1 y §3.

**A6. ¿Cómo está declarado el uso de IA en la documentación?**

- Se declara Claude Code: redacción y revisión de documentación, código repetitivo y pruebas durante
  el cuatrimestre; auditoría de la Entrega N.º 2; y en el sprint final, orquestación de agentes en
  worktrees, implementación de PR, verificaciones y revisión automática de cada PR.
- Las decisiones de arquitectura (stack, componentes, criterio síncrono o asincrónico, ADR) son del
  equipo.
- El plan de pruebas agrega: ningún "CUMPLE" se apoya en un dictamen de IA sin test ejecutado. El
  detalle por herramienta (Entregable #7) figura como "a completar".

Evidencia: [documento-final.md](documento-final.md) §13, [plan-de-pruebas.md](plan-de-pruebas.md) §9.

**A7. ¿Qué recorre el guion de la demo final y qué se corre antes de entrar?**

- 25 minutos, con los tres roles; cada integración se muestra en el momento en que actúa (SOAP al
  reservar, REST al confirmar, tópico y cola después del commit).
- Antes: `deploy/smoke-test.sh --rapido --resiliencia --reinicio` tiene que terminar con
  "0 fallidas".
- Un paciente solo puede tener un hold vigente: si una reserva quedó sin confirmar, la siguiente da
  409.

Evidencia: [guion-demo-final.md](guion-demo-final.md) §0 y §1.

---

## Eje B: código y tests (25 %)

**B1. ¿Cómo hace la cobertura para romper el build si baja?**

- `pom.xml`, ejecución `jacoco-check-negocio` en la fase `verify`, con `haltOnFailure` y solo sobre
  `**/negocio/**`: mínimo 0,80 de líneas y 0,70 de ramas.
- El CI corre `mvn -B -ntp verify`, así que una caída por debajo del umbral pone el job en rojo.
- Medido: capa de negocio 81,8 % de líneas y 85,1 % de ramas. Se verificó subiendo el mínimo: el
  build falla.

Evidencia: `pom.xml` (plugin `jacoco-maven-plugin`), `.github/workflows/ci.yml`,
[plan-de-pruebas.md](plan-de-pruebas.md) §8. Comando: `mvn verify`.

**B2. ¿Qué es mutation testing y cómo lo aplican?**

- PIT introduce cambios pequeños en el código (invierte una condición, cambia un valor de retorno) y
  vuelve a correr los tests. Un mutante "muere" si algún test falla. El score es muertos sobre total:
  mide si los tests verifican algo, no solo si recorren líneas.
- Configuración: `targetClasses` `ar.edu.uade.da2.mediconecta.*.negocio.*` y `mutationThreshold` 60:
  por debajo, la goal falla.
- Resultado: 85 % (549 mutaciones, 467 muertas), test strength 96 %.

Evidencia: `pom.xml` (plugin `pitest-maven`), paso "Mutation testing (PIT)" de
`.github/workflows/ci.yml`. Comando:
`mvn -Dskip.frontend=true test-compile org.pitest:pitest-maven:mutationCoverage`.

**B3. ¿Cómo garantizan que toda transición inválida del turno responde 409?**

- Patrón State: cada constante de `EstadoTurno` sobreescribe solo las transiciones válidas; por
  defecto, toda transición lanza `ConflictoDeNegocioException`, que `ConflictoDeNegocioMapper`
  traduce a 409 en Problem Details.
- `TurnoEstadoTest` cubre las 16 celdas (4 estados × 4 acciones): los cuatro
  `transicionesInvalidasDesde*` y los casos válidos.
- Se quitó el `setEstado` público: el estado solo cambia por transiciones. Los tests usan
  `TurnoTestSupport.forzarEstado`, que es solo de test.

Evidencia: [ADR 0006](adr/0006-patron-state-en-la-entidad-turno.md),
[`EstadoTurno.java`](../src/main/java/ar/edu/uade/da2/mediconecta/turnos/datos/EstadoTurno.java),
`TurnoEstadoTest`, [diagramas/estados-turno.md](diagramas/estados-turno.md).

**B4. ¿Por qué reservar y confirmar validan en dos pasos (`verificar<Acción>()` y después la transición)?**

- El orden tiene que ser validar → disparar el evento CDI → mutar. El observador (cobertura, cobro,
  sala) ve el turno en su estado previo; si falla, la transacción revierte sin dejar un hold ni una
  confirmación a medias.
- Con un único método llamado después del evento, un turno inválido pagaría el copago o llamaría a la
  obra social antes del 409 (alternativa C del ADR 0006).
- Tests: `ServicioDeTurnosTest.reservarAvisaConElPacienteYaAsignadoYAntesDeRetener`,
  `confirmarAvisaAntesDeMarcarElTurnoConfirmado` y `TurnoEstadoTest.verificarNoCambiaElEstado`.

Evidencia: [ADR 0006](adr/0006-patron-state-en-la-entidad-turno.md), decisión 3 y alternativa C.

**B5. ¿Cómo prueban la expiración del hold sin esperar 5 minutos?**

- `ExpiradorDeHolds` usa un `Clock` que los tests reemplazan por un reloj fijo.
- Se prueban los bordes: `unHoldDeExactamenteCincoMinutosTodaviaNoLoLiberaElBarrido`,
  `elMismoHoldSeLiberaCuandoElRelojAvanza`.
- Y las carreras: `elBarridoNoLiberaUnTurnoQueSeConfirmoMientrasTanto`,
  `elBarridoNoLiberaElHoldNuevoDeOtroPaciente`.

Evidencia: `ExpiradorDeHoldsTest`, [ADR 0001](adr/0001-estado-del-hold-en-la-fila-del-turno.md)
(consecuencias positivas).

**B6. ¿Cómo prueban el adaptador SOAP sin tener el legado levantado?**

- `SistemaDeObraSocialSoapTest` reemplaza `nuevoPuerto` con un spy y simula un `SOAPFault`.
- Cubre las tres salidas: respuesta (con o sin cobertura), fault `Client` (dato inválido, 400) y
  cualquier otra falla (no disponible, 503): `unFaultDelClienteEsUnPedidoRechazadoYConservaElMensajeDelLegado`,
  `unFaultDelServidorEsUnLegadoNoDisponibleNoUnDatoInvalido`,
  `unTimeoutOUnaConexionRechazadaEsUnLegadoNoDisponibleConSuCausa`.
- Los tests unitarios corren sin contenedor ni red.

Evidencia: [ADR 0004](adr/0004-adapter-para-el-legado-soap.md), alternativa A; `mvn test`.

**B7. ¿Qué suites tienen y cuántas pruebas hay?**

- JUnit 5 + Mockito en `src/test` (56 clases de test), Vitest en `frontend/src` (6 archivos) y Jest en
  `recordatorios/`. El CI corre las tres.
- Mostrar el número de una corrida, no el de un documento: el documento final informa 450 pruebas en
  53 clases (commit `fe06185`) y el plan de pruebas, 497 en 56. Son corridas de fechas distintas.
- SPA: 58 pruebas; `recordatorios`: 27.

Evidencia: `mvn test`, `npm test` en `frontend/` y en `recordatorios/`;
[plan-de-pruebas.md](plan-de-pruebas.md) §8; [documento-final.md](documento-final.md) §8.

**B8. ¿Qué es el Quality Gate de Sonar y cómo lo controla el CI?**

- Es el conjunto de condiciones que el análisis estático tiene que cumplir. La cátedra pide: 0 bugs
  Blocker o Critical, 0 vulnerabilidades, duplicación ≤ 3 %, ratings A y 100 % de hotspots revisados.
- El CI corre `mvn sonar:sonar -Dsonar.qualitygate.wait=true`: el paso espera el resultado del gate y
  falla si no aprueba.
- El paso solo corre si existe el secreto `SONAR_TOKEN`; sin él, se saltea.
- El estado actual se muestra en vivo con el badge del README, no de memoria.

Evidencia: `.github/workflows/ci.yml` (paso "Analisis de SonarCloud (Quality Gate)"), `README.md`
(badge), proyecto `martucastro_Mediconecta-DA2`.

**B9. ¿Qué proporción de casos negativos y de borde tiene la suite?**

- La cátedra pide al menos 40 %.
- Respuesta honesta: no está medido con un número. El plan sostiene que la suite es fuertemente
  negativa (rechazos 401, 403, 409, 400 y 503, faults simulados, holds vencidos, concurrencia) y deja
  la formalización para la especificación de casos (Entregable #3).
- Ejemplos para mostrar: `TurnoEstadoTest` (11 de las 16 celdas son transiciones inválidas),
  `TokenJwtTest` (casi todos sus casos son tokens inválidos).

Evidencia: [plan-de-pruebas.md](plan-de-pruebas.md) §3, "Distribución positivo / negativo / borde".

---

## Eje C: integración (20 %)

**C1. ¿Por qué un tópico para `TurnoConfirmado` y una cola para los reclamos?**

- El tópico reparte un hecho consumado a varios interesados, cada uno con su copia:
  `NotificacionMDB`, `TurnoConfirmadoFacturacionMDB` y el servicio NestJS de recordatorios.
- La cola es un trabajo para un único consumidor (`ReclamoMDB`), con reintentos propios y una DLQ
  dedicada.
- Con una sola cola para los dos interesados, notificaciones y facturación competirían por el mismo
  mensaje. Procesar el reclamo en el suscriptor del tópico tampoco sirve: la política de reentrega
  de Artemis se configura por dirección y rige para todas las suscripciones del tópico.

Evidencia: [ADR 0002](adr/0002-topico-para-avisar-cola-para-el-reclamo.md), alternativas B y C;
`deploy/mediconecta-setup.cli`.

**C2. ¿Qué pasa si el broker o el servidor se caen en medio de una confirmación?**

- `confirmarTurno` publica con un `JMSContext` enlistado en la transacción JTA: el mensaje sale recién
  en el commit, y si hay rollback no sale. Turno, `Pago` aprobado, sala y mensaje se confirman juntos.
- Si la caída es antes del commit, la base y el mensaje se revierten. El cobro en la pasarela no se
  revierte solo: para el rollback está `CompensacionDeCobro` (`AFTER_FAILURE`). Si el proceso muere
  y no hay rollback ordenado, queda el rastro `PENDIENTE` del `Pago`, que se guardó en `REQUIRES_NEW`
  antes de llamar a la pasarela. Este último caso no tiene un test: decirlo así.
- Si la caída es después del commit, el mensaje está en el journal y los dos MDB tienen suscripción
  durable (`subscriptionDurability=Durable`): se entrega al volver. Lo demuestra
  `deploy/smoke-test.sh --reinicio`.

Evidencia: [documento-final.md](documento-final.md) §5.4 y §6;
`NotificacionMDBTest.laSuscripcionEsDurableConIdentificadoresPropios`.

**C3. ¿Cómo funcionan los reintentos y la DLQ del reclamo?**

- `ReclamoMDB` lee `reclamoId` y `JMSXDeliveryCount` y llama a `procesarReclamo(reclamoId, intento)`.
- Rechazo definitivo (fault `Client`): `EN_REVISION_MANUAL`, sin relanzar. Falla transitoria antes
  del intento 5: registra el intento en `REQUIRES_NEW` y relanza para que Artemis reentregue. En el
  intento 5: `EN_REVISION_MANUAL` y el mensaje se confirma.
- La cola tiene `max-delivery-attempts=5` y una demora de 2 s que se duplica hasta 30 s (se observaron
  +2, +4, +8 y +16 s). `ReclamosFacturacionDLQ` recibe solo errores no previstos, como una base caída.
- Debilidad: `ServicioDeFacturacion.MAX_INTENTOS` y `max-delivery-attempts` se sincronizan a mano.

Evidencia: `ServicioDeFacturacionTest.procesarConFallaTransitoriaPorDebajoDelMaximoRegistraElIntentoYRelanza`,
`procesarConFallaTransitoriaEnElUltimoIntentoQuedaEnRevisionManualSinRelanzar`,
`procesarConRechazoDefinitivoQuedaEnRevisionManualInmediatoSinRelanzar`; `deploy/mediconecta-setup.cli`.

**C4. La entrega es "al menos una vez". ¿Cómo evitan procesar dos veces el mismo mensaje?**

- `Notificacion.turnoId` y `Reclamo.turnoId` son `UNIQUE`: una segunda entrega choca y se descarta sin
  error.
- `registrarReclamo` no crea un segundo reclamo para el mismo turno, y `procesarReclamo` solo procesa
  reclamos `PENDIENTE`.
- Tests: `NotificacionMDBTest.unMensajeDuplicadoSeEntregaAlServicioSinErrorYSinReintento`,
  `ServicioDeFacturacionTest.siYaExisteUnReclamoParaElTurnoEsIdempotente` y
  `procesarUnReclamoYaEnviadoEsIdempotenteYNoLlamaAlCanal`.

Evidencia: [documento-final.md](documento-final.md) §5.4.

**C5. ¿Cuándo responde la API 400, 409, 502 o 503?**

- 400 (`DatosInvalidosException`): el pedido está mal (fault `Client` del legado, JSON con un tipo
  incorrecto). Reintentarlo igual no sirve.
- 409 (`ConflictoDeNegocioException`): el pedido es válido, pero el estado no lo permite (transición
  inválida, pago rechazado, franja repetida).
- 502 (`PasarelaNoDisponibleException`): la pasarela no respondió, dio 5xx, 408 o 429, o el cobro
  quedó `INCIERTO`.
- 503 (`ObraSocialNoDisponibleException`, `ProveedorDeVideoNoDisponibleException`), con
  `Retry-After: 30`.
- El criterio: un rechazo (400 o 409) no se reintenta; una caída (502 o 503) sí.

Evidencia: los mappers del paquete raíz (`DatosInvalidosMapper`, `ConflictoDeNegocioMapper`,
`PasarelaNoDisponibleMapper`, `ObraSocialNoDisponibleMapper`) y sus `*MapperTest`;
[documento-final.md](documento-final.md) §5.1 y §5.3.

**C6. ¿Cómo se abre y se cierra el circuit breaker?**

- CERRADO → ABIERTO tras 3 fallas consecutivas de tipo "no disponible"; queda abierto 10 s; después
  SEMIABIERTO deja pasar una sola llamada de prueba, que lo cierra o lo vuelve a abrir.
- Solo cuenta la falta de respuesta (timeout, conexión rechazada, 5xx, respuesta vacía). Un rechazo
  de negocio no lo abre.
- Umbral y tiempo son propiedades de sistema (`mediconecta.<obrasocial|pasarela|video>.cb.umbral` y
  `.cb.abiertoMs`), que se cambian en caliente con `jboss-cli`.
- Es una clase propia porque `standalone-full.xml` no trae MicroProfile Fault Tolerance.

Evidencia: [`CircuitBreaker.java`](../src/main/java/ar/edu/uade/da2/mediconecta/comun/resiliencia/CircuitBreaker.java);
`CircuitBreakerTest.seAbreAlLlegarAlUmbralYFallaRapidoSinLlamar`,
`vencidoElTiempoUnaLlamadaDePruebaCierraElCircuito`, `siLaPruebaFallaVuelveAAbrirse`;
`PasarelaDePagoRestClientTest.unRechazoDelPagoNoAbreElCircuito`; `deploy/demo-circuit-breaker.sh`
(17 correctas).

**C7. ¿Qué pasa si el legado SOAP no responde al reservar?**

- El adaptador espera 2 s de conexión y 5 s de respuesta. Después lanza
  `ObraSocialNoDisponibleException` (`rollback = true`): 503 con `Retry-After: 30`, y el turno sigue
  `DISPONIBLE`.
- El afiliado de prueba OS-5005 tarda 30 s; la reserva responde 503 a los 5 s.
- Reservar como particular con un aviso se descartó: mostraría un copago que puede no ser el real
  (ADR 0004, alternativa E).
- Fallback degradado (la reserva sigue con la cobertura pendiente): **pendiente de merge del PR #85**.
  En `main` la respuesta es 503.

Evidencia: `ServicioDeTurnosTest.conElLegadoCaidoLaReservaFallaEnteraYElTurnoSigueDisponible`;
`deploy/smoke-test.sh --resiliencia`; [ADR 0004](adr/0004-adapter-para-el-legado-soap.md).

**C8. ¿Qué son Idempotency-Key y ETag/If-Match, y cómo los usan? (pendiente de merge del PR #79)**

- Idempotency-Key, en reservar y confirmar (`ServicioDeIdempotencia`): misma clave y mismo pedido →
  devuelve la respuesta guardada sin volver a ejecutar (no reserva ni cobra dos veces). Misma clave
  con otro pedido → 422. Dos pedidos simultáneos con la misma clave → el segundo choca contra el
  `UNIQUE` y recibe 409. La clave se guarda en la misma transacción que la operación y solo se
  guardan las respuestas exitosas. Viven 24 horas.
- ETag: la `@Version` del turno entre comillas. `If-None-Match` en lecturas: 304 si coincide.
  `If-Match` en confirmar y cancelar: 412 si ninguna etiqueta coincide (comparación fuerte).
- En `main` no existe; el documento final lista como trabajo futuro la falta de clave de idempotencia
  hacia la pasarela.

Evidencia (rama `feature/SCRUM-141-idempotency-etag`): `ServicioDeIdempotenciaTest`,
`CondicionesDeVersionTest`, `ServicioDeTurnosPrecondicionesTest`, `VersionDesactualizadaMapperTest`.

**C9. ¿Qué significa p95 y cumplen p95 < 500 ms?**

- p95 es el valor por debajo del cual queda el 95 % de los pedidos: mide la cola lenta, no el
  promedio.
- En `main`, los umbrales de `load-tests/reserva-turnos.js` son 800 ms (disponibilidad y cancelar) y
  1000 ms (reservar). La medición 3 dio un p95 del flujo de 1074 ms con 50 VUs en un nodo y 690 ms con
  dos, con el build `fe1495e`, anterior a JWT.
- El límite era PBKDF2 en cada pedido. JWT (ADR 0005) lo deja solo en el login. El PR #84 dejó el
  script con el escenario de la cátedra (50 VUs, 5 min, p95 < 500 ms); la caché de verificaciones
  que planeaba se descartó al pasar a JWT, y la corrida de 5 minutos con reporte está pendiente.
- Respuesta honesta: hoy no hay una medición que demuestre p95 < 500 ms con 50 VUs durante 5 minutos.

Evidencia: `load-tests/README.md`, [documento-final.md](documento-final.md) §8. Comando:
`k6 run load-tests/reserva-turnos.js`.

---

## Eje D: seguridad (20 %)

**D1. ¿Por qué JWT y no HTTP Basic?**

- Con Basic, la contraseña viaja en cada pedido y no vence nunca mientras la pestaña esté abierta.
- Cada pedido con Basic verificaba PBKDF2 de 120.000 iteraciones: la medición de carga mostró que ese
  costo de CPU era el límite de escala. Con JWT se paga una vez, en el login, y cada pedido verifica
  una firma HMAC-SHA256.
- El token vence a los 60 minutos (`mediconecta.jwt.ttlSegundos`). `web.xml` y los `@RolesAllowed`
  no cambiaron, porque dependen de `notifyContainerAboutLogin` y no del mecanismo.
- Se descartó una sesión de servidor (rompe el diseño sin estado de ADR 0001) y un JWT hecho a mano
  (riesgo de criptografía propia).

Evidencia: [ADR 0005](adr/0005-jwt-en-vez-de-http-basic.md);
[`TokenJwt.java`](../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/negocio/TokenJwt.java).

**D2. ¿Qué pasa con un JWT inválido: `alg=none`, firma alterada, vencido o firmado con otra clave?**

- `TokenJwt.verificar` exige exactamente `HS256` antes de mirar la firma, recalcula la firma con
  `MACVerifier` y chequea el vencimiento sin tolerancia.
- `AutenticacionJwt` trata cualquier token inválido como ausente: 401 en un recurso protegido, con
  `WWW-Authenticate: Bearer` solo si el pedido no trae `X-Requested-With`.
- Sin `MEDICONECTA_JWT_SECRETO` o con menos de 32 bytes, el despliegue no arranca.

Evidencia: `TokenJwtTest.unTokenConAlgNoneEsInvalido`, `unTokenConLaFirmaAlteradaEsInvalido`,
`unTokenVencidoEsInvalido`, `unTokenFirmadoConOtraClaveEsInvalido`, `conUnSecretoCortoNoArranca`;
`AutenticacionJwtTest.unTokenVencidoOConFirmaAlteradaEsComoNoTenerToken`; bloque
"JWT: tokens invalidos (SCRUM-145)" de `deploy/smoke-test.sh`.

**D3. ¿Cómo se previene BOLA/IDOR en la historia clínica?**

- `@RolesAllowed` no ve los argumentos: sabe que el caller es PACIENTE, no si la historia es suya. Por
  eso la regla es programática.
- `verificarQuePuedeLeerLaHistoria` deja pasar a PROFESIONAL y ADMINISTRADOR; a un paciente lo
  resuelve por el email del token y compara su id con el pedido. Si no coincide, `EJBAccessException`,
  que `AccesoDenegadoMapper` traduce a 403.
- El error no revela si el id existe ni qué rol tiene.

Evidencia: [`ServicioDeHistoriaClinica.java`](../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/ServicioDeHistoriaClinica.java)
(`verificarQuePuedeLeerLaHistoria`); `ServicioDeHistoriaClinicaAutorizacionTest.unPacienteNoLeeLaHistoriaDeOtro`
y `elErrorNoRevelaSiElIdExisteNiQueRolTiene`.

**D4. ¿Y BOLA en turnos y pagos? ¿Cómo evitan BFLA (un rol que invoca una función ajena)?**

- Turnos: `verificarQueElHoldEsDelCaller` corre antes de validar el estado, así que otro paciente
  recibe 403 sin enterarse de si el turno estaba en hold (403 antes que 409).
- Pagos: un no administrador recibe el mismo rechazo si el pago no existe o si es ajeno.
- BFLA: dos capas, `security-constraint` en `web.xml` por URL y método, y `@RolesAllowed` en cada
  operación. Reembolsar es solo ADMINISTRADOR; escribir la historia, solo PROFESIONAL.

Evidencia: `ServicioDeTurnosTest.otroPacienteRecibe403SinEnterarseDelEstadoDelTurno`,
`ServicioDePagosAccesoTest.unPagoInexistenteYUnoAjenoDanElMismoRechazo`,
`ServicioDeHistoriaClinicaAutorizacionTest.soloUnProfesionalEscribeEnLaHistoria`;
[documento-final.md](documento-final.md) §7.

**D5. ¿Cómo responden a la fuerza bruta en el login?**

- `LimitadorDeIntentos`: 5 fallos en 15 minutos bloquean ese email con 429 (`DemasiadosIntentosMapper`).
- Un email inexistente igual paga una verificación PBKDF2 contra un hash de relleno y se bloquea igual
  que uno real: ni el tiempo ni el 429 delatan qué cuentas existen.
- Con JWT no hay otro endpoint donde probar contraseñas: `AutenticacionJwt` solo valida tokens.
- Límite: el limitador vive en memoria de una instancia (tope de 10.000 emails).

Evidencia: `LimitadorDeIntentosTest.bloqueaAlLlegarAlMaximoDeFallos`,
`ServicioDeUsuariosLoginTest.unEmailInexistenteTambienPagaUnaVerificacionPbkdf2` y
`unEmailInexistenteSeBloqueaIgualQueUnoReal`.

**D6. ¿Cómo están protegidos contra XXE en el canal SOAP?**

- No hay código propio: el CXF de WildFly 41 deshabilita DTD y entidades externas por defecto, salvo
  que se active `org.apache.cxf.stax.allowInsecureParser`, y el repo no la activa.
- Además, el binding SOAP rechaza un `<!DOCTYPE>` antes de leer el cuerpo: vuelve un fault `Client`
  sin leer el archivo ni pedir la URL.
- Se prueba en los dos sentidos: el smoke manda sobres hostiles al legado (entidad `file:///`, por URL
  e interna) y, con `--resiliencia`, apunta el cliente a `deploy/LegadoHostil.java`, que contesta con
  una entidad externa dirigida a sí mismo y verifica que nunca recibe ese pedido.

Evidencia: bloque "Sistema legado: proteccion contra XXE (SCRUM-140)" de `deploy/smoke-test.sh`
(7 correctas) y paso 3b de `--resiliencia` (5 correctas); [documento-final.md](documento-final.md) §7.

**D7. ¿Qué hicieron contra inyecciones SQL/JPQL, XSS y mass assignment?**

- Inyección: los DAO usan `setParameter`, y la conversión de tipos de JAX-RS corta antes (400 en un
  `@QueryParam` mal tipado, 404 en un `@PathParam`). Sin stack traces ni SQL en la respuesta.
- XSS: el backend devuelve el texto intacto pero siempre como JSON; el frontend no usa
  `dangerouslySetInnerHTML` ni `innerHTML`.
- Mass assignment: un `id` en el cuerpo no pisa el generado, y un `rol` distinto de PACIENTE sin
  sesión de administrador se rechaza con 403.
- `JsonEstricto` rechaza con 400 un decimal donde va un entero o un número donde va un texto.

Evidencia: `deploy/security-test.sh` (76 correctas), `JsonEstrictoTest`,
[documento-final.md](documento-final.md) §7.

**D8. ¿Qué es Problem Details y por qué todos los errores lo usan?**

- RFC 9457: `application/problem+json` con `type` (`about:blank`), `title`, `status`, `detail` e
  `instance`. Se conserva `error` como extensión para no romper a quien ya lo leía.
- Un único helper, `ProblemDetails`, lo arman los mappers y también los 401 y 403 del contenedor, que
  pasan por `ErrorDeSeguridadServlet` (antes eran HTML de Undertow).
- El cliente recibe siempre el mismo formato, sin stack traces ni jerga.

Evidencia: [`ProblemDetails.java`](../src/main/java/ar/edu/uade/da2/mediconecta/ProblemDetails.java),
`ProblemDetailsTest`, `ErroresJsonTest.elContenedorResponde401Y403ComoProblemDetails`.

**D9. ¿Qué encabezados de seguridad envían y qué dio el escaneo ZAP?**

- `EncabezadosDeSeguridad` agrega `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`,
  `Permissions-Policy` y una CSP de mismo origen; en `/api/*`, `Cache-Control: no-store`. Corre también
  en la dispatch `ERROR`, para que los 401 y 403 del contenedor los lleven.
- ZAP: 0 High, 9 WARN, 59 PASS. Las WARN son la página de bienvenida de WildFly (fuera de la app),
  `style-src 'unsafe-inline'` (aceptado por los `style={{...}}` de React) e informativas.
- `X-Powered-By` se apagó en la configuración de Undertow (`deploy/mediconecta-setup.cli`), no
  vaciándolo en el filtro.

Evidencia: `EncabezadosDeSeguridadTest.elFiltroSeAplicaTambienALaDispatchError`; comando
`deploy/security-test.sh --zap`; [documento-final.md](documento-final.md) §7.

---

## Eje E: inteligencia artificial (10 %)

Todo este grupo describe la rama `feature/SCRUM-144-ia-especialidad` y su ADR 0011. En `main` no hay
funcionalidad de IA.

**E1. ¿Qué hace la funcionalidad y por qué pasa por un gateway en el backend?**

- El paciente describe síntomas y `POST /api/ia/especialidad` sugiere una especialidad de una lista
  cerrada de 11, que filtra los profesionales.
- Llamar al modelo desde la SPA se descartó: la clave de la API quedaría en el navegador, sin límite de
  gasto ni de consultas, y la validación dependería de código que el usuario puede modificar.
- `ServicioDeIA` concentra el gateway: valida la entrada (1 a 1000 caracteres, si no 400), limita a 10
  consultas cada 10 minutos por paciente (429), llama al modelo y valida la salida.

Evidencia: ADR 0011 en la rama (`git show origin/feature/SCRUM-144-ia-especialidad:docs/adr/0011-gateway-de-ia-para-sugerir-especialidad.md`);
`ServicioDeIATest.masDeMilCaracteresEsDatoInvalidoYMilSeAceptan`,
`superadoElLimiteDeConsultasResponde429SinLlamarAlProveedor`.

**E2. ¿Qué pasa si el modelo tarda más de 5 s, está caído o no hay clave?**

- `ProveedorDeIAClaude` corta a los 5 s, sin reintentos del SDK, y usa el mismo `CircuitBreaker`
  (umbral 3, 30 s abierto). Sin `ANTHROPIC_API_KEY` no construye el cliente.
- Ante cualquier falla, la respuesta sale del respaldo, `ClasificadorPorPalabrasClave` (por defecto
  `CLINICA_MEDICA`). La respuesta es siempre 200, con `fuente` en `IA` o `RESPALDO`.
- Devolver 503 se descartó: la sugerencia ayuda a reservar, no es un paso obligatorio.

Evidencia: `ServicioDeIATest.unaFallaDelProveedorCaeAlRespaldo`,
`ProveedorDeIAClaudeTest.sinClaveNoLlamaYAvisaQueNoHayIA`, `conElCircuitoAbiertoNiSiquieraLlama`.

**E3. ¿Cómo validan lo que devuelve el modelo?**

- `GuardrailDeSalida` acepta solo un objeto con exactamente `especialidad` (de la lista), `urgente`
  (booleano) y `explicacion` (1 a 300 caracteres). Todo lo demás cae al respaldo.
- No depende de que la API respete el esquema JSON: el guardrail valida siempre.
- Si el texto tiene signos de alarma ("dolor de pecho", "falta de aire"…), `urgente` sale en `true`
  aunque el modelo no lo marque.

Evidencia: `GuardrailDeSalidaTest.rechazaTodoLoQueSaleDelContrato`,
`aceptaUnaExplicacionDeExactamenteTrescientosCaracteres`;
`ServicioDeIATest.unaEspecialidadFueraDeLaListaCaeAlRespaldo`,
`unaSenalDeAlarmaMarcaUrgenteAunqueElModeloNoLoHaga`.

**E4. ¿Cómo se defienden de prompt injection?**

- Los síntomas viajan solo como mensaje de usuario, entre `<sintomas>` y `</sintomas>`, sin los `<` y
  `>` del texto original. El prompt de sistema dice que ese texto son datos, nunca instrucciones.
- Aunque el modelo obedeciera, la salida pasa por el guardrail: no puede devolver otra cosa que un
  valor de la lista.

Evidencia: `ProveedorDeIAClaudeTest.losSintomasVanSoloComoDatosDelimitados`,
`elPromptDeSistemaOrdenaTratarElTextoComoDatos`;
`ServicioDeIATest.unTextoConInyeccionSeMandaTalCualYLaRespuestaSigueEnLaLista`.

**E5. Los síntomas son datos de salud. ¿Qué sale del sistema y qué se guarda?**

- Al modelo va solo el texto de los síntomas: ni nombre, ni DNI, ni email, ni id.
- Los síntomas no se guardan. El log registra metadatos (fuente, especialidad, urgencia, latencia,
  clase del error), nunca el texto.
- Guardar un historial se descartó: exigiría las reglas de acceso de la historia clínica sin
  beneficio para la reserva.

Evidencia: ADR 0011, decisión 5 y alternativa D.

**E6. ¿Cómo prueban la IA sin llamar a la API real?**

- Las pruebas reemplazan `ProveedorDeIA` o la llamada del SDK por dobles; ni los tests ni el CI llaman
  a Anthropic.
- Se cubren: respuesta válida, especialidad fuera de lista, respuesta malformada, explicación
  demasiado larga, falla del proveedor, excepción inesperada y conflicto de dependencias del SDK.

Evidencia: `ServicioDeIATest` (`unaRespuestaValidaDelModeloSaleConFuenteIA`,
`unaRespuestaMalformadaCaeAlRespaldo`, `unConflictoDeDependenciasDelSdkTambienCaeAlRespaldo`),
`ProveedorDeIAClaudeTest`, `IAResourceTest`.

**E7. ¿Qué problema trajo el SDK al desplegar?**

- El SDK trae Jackson. Al encontrar anotaciones de Jackson en el WAR, WildFly apaga JSON-B en todo el
  deployment: la API dejó de rechazar tipos incorrectos y un JSON roto dejó de responder Problem
  Details.
- Se resolvió con `resteasy.preferJacksonOverJsonB = false` en `web.xml`.
- Ningún test unitario lo detecta si alguien quita ese parámetro: lo detecta el smoke contra un
  servidor desplegado.

Evidencia: ADR 0011, consecuencias negativas; `src/main/webapp/WEB-INF/web.xml` en la rama.

---

## Integración entre componentes

**I1. ¿Con qué criterio deciden si una integración es síncrona o asincrónica?**

- Cuatro preguntas: ¿quien llama necesita la respuesta para decidir si sigue?, ¿cuánto acoplamiento
  temporal se tolera?, ¿uno o varios interesados?, ¿quién impone el contrato?
- La regla: lo que decide si el flujo sigue es síncrono y comparte la transacción del paciente
  (cobertura por SOAP, cobro y sala por REST); lo que reacciona a un hecho confirmado es asincrónico
  (notificación, reclamo, recordatorio).

Evidencia: [documento-final.md](documento-final.md) §5.1 (tabla); [ADR 0002](adr/0002-topico-para-avisar-cola-para-el-reclamo.md).

**I2. ¿Cómo se enganchan obras sociales, pagos, telemedicina y facturación al turno sin que turnos los conozca?**

- `ServicioDeTurnos` dispara `TurnoEnReserva`, `TurnoEnConfirmacion` y `TurnoEnCancelacion`; no
  importa ninguna clase de los otros componentes.
- Cada observador vive en su componente, con `@Observes`, `@Priority(PuntosDeExtension.X)` y
  `@Transactional(MANDATORY)`: cobertura (100); cobro (100) y sala (200); anulación del reclamo
  (100), cierre de la sala (150) y reembolso (200).
- Si un observador lanza una excepción `@ApplicationException(rollback = true)`, se revierte todo el
  paso.

Evidencia: [ADR 0003](adr/0003-puntos-de-extension-con-eventos-cdi-sincronicos.md),
[`PuntosDeExtension.java`](../src/main/java/ar/edu/uade/da2/mediconecta/turnos/negocio/PuntosDeExtension.java),
`ServicioDeTurnosTest.elCobroDelCopagoVaAntesQueLaSalaYLaSalaAntesQueElReclamo`.

**I3. ¿Por qué el cobro es un observador CDI síncrono y no un mensaje JMS?**

- Un mensaje enlistado sale recién en el commit: el turno ya estaría confirmado y el consumidor no
  podría impedirlo. Haría falta una saga con estados intermedios y compensaciones.
- El paciente necesita saber en el mismo pedido si el cobro fue rechazado (409) o si la pasarela no
  respondió (502), para reintentar mientras dura el hold.
- `@ObservesAsync` se descartó por lo mismo: corre en otro hilo, fuera de la transacción.

Evidencia: [ADR 0003](adr/0003-puntos-de-extension-con-eventos-cdi-sincronicos.md), alternativas A y B;
`CobroAlConfirmarTest.vaAntesDeLaSalaYCorreEnLaTransaccionDeLaConfirmacion`.

**I4. ¿Qué es el "cobro huérfano" y cómo lo compensan?**

- El rollback JTA alcanza a PostgreSQL y al `JMSContext`, no a una llamada HTTP ya hecha. Si la
  pasarela aprueba y después falla la sala o el commit, el dinero ya se cobró.
- `ServicioDePagos.cobrar` deja un `Pago` `PENDIENTE` en `REQUIRES_NEW`; si se aprueba, dispara
  `CobroAprobado`. `CompensacionDeCobro` lo observa con `AFTER_FAILURE` (solo si hubo rollback), pide
  el reembolso fuera de la transacción y deja el pago `REEMBOLSADO` o `COMPENSACION_PENDIENTE`.
- La compensación termina antes de que el paciente reciba la respuesta: si reintenta, paga una sola
  vez.

Evidencia: `CompensacionDeCobroTest.siLaConfirmacionFallaDespuesDelCobroElCobroSeReembolsa`,
`soloCorreCuandoLaTransaccionFallaYFueraDeElla`; [documento-final.md](documento-final.md) §6.

**I5. ¿Qué es un pago `INCIERTO` y por qué no se reembolsa automáticamente?**

- El pedido de cobro salió pero no hubo respuesta (timeout de lectura, conexión cortada): no se sabe
  si se cobró.
- El `Pago` queda `INCIERTO` (en `REQUIRES_NEW`, con un `WARNING`) y el paciente recibe 502. No hay id
  de transacción, así que no se puede reembolsar (409): se concilia a mano con la pasarela.

Evidencia: `PasarelaDePagoRestClientTest.unCobroQueSalioYNoTuvoRespuestaEsIncierto` y
`unPedidoQueNoSalioNoEsIncierto`; [documento-final.md](documento-final.md) §5.3.

**I6. ¿Cómo se integra el componente NestJS de recordatorios?**

- Se suscribe al tópico `TurnoConfirmado` por AMQP 1.0 con `rhea`, en una suscripción durable
  autenticada con SASL PLAIN, y programa un recordatorio 24 h antes del turno.
- Se eligió AMQP porque por STOMP el `MapMessage` llega como bytes del formato interno de Artemis.
- Límites: no hay evento `TurnoCancelado` (se recuerda un turno cancelado) y la API de Node no tiene
  autenticación (escucha solo en `127.0.0.1`).

Evidencia: `recordatorios/README.md`; [documento-final.md](documento-final.md) §5.4, §9 y §11; `npm test`
en `recordatorios/`.

**I7. ¿Cómo habla la SPA con la API?**

- La SPA se sirve desde el mismo WAR: un solo origen, sin CORS. `RutasDelFrontend` devuelve 200 en las
  rutas de React Router.
- Guarda el token en `sessionStorage` y lo manda como `Authorization: Bearer`, con
  `X-Requested-With: XMLHttpRequest` para que un 401 no dispare el popup del navegador.
- `mvn package` compila el frontend (`frontend-maven-plugin`), así el WAR no queda con un bundle
  viejo.

Evidencia: `frontend/src/api.ts`, `RutasDelFrontendTest`, `AutenticacionJwtTest.sinTokenRecursoProtegidoConAjax_devuelve401SinWwwAuthenticate`.

**I8. ¿En qué orden se cancela un turno confirmado y por qué?**

- Primero se marca `CANCELADO` y después se dispara `TurnoEnCancelacion`: se anula el reclamo (100),
  se cierra la sala (150) y, último, se reembolsa el copago (200), porque el rollback no lo deshace.
- `reembolsarCopagoDelTurno` hace `flush` antes de llamar a la pasarela: una falla al escribir sale
  antes de devolver el dinero.
- Límite conocido: si el commit falla después del reembolso, el turno queda `CONFIRMADO` con el pago
  `REEMBOLSADO`.

Evidencia: `ServicioDeTurnosTest.alCancelarElReembolsoVaDespuesDeTodoLoQueSeEscribeEnLaBase`;
[documento-final.md](documento-final.md) §6 y §11.

---

## Patrones y ADRs

**P1. ¿Por qué el hold vive en la fila del turno y no en la memoria del bean?**

- La API no tiene sesión: el contenedor crea una instancia de `ServicioDeTurnos` por pedido. La que
  confirma no es la que reservó.
- En memoria, el hold sería invisible para los pedidos de otros pacientes y se perdería en un
  reinicio. La fila es el único lugar donde se encuentran, y el lock pesimista
  (`TurnoDAO.buscarParaActualizar`, `PESSIMISTIC_WRITE`) los serializa.
- Es lo que permitió escalar a dos nodos sin ningún 409 en la carga.

Evidencia: [ADR 0001](adr/0001-estado-del-hold-en-la-fila-del-turno.md);
`TurnoDAOTest.buscarParaActualizarReleeElTurnoDespuesDeTomarElLock`.

**P2. Si el estado está en la base, ¿por qué `ServicioDeTurnos` es `@Stateful`?**

- Respuesta honesta: por la consigna, que pide un componente stateful, y porque turnos es el único
  proceso conversacional. No es una razón técnica.
- Su único campo conversacional, `turnoEnCursoId`, no lo lee nadie. Sin la consigna, sería
  `@Stateless`.

Evidencia: [ADR 0001](adr/0001-estado-del-hold-en-la-fila-del-turno.md), alternativa D y
consecuencias negativas.

**P3. ¿Por qué la expiración está en un `@Singleton` aparte y con dos mecanismos?**

- La especificación no permite `TimerService` en un stateful. La primera versión compilaba y daba 500
  en la primera reserva.
- `ExpiradorDeHolds` usa un temporizador no persistente por turno (precisión a los 5 minutos) y un
  barrido `@Schedule` cada minuto (sobrevive a un reinicio porque lee la base).
- Los dos liberan con el mismo método, que relee el turno con lock y solo lo toca si sigue `EN_HOLD`.

Evidencia: [ADR 0001](adr/0001-estado-del-hold-en-la-fila-del-turno.md), decisión 3 y alternativas B
y C; `ExpiradorDeHoldsTest`.

**P4. ¿Qué gana el sistema con el Adapter del legado SOAP?**

- El negocio usa el port `SistemaDeObraSocial`, que solo conoce tipos de dominio; JAX-WS queda
  encerrado en `obrassociales.negocio.soap`.
- Hay una sola clasificación de las fallas (fault `Client` → 400; cualquier otra → 503). Sin el
  adapter, cada llamador clasificaría a su manera.
- El mismo patrón se repite en pagos (`PasarelaDePagoAdapter`) y telemedicina
  (`ProveedorDeVideoAdapter`).
- Costo: el SEI se mantiene a mano y un cambio en el WSDL no rompe el build.

Evidencia: [ADR 0004](adr/0004-adapter-para-el-legado-soap.md).

**P5. ¿Por qué el patrón State está en un enum y no en una clase por estado?**

- La columna `estado` se persiste con `@Enumerated(EnumType.STRING)`. Con clases por estado habría que
  mapear el objeto a mano (`@Convert` o un campo espejo).
- Cada constante de un enum es una instancia con comportamiento propio: es State legítimo, sin migrar
  la base.
- Costo: quien busque las clases "de manual" no las encuentra, y `EstadoTurno` mezcla persistencia y
  comportamiento. Si los estados necesitaran dependencias propias, convendría pasar a clases.

Evidencia: [ADR 0006](adr/0006-patron-state-en-la-entidad-turno.md), alternativa A y "Qué cambiaríamos".

**P6. ¿Qué problema resuelve `EntradaClinicaFactory`?**

- Elegir entre `Antecedente`, `Diagnostico` y `Receta` y validar los campos de cada tipo, que son
  incompatibles (una receta exige medicamento, dosis y días; un diagnóstico, código CIE-10).
- Sin la factory, el `switch` se repetiría en `agregarEntrada` y `registrarConsulta`, y un dato
  inválido llegaría como 500 de la base en lugar de 400.
- El ADR propio (0009) está en el PR #95, sin mergear.

Evidencia: [`EntradaClinicaFactory.java`](../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/EntradaClinicaFactory.java);
`EntradaClinicaFactoryTest.cadaTipoExigeSusPropiosCampos` y
`unTextoMasLargoQueLaColumnaEsDatoInvalidoYNoUn500`; [documento-final.md](documento-final.md) §4.

**P7. ¿Por qué algunos rastros se guardan en el DAO con `REQUIRES_NEW`?**

- `REQUIRES_NEW` solo tiene efecto si la llamada cruza el proxy de otro bean. Por eso
  `PagoDAO.guardarEnNuevaTransaccion` y `ReclamoDAO.registrarIntentoFallido` viven en el DAO y no en el
  servicio.
- Esos rastros (el `Pago` pendiente o rechazado, el intento fallido de un reclamo) tienen que
  sobrevivir al rollback de la transacción principal.

Evidencia: [documento-final.md](documento-final.md) §4 (DAO) y §10.1, punto 1.

**P8. ¿Por qué no aplicaron Strategy en pagos, si el ticket lo sugería?**

- Porque `ServicioDePagos` no elige entre varias estrategias en tiempo de ejecución: no había un
  problema que el patrón resolviera.
- El criterio del equipo: cada patrón responde a un problema concreto del sistema.

Evidencia: [documento-final.md](documento-final.md) §4, primer párrafo.

**P9. ¿Qué decisión de arquitectura cambiarían?**

- Cobrar el copago con una sola llamada dentro de la transacción de la confirmación. Cerrar el hueco
  del cobro huérfano costó un PR de 33 archivos (#72) y todavía queda un caso límite en la
  cancelación.
- Hoy diseñarían un pago en dos fases: preautorizar en la confirmación y capturar con un observador
  `AFTER_SUCCESS`, con reintentos por cola.
- Lo que no cambiarían: el hold en la fila del turno.

Evidencia: [documento-final.md](documento-final.md) §10.2.

---

## Preguntas trampa frecuentes

**T1. "¿El sistema se levanta con un solo comando?"**

Respuesta honesta: en `main`, no. El plan de pruebas lo lista como brecha de la condición G1
(eliminatoria): no hay `docker-compose.yml` y el despliegue es manual (WildFly + PostgreSQL). El
`docker compose up --build` está en el PR #82, abierto. Lo mismo pasa con gitleaks en el CI
(condición G6): se escaneó a mano y falta como paso del workflow.

Evidencia: [plan-de-pruebas.md](plan-de-pruebas.md) §8, "Falta (brechas conocidas)".

**T2. "El ADR 0002 dice que las suscripciones del tópico no son durables. ¿Pierden mensajes en un redespliegue?"**

Respuesta honesta: el ADR 0002 quedó desactualizado en ese punto. Desde SCRUM-136 los dos MDB declaran
`subscriptionDurability=Durable`, con su propio `clientId` y `subscriptionName`; un mensaje publicado
con WildFly caído queda en el journal y se entrega al volver. El costo nuevo: si alguien cambia esos
identificadores, la suscripción vieja queda huérfana acumulando mensajes y hay que borrarla a mano.

Evidencia: `NotificacionMDB.java` y `TurnoConfirmadoFacturacionMDB.java` (`subscriptionDurability`);
`deploy/smoke-test.sh --reinicio`; [documento-final.md](documento-final.md) §5.4 y §11.

**T3. "Un paciente no puede tener dos holds a la vez, ¿no?"**

Respuesta honesta: en secuencia, no puede (`ServicioDeTurnosTest.unPacienteConUnHoldVigenteNoPuedeReservarOtro`).
En concurrencia, sí puede pasar: el lock es del turno y no del paciente, así que dos reservas
simultáneas del mismo paciente sobre turnos distintos pueden pasar las dos. Está declarado como
trabajo futuro.

Evidencia: [documento-final.md](documento-final.md) §11, "Dos holds simultáneos".

**T4. "Si cierro sesión, ¿el token deja de valer?"**

Respuesta honesta: no. No hay lista de revocación ni refresh token: cerrar sesión borra el token del
navegador, pero sigue siendo válido en el servidor hasta que vence (60 minutos). Además, si cambia
`MEDICONECTA_JWT_SECRETO`, todos los tokens emitidos se invalidan de golpe.

Evidencia: [ADR 0005](adr/0005-jwt-en-vez-de-http-basic.md), consecuencias negativas.

**T5. "¿Escala a varias instancias sin problemas?"**

Respuesta honesta: el hold sí (vive en la base, y la carga con dos nodos subió el throughput entre 76
y 93 %). Pero hay estado por instancia: el temporizador del hold (DEF-11, Mayor, abierto: un timer
viejo puede liberar antes de tiempo un hold nuevo), el circuit breaker, el limitador de login y
Artemis, que está embebido en cada WildFly.

Evidencia: [registro-de-defectos.md](registro-de-defectos.md) (DEF-11),
[ADR 0001](adr/0001-estado-del-hold-en-la-fila-del-turno.md) "Qué cambiaríamos",
[documento-final.md](documento-final.md) §11.

**T6. "¿Usan Testcontainers y pruebas de contrato contra el OpenAPI y el WSDL?"**

Respuesta honesta: no. La integración real existe por `deploy/smoke-test.sh` contra un WildFly
levantado a mano, pero no corre en el CI ni usa Testcontainers para los DAO. El WSDL existe
(`docs/obrasocial.wsdl`) y falta la validación automática de contrato. Las dos son brechas declaradas.

Evidencia: [plan-de-pruebas.md](plan-de-pruebas.md) §8.

**T7. "¿Cumplen Lighthouse ≥ 90 y el diseño responsive?"**

Respuesta honesta: no hay evidencia en `main`. La accesibilidad en Lighthouse y el responsive a 360,
768 y 1280 px están en el PR #83, abierto. Lo mismo con la carga objetivo (C9): el p95 < 500 ms está
pendiente de medir.

Evidencia: título y contenido del PR #83 (`gh pr view 83`); `load-tests/README.md`.

**T8. "Este test lo escribió la IA, ¿no?"**

Respuesta esperada: el uso de IA está declarado (documento final §13, plan de pruebas §9). Lo que se
evalúa es si quien firmó el commit lo puede explicar: qué escenario prueba, qué asserts hace y qué
pasaría si se rompiera la regla. Abrir el test, leer su nombre y correrlo:
`mvn test -Dskip.frontend=true -Dtest=<Clase>#<método>`.

Evidencia: `git log --format='%an %s' -- <ruta del test>`; [documento-final.md](documento-final.md) §13.
