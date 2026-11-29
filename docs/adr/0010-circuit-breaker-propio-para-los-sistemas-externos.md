# ADR 0010: Circuit breaker propio para los sistemas externos

- **Estado:** Aceptada
- **Fecha:** 2026-11-12 (decisión); registrada como ADR el 2026-11-29

> **En una línea:** cada adaptador de un sistema externo (obra social, pasarela de pago y proveedor de video) envuelve sus llamadas en un `CircuitBreaker` propio de `comun.resiliencia`. Tras 3 fallas consecutivas de tipo "no disponible" deja de llamar al sistema durante 10 s y falla al instante con la misma excepción de siempre, así que los mappers y los contratos HTTP no cambian.

## Contexto

- MediConecta depende de tres sistemas que no controla: el legado SOAP de la obra social (ADR 0004), la pasarela de pago y el proveedor de video, los dos últimos por REST. Cada uno tiene su adaptador `@ApplicationScoped`: `SistemaDeObraSocialSoap`, `PasarelaDePagoRestClient` y `ProveedorDeVideoRestClient`.
- Los tres adaptadores ya acotaban la espera con timeouts: 2 s de conexión y 5 s de respuesta en la obra social y la pasarela, y 3 s y 5 s en el video. Pero con un tercero caído, cada pedido volvía a esperar el timeout completo, con un hilo, una transacción y, al reservar, la fila del turno retenidos. Bajo carga, esos hilos se acumulan aunque la respuesta final sea la misma.
- Lo que vuelve de un tercero tiene dos lecturas que el adaptador ya distingue (ADR 0004): una respuesta, aunque sea un rechazo de negocio, prueba que el sistema está vivo; la falta de respuesta, no. Solo la segunda dice algo sobre la disponibilidad.
- El servidor arranca con `standalone-full.xml`, que no trae el subsistema `microprofile-fault-tolerance-smallrye`; solo viene en los perfiles `standalone-microprofile*.xml`.
- Facturación presenta los reclamos a través de la cola `ReclamosFacturacion` (ADR 0002), con 5 entregas y una demora de 2 s que se duplica hasta 30 s: la quinta entrega llega unos 30 s después de la primera.

## Decisión

1. **Una clase propia, sin dependencias.** `CircuitBreaker` (`comun.resiliencia`) tiene tres estados:
   - **CERRADO:** las llamadas pasan y se cuentan las fallas consecutivas. Cualquier llamada que no termina en falla reinicia la cuenta.
   - **ABIERTO:** al llegar al umbral, durante el tiempo de apertura las llamadas no salen: el breaker lanza la excepción que arma el llamador. Una falla que llega con el circuito ya abierto (una llamada que salió antes) no alarga la apertura.
   - **SEMIABIERTO:** vencida la apertura, pasa una sola llamada de prueba. Si sale bien, el circuito se cierra; si falla, se vuelve a abrir. Mientras la prueba está en curso, las demás llamadas se rechazan.
2. **Qué cuenta como falla.** `ejecutar` recibe el tipo de excepción que cuenta como falla, que es la "no disponible" de cada adaptador. Cualquier otra excepción es una respuesta del sistema y no lo abre. Un `Error` tampoco prueba que el sistema esté vivo, así que cuenta como falla.

| Adaptador | Cuenta como falla | No cuenta (el sistema respondió) |
|---|---|---|
| `SistemaDeObraSocialSoap` | `ObraSocialNoDisponibleException`: fault `Server`, conexión rechazada, timeout o respuesta vacía | Un fault `Client` (`DatosInvalidosException`) o una respuesta sin cobertura |
| `PasarelaDePagoRestClient` | `PasarelaNoDisponibleException`, incluida su subclase `CobroInciertoException` | Un pago `RECHAZADO` |
| `ProveedorDeVideoRestClient` | `ProveedorDeVideoNoDisponibleException`: un estado distinto de 200 que no sea 4xx, un error de red o un timeout | Un 4xx (`ConflictoDeNegocioException`) |

3. **Con el circuito abierto, la misma excepción.** El rechazo es una instancia nueva de la excepción "no disponible" del adaptador, con un mensaje apto para mostrar. Los mappers no se enteran: la obra social y el video siguen respondiendo `503` con `Retry-After: 30`, y la pasarela, `502`.
4. **Un breaker por sistema externo.** Cada adaptador crea el suyo con `CircuitBreaker.deConfiguracion` en un campo de instancia. Como el adaptador es `@ApplicationScoped`, el breaker lo comparten todos los pedidos de esa JVM y todas las operaciones del sistema: `consultar`, `autorizar` y `presentar` en la obra social, `cobrar` y `reembolsar` en la pasarela, `crearSala` en el video.
5. **Configuración en caliente.** El umbral (3 por defecto) y el tiempo de apertura (10 000 ms por defecto) son propiedades de sistema, `mediconecta.<obrasocial|pasarela|video>.cb.umbral` y `.cb.abiertoMs`, que se leen en cada llamada: se cambian con `jboss-cli` sin redesplegar, como las URL de los adaptadores. Un valor vacío, no numérico o fuera de rango (umbral menor que 1, apertura negativa) usa el valor por defecto y deja un aviso en el log.
6. **Concurrencia con el monitor de la instancia.** Leer y cambiar el estado (`autorizar`, `registrar`, `estado`) es `synchronized`; la llamada protegida corre fuera del monitor, para no serializar los pedidos. La llamada de prueba única se garantiza con la bandera `pruebaEnCurso`, que se toma bajo el mismo monitor.
7. **Transiciones en el log.** Abrir el circuito deja un `WARNING` con el tiempo de apertura y la cantidad de fallas; pasar a SEMIABIERTO o volver a CERRADO deja un `INFO`.
8. **La apertura es menor que la ventana de reintentos del reclamo.** Con 10 s abiertos y unos 30 s entre la primera y la quinta entrega de la cola, un reclamo no agota sus intentos solo porque el circuito estaba abierto. Un rechazo del circuito llega a facturación como `CanalDeReclamosNoDisponibleException`, igual que una caída, y la cola lo reentrega.

