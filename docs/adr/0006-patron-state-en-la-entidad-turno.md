# ADR 0006: Patrón State en la entidad `Turno`, con el enum `EstadoTurno` como portador del comportamiento

- **Estado:** Aceptada
- **Fecha:** 2026-11-29

> **En una línea:** el ciclo de vida del turno (DISPONIBLE → EN_HOLD → CONFIRMADO/CANCELADO) lo gobierna el patrón State dentro de la entidad: cada constante de `EstadoTurno` decide qué transiciones acepta y lanza `ConflictoDeNegocioException` (→ 409) ante una inválida. Se saca el `setEstado` público y las reglas dejan de ser `if` dispersos en `ServicioDeTurnos`.

## Contexto

- `Turno` es la entidad central del sistema y la consigna de la 2.ª entrega pedía, sobre ella, el patrón State devolviendo 409 ante una transición inválida.
- El 409 ya funcionaba, pero no por el patrón State: `EstadoTurno` era un enum pelado, `Turno.setEstado(...)` era público y las reglas de transición eran `if` repartidos en `ServicioDeTurnos` (reservar un turno que no está DISPONIBLE; confirmar uno que no está EN_HOLD; cancelar uno DISPONIBLE o CANCELADO) y en `ExpiradorDeHolds` (liberar un hold vencido).
- Problemas de ese esquema: la regla "qué transición es válida desde cada estado" no estaba en un solo lugar ni atada al estado; cualquiera podía forzar un estado con `setEstado`; y la tabla de transiciones no estaba cubierta celda por celda.
- Restricción fuerte: `Turno` persiste su estado con `@Enumerated(EnumType.STRING)` en la columna `estado`. Cualquier solución no debía obligar a migrar la base ni cambiar cómo se guarda el estado.
- Restricción de orden: reservar y confirmar disparan un evento CDI sincrónico entre la validación y la transición (cobertura en la reserva; cobro y sala en la confirmación, ver [ADR 0003](0003-puntos-de-extension-con-eventos-cdi-sincronicos.md)). El evento tiene que ver el turno en su estado **previo**, para que, si falla, la transacción revierta sin dejar un hold o una confirmación a medias.

## Decisión

El comportamiento de cada estado vive en el propio enum `EstadoTurno`, con métodos que cada constante sobreescribe. Es el patrón State: un objeto por estado que decide las transiciones.

1. **Un objeto por estado.** `EstadoTurno` tiene cuatro constantes (DISPONIBLE, EN_HOLD, CONFIRMADO, CANCELADO) y los métodos `reservar`, `confirmar`, `cancelar`, `expirar`. Por defecto toda transición lanza `ConflictoDeNegocioException`; cada constante sobreescribe solo las válidas. El mensaje nombra el estado en palabras (`EstadoTurno.enPalabras()`).

2. **La entidad delega en su estado.** `Turno` expone `reservar() / confirmar() / cancelar() / expirar()`, que llaman a `estado.<acción>(this)`. El estado mueve el campo con un `pasarA(EstadoTurno)` **package-private** y toca los campos atados a la transición (`inicioHold`, `liberar()`).

3. **Reservar y confirmar van en dos pasos.** Para respetar el orden "validar → evento → mutar", esas dos acciones se parten: `verificar<Acción>()` valida sin mutar (lanza el 409 si la transición es inválida) y la transición (`reservar()` / `confirmar()`) muta. `ServicioDeTurnos` verifica **antes** del evento y muta **después**. `cancelar` y `expirar` no tienen un evento en el medio, así que validan y mutan en un solo paso.

4. **Se saca el `setEstado` público.** El campo `estado` solo cambia por las cuatro transiciones. No queda ninguna forma de fijarlo a mano desde el código de producción. `ExpiradorDeHolds` reemplazó su `setEstado(DISPONIBLE) + liberar()` por `turno.expirar()`.

5. **El 409 no cambia.** La `ConflictoDeNegocioException` que ahora lanza el estado la sigue traduciendo [`ConflictoDeNegocioMapper`](../../src/main/java/ar/edu/uade/da2/mediconecta/ConflictoDeNegocioMapper.java) a 409 en Problem Details. El código y el formato de respuesta son los mismos de antes; solo cambió de dónde sale la excepción.

## Alternativas consideradas

### A. Clases separadas por estado (una clase por cada `EstadoDisponible`, `EstadoEnHold`, …) y un objeto `@Transient` en el turno

