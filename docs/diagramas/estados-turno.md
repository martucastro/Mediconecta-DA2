# Estados del turno: patrón State en la entidad `Turno`

Diagrama de estados de la entidad central del sistema, `Turno`, tal como está en `main`. El ciclo de vida del turno (DISPONIBLE → EN_HOLD → CONFIRMADO/CANCELADO) lo gobierna el patrón State: cada estado es una constante de [`EstadoTurno`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/datos/EstadoTurno.java) que decide qué transiciones acepta. Una transición inválida lanza `ConflictoDeNegocioException`, que [`ConflictoDeNegocioMapper`](../../src/main/java/ar/edu/uade/da2/mediconecta/ConflictoDeNegocioMapper.java) traduce a **HTTP 409** en formato Problem Details. La decisión está en el [ADR 0006](../adr/0006-patron-state-en-la-entidad-turno.md).

**Cómo leerlo.** Cada flecha es una transición válida; la etiqueta es el método del turno que la dispara (`reservar`, `confirmar`, `cancelar`, `expirar`) y quién lo origina. Cualquier método que no sea una flecha saliente de ese estado es una transición inválida y responde 409. `CANCELADO` es el único estado final. Expirar es la liberación automática del hold a los 5 minutos ([`ExpiradorDeHolds`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/negocio/ExpiradorDeHolds.java)), no una acción del paciente.

```mermaid
stateDiagram-v2
    [*] --> DISPONIBLE : abrirDisponibilidad()<br/>(el profesional abre la franja)

    DISPONIBLE --> EN_HOLD : reservar()<br/>(paciente; pone inicioHold)

    EN_HOLD --> CONFIRMADO : confirmar()<br/>(paciente)
    EN_HOLD --> DISPONIBLE : cancelar()<br/>(paciente; libera y suelta al paciente)
    EN_HOLD --> DISPONIBLE : expirar()<br/>(hold vencido a los 5 min; libera)

    CONFIRMADO --> CANCELADO : cancelar()<br/>(paciente; conserva al paciente)

    CANCELADO --> [*]

    note right of DISPONIBLE
        reservar es la única transición válida.
        confirmar / cancelar / expirar: 409.
    end note
    note right of EN_HOLD
        El hold retiene el turno 5 minutos.
        reservar: 409.
    end note
    note right of CONFIRMADO
        Solo se puede cancelar.
        reservar / confirmar / expirar: 409.
        Cancelar deshace cobro, sala y reclamo.
    end note
    note right of CANCELADO
        Estado final: toda transición es 409.
        La franja no vuelve a la agenda;
        el profesional abre otra.
    end note
```

## Tabla completa de transiciones

Las celdas **OK** son las flechas del diagrama; todas las demás lanzan `ConflictoDeNegocioException` → 409. Es la tabla que cubre [`TurnoEstadoTest`](../../src/test/java/ar/edu/uade/da2/mediconecta/turnos/datos/TurnoEstadoTest.java), celda por celda.

| Estado \ acción | `reservar` | `confirmar` | `cancelar` | `expirar` |
| --- | --- | --- | --- | --- |
| **DISPONIBLE** | **OK** → EN_HOLD | 409 | 409 | 409 |
| **EN_HOLD** | 409 | **OK** → CONFIRMADO | **OK** → DISPONIBLE (libera) | **OK** → DISPONIBLE (libera) |
| **CONFIRMADO** | 409 | 409 | **OK** → CANCELADO | 409 |
| **CANCELADO** | 409 | 409 | 409 | 409 |

## Reservar y confirmar van en dos pasos

Entre la validación y la transición hay un evento del punto de extensión (cobertura en la reserva; cobro y sala en la confirmación), así que esas dos acciones se parten en dos:

- `verificar<Acción>()` valida que la transición sea posible **sin mutar** (lanza el 409 si no). `ServicioDeTurnos` la llama **antes** del evento, para no consultar a la obra social ni cobrar el copago sobre un turno que no se puede reservar/confirmar.
- `reservar()` / `confirmar()` aplican la transición **después** del evento.

Así el observador del evento ve el turno en su estado previo (DISPONIBLE al reservar, EN_HOLD al confirmar) y, si el evento falla, la transacción revierte sin dejar un hold o una confirmación a medias. `cancelar` y `expirar` no tienen un evento en el medio, así que validan y mutan en un solo paso. El detalle del porqué está en el [ADR 0006](../adr/0006-patron-state-en-la-entidad-turno.md) y el orden transaccional completo de la confirmación, en el [diagrama de confirmar turno](confirmar-turno.md).

## Casos a tener presentes

- **El 409 ya existía; lo nuevo es de dónde sale.** Antes la validez de cada transición eran `if` dispersos en `ServicioDeTurnos`; ahora la decide el estado. El código HTTP y el formato (Problem Details) no cambian.
- **`cancelar` hace dos cosas distintas según el estado.** Desde `EN_HOLD` libera el turno (vuelve a DISPONIBLE y suelta al paciente, igual que `expirar`); desde `CONFIRMADO` lo deja `CANCELADO` y **conserva** al paciente, porque su pago reembolsado y su vista de "mis turnos" lo necesitan.
- **`expirar` no la invoca el paciente.** La dispara `ExpiradorDeHolds` cuando vence el hold. El guard de ese barrido ya asegura que el turno siga `EN_HOLD` antes de llamarla, así que la transición siempre es válida.
- **No hay `setEstado` público.** El campo `estado` solo cambia por estas cuatro transiciones. Fuera de producción, los tests fijan estados con `TurnoTestSupport.forzarEstado(...)`, que vive en el mismo paquete que `Turno`.