## Alternativas consideradas

### A. `@CircuitBreaker` de MicroProfile Fault Tolerance

Se descartó porque el perfil que usa el equipo, `standalone-full.xml`, no trae el subsistema. Habilitarlo obligaba a cambiar la configuración del servidor de cada integrante y del entorno de la demo. Además, la anotación solo actúa dentro del contenedor: probar las transiciones exigiría desplegar, y la clase propia se prueba con un reloj inyectado (`CircuitBreakerTest`).

### B. Resilience4j como dependencia

Se descartó porque suma una biblioteca al WAR para un comportamiento que entra en una sola clase. El equipo tendría que aprender su API y su configuración, y adaptar la lectura de propiedades de sistema en cada llamada que ya usan los adaptadores.

### C. Solo timeouts, sin breaker

Se descartó porque el timeout acota cada espera, pero no evita repetirla. Con un tercero caído, cada pedido retiene hasta 7 s un hilo y una transacción para obtener el mismo `503`.

### D. Un solo breaker para todos los sistemas externos

Se descartó porque los tres sistemas fallan por separado. Con un breaker compartido, una caída del proveedor de video dejaría sin reservas ni cobros a toda la plataforma, aunque la obra social y la pasarela respondan.

## Consecuencias

### Positivas

- **Con un tercero caído, se deja de esperarlo.** Después de la tercera falla, los pedidos fallan al instante durante 10 s, sin retener hilos ni transacciones, y el resto de la plataforma sigue funcionando.
- **Los contratos HTTP no cambian.** El cliente recibe el mismo `503` o `502` que con el sistema caído; no hay un error nuevo que mapear ni documentar.
- **Un rechazo de negocio no abre el circuito.** Un dato inválido, un pago rechazado o un 4xx del proveedor de video son respuestas, y la clasificación reutiliza la que ya hacían los adaptadores (ADR 0004).
- **Se ajusta sin redesplegar.** El umbral y la apertura se cambian con `jboss-cli`; `deploy/demo-circuit-breaker.sh` lo usa para mostrar la apertura y el cierre.
- **Se prueba sin contenedor.** `CircuitBreakerTest` cubre la apertura al llegar al umbral, la llamada de prueba, la reapertura, la configuración inválida y que con varios hilos pase una sola llamada de prueba.

### Negativas

- **El estado es por JVM.** Con dos nodos detrás de un balanceador, cada uno abre y cierra su propio circuito: un nodo puede seguir llamando a un sistema que el otro ya dio por caído. El estado tampoco se expone: solo se ve en el log.
- **Cuenta fallas consecutivas, no una tasa.** Un sistema que falla en forma intermitente (una falla, un éxito, otra falla) nunca abre el circuito y cada falla sigue esperando el timeout.
- **La obra social comparte un breaker entre la reserva y facturación.** Los reclamos que fallan en segundo plano pueden abrir el circuito y rechazar reservas, y al revés.
- **Un rechazo del circuito gasta un intento del reclamo.** La entrega no llega al legado pero cuenta como una de las cinco de la cola. Si el legado sigue caído, el reclamo termina en `EN_REVISION_MANUAL` como sin breaker.
- **En SEMIABIERTO se rechaza aunque el sistema ya haya vuelto.** Mientras la llamada de prueba espera su respuesta, hasta 7 s, las demás reciben el error "no disponible".
- **Es código propio.** La corrección de las transiciones y de la concurrencia depende del equipo y de sus pruebas, no de una biblioteca usada por otros.

Los fallbacks ante un sistema caído (SCRUM-146, en revisión) cambian lo que el negocio hace con la excepción "no disponible", también cuando la lanza el circuito abierto. No tocan `CircuitBreaker` ni lo que cuenta como falla, así que esta decisión no depende de ellos.

## Referencias en el código

- [`comun/resiliencia/CircuitBreaker.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/comun/resiliencia/CircuitBreaker.java)
- [`obrassociales/negocio/soap/SistemaDeObraSocialSoap.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/obrassociales/negocio/soap/SistemaDeObraSocialSoap.java)
- [`pagos/negocio/PasarelaDePagoRestClient.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/pagos/negocio/PasarelaDePagoRestClient.java) y [`CobroInciertoException.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/pagos/negocio/CobroInciertoException.java)
- [`telemedicina/negocio/ProveedorDeVideoRestClient.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/telemedicina/negocio/ProveedorDeVideoRestClient.java)
- [`ObraSocialNoDisponibleMapper.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ObraSocialNoDisponibleMapper.java), [`PasarelaNoDisponibleMapper.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/PasarelaNoDisponibleMapper.java) y [`ProveedorDeVideoNoDisponibleMapper.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ProveedorDeVideoNoDisponibleMapper.java)
- [`facturacion/presentacion/ReclamoMDB.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/facturacion/presentacion/ReclamoMDB.java) y la política de la cola en [`deploy/mediconecta-setup.cli`](../../deploy/mediconecta-setup.cli)
- [`CircuitBreakerTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/comun/resiliencia/CircuitBreakerTest.java)
- [`deploy/demo-circuit-breaker.sh`](../../deploy/demo-circuit-breaker.sh)
- Documento final, [sección 4](../documento-final.md), y documento técnico, [sección 9.5](../documento-tecnico.md)