Es la forma "de manual" del patrón State. Se descartó porque obligaba a mapear el objeto de estado contra la columna `estado` a mano (un `@Convert` o un campo enum espejo con lógica de sincronización), cuando `@Enumerated(STRING)` ya persiste el estado sin esfuerzo. Con el enum portando el comportamiento se consigue lo mismo —un objeto por estado, con su propia implementación— sin tocar la persistencia ni migrar la base. Cada constante de un enum ya es una instancia distinta con comportamiento propio: es State legítimo.

### B. Dejar las reglas en `ServicioDeTurnos` pero centralizarlas en un método

Juntar los `if` en un validador único del servicio hubiera quitado la dispersión, pero no es el patrón State: la regla seguiría afuera de la entidad y el `setEstado` seguiría público. No cumple la consigna.

### C. Un único método por transición que valide y mute, llamado después del evento

Más simple (sin el `verificar<Acción>()` aparte), pero rompía el orden: la validación del estado quedaría **después** de disparar el cobro o la consulta de cobertura, de modo que un turno inválido igual pagaría el copago o llamaría a la obra social antes del 409. Los tests de `ServicioDeTurnos` que fijan que el observador ve el turno en su estado previo (`reservarAvisaConElPacienteYaAsignadoYAntesDeRetener`, `confirmarAvisaAntesDeMarcarElTurnoConfirmado`) lo dejaron en evidencia. Por eso reservar y confirmar se parten en verificar + transicionar.

## Consecuencias

### Positivas

- La validez de cada transición vive en un solo lugar y atada al estado. Agregar un estado o una transición es tocar `EstadoTurno`, no cazar `if` por el servicio.
- No hay forma de dejar el turno en un estado incoherente con un `setEstado` suelto: el estado solo se mueve por transiciones válidas.
- La tabla completa de transiciones (4 × 4), válidas e inválidas, queda cubierta a nivel entidad en `TurnoEstadoTest`, sin contenedor ni mocks.
- Sin migración de base ni cambio en cómo se persiste el estado: sigue siendo `@Enumerated(STRING)`.
- El 409 en Problem Details se mantiene idéntico para el cliente.

### Negativas

- Reservar y confirmar quedan en dos llamadas (`verificar<Acción>()` y la transición) en vez de una. Es el precio de meter el evento del punto de extensión entre la validación y la mutación; está documentado en el método y en el [diagrama de estados](../diagramas/estados-turno.md).
- Meter comportamiento en un enum que, además, es una entidad de persistencia, mezcla dos roles en `EstadoTurno`. Es un enum, no una jerarquía de clases: quien busque las clases "de manual" del patrón no las encuentra.
- Los tests que antes armaban fixtures con `setEstado` ahora usan `TurnoTestSupport.forzarEstado(...)`, un helper de test en el mismo paquete que `Turno` (usa el `pasarA` package-private). Es un punto de costura solo para tests.

### Qué cambiaríamos

- Si en algún momento el estado necesitara datos o dependencias propias (por ejemplo, políticas de cancelación por estado), convendría pasar a clases por estado (alternativa A) con un `@Convert` para la columna. Mientras las transiciones sean lógica pura, el enum alcanza.

## Referencias en el código

- [`turnos/datos/EstadoTurno.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/datos/EstadoTurno.java)
- [`turnos/datos/Turno.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/datos/Turno.java)
- [`turnos/negocio/ServicioDeTurnos.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/negocio/ServicioDeTurnos.java)
- [`turnos/negocio/ExpiradorDeHolds.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/negocio/ExpiradorDeHolds.java)
- [`ConflictoDeNegocioMapper.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ConflictoDeNegocioMapper.java) y [`comun/negocio/ConflictoDeNegocioException.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/comun/negocio/ConflictoDeNegocioException.java)
- [`TurnoEstadoTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/turnos/datos/TurnoEstadoTest.java) y el helper [`TurnoTestSupport.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/turnos/datos/TurnoTestSupport.java)
- Diagrama de estados: [`docs/diagramas/estados-turno.md`](../diagramas/estados-turno.md)
- Relacionado: [ADR 0001](0001-estado-del-hold-en-la-fila-del-turno.md) (el estado del hold vive en la fila) y [ADR 0003](0003-puntos-de-extension-con-eventos-cdi-sincronicos.md) (los eventos entre validar y mutar)
