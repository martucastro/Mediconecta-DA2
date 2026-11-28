# ADR 0005: Fallbacks ante un sistema externo caído, uno por integración

- **Estado:** Aceptada
- **Fecha:** 2026-11-28 (SCRUM-146, tercer checkpoint)
- **Reemplaza parcialmente:** [ADR 0003](0003-puntos-de-extension-con-eventos-cdi-sincronicos.md) y [ADR 0004](0004-adapter-para-el-legado-soap.md), en lo que dicen que la reserva falla entera si el legado no responde. El resto de ambos sigue vigente.

> **En una línea:** los tres clientes externos ya cortan a los 5 s, pero hasta ahora un timeout solo producía un error (503 o 502) y el rollback de todo el flujo. Cada integración tiene ahora un fallback con sentido de negocio: la **cobertura** se reserva pendiente de validación, la **sala de video** se crea después y el **pago** no se cobra a ciegas, pero el turno sigue reservado y se ofrece reintentar.

## Contexto

- Los clientes de la obra social (SOAP), de la pasarela y del proveedor de video tienen un timeout de respuesta de 5 s y un circuit breaker propio (`CircuitBreaker`). El breaker solo hacía que las fallas llegaran más rápido.
- Los tres observadores del turno (ADR 0003) dejaban salir la excepción "no disponible" con `rollback = true`. La reserva o la confirmación entera se revertía y el paciente recibía 503 o 502. Con el legado caído, nadie reservaba; con el video caído, nadie confirmaba un turno de telemedicina, y había que reembolsar el cobro que ya se había hecho (`CompensacionDeCobro`).
- El criterio del tercer checkpoint es "timeout de 5 segundos con fallback": con un sistema externo caído, el flujo afectado tiene que seguir funcionando, aunque degradado.
- La restricción técnica que condiciona todo: una excepción `@ApplicationException(rollback = true)` que cruza el límite de un EJB marca la transacción para rollback aunque alguien la atrape después. Un fallback tiene que atrapar la falla **antes** de que cruce el EJB, o la transacción ya está perdida.

## Decisión

Un fallback por integración, elegido según qué le conviene al paciente y qué se puede deshacer después.

### 1. Obra social caída: se reserva con la cobertura pendiente de validación

- `ServicioDeObrasSociales.cotizarReserva` atrapa `ObraSocialNoDisponibleException` y devuelve `Cobertura.pendiente(arancel)`: nada autorizado, sin número de autorización y **copago provisorio igual al arancel** (el máximo que podría pagar el paciente). No guarda ninguna autorización.
- `CoberturaEnLaReserva` deja la marca `Turno.coberturaPendiente = true`. El turno queda `EN_HOLD` con su temporizador, y la respuesta lo muestra (`coberturaPendiente` en `TurnoDTO`).
- `RevalidadorDeCoberturas` (singleton con `@Schedule`, cada 10 s) busca los holds pendientes y llama a `ServicioDeObrasSociales.revalidarCobertura`: pide la autorización, y `ServicioDeTurnos.aplicarCoberturaRevalidada` completa copago, porcentaje y autorización, en la misma transacción. Si el legado sigue caído, corta la pasada en el primer fallo.
- **No se cobra el copago provisorio.** `CoberturaAlConfirmar` (prioridad 50, antes del cobro) revalida antes de confirmar. Si el legado sigue caído, la confirmación responde 503 con `Retry-After`, el turno sigue `EN_HOLD` y el paciente reintenta. Es el mismo criterio que la pasarela: no se cobra a ciegas, y cobrar el arancel completo obligaría después a devolver la diferencia por un reembolso parcial que la pasarela no soporta.
- Solo degrada la **caída** del legado. Un fault `Client` (datos mal cargados) sigue siendo 400.

### 2. Video caído: se confirma el turno sin sala y se crea después

- `ServicioDeTelemedicina.crearSesion` atrapa `ProveedorDeVideoNoDisponibleException` y guarda la `SesionVideo` en el estado nuevo `PENDIENTE`, sin sala ni enlaces. La confirmación sigue: el copago se cobra, el turno queda `CONFIRMADO` y se publica `TurnoConfirmado`. Un `POST /telemedicina/turno/{id}` responde 202 en ese caso.
- `ReintentoDeSalas` (singleton con `@Schedule`, cada 15 s) pide la sala de cada sesión `PENDIENTE`. Si el proveedor responde, la sesión pasa a `CREADA` con un `UPDATE` condicional (`SesionVideoDAO.completarSiPendiente`), que no pisa una sesión cancelada mientras tanto. Si el turno ya no corresponde (cancelado, otro paciente), cancela la sesión en vez de reintentar.
- El paciente y el profesional ven `estado = PENDIENTE` y `enlace = null` en `GET /telemedicina/turno/{id}` hasta que la sala existe.
- Un 4xx del proveedor (409) no es una caída y sigue fallando la confirmación: reintentar no lo arregla.

### 3. Pasarela caída: no se cobra a ciegas, el turno sigue reservado y se ofrece reintentar

- Cobrar sin respuesta de la pasarela no es degradable: no se puede confirmar un turno impago, y guardar la tarjeta para cobrarla después no es aceptable (el token no se persiste).
- `CobroAlConfirmar` traduce `PasarelaNoDisponibleException` a `TurnoReservadoSinCobroException`. Sigue siendo un 502, pero el cuerpo dice que no se cobró nada, que el turno sigue reservado y hasta cuándo (`reservaVenceEn`), e incluye `Retry-After: 30`. El turno queda `EN_HOLD` y el paciente reintenta mientras dure la reserva.
- `CobroInciertoException` (el pedido salió y no hubo respuesta) **no** se traduce: la pasarela pudo haber cobrado, y ofrecer reintentar podría cobrar dos veces. Queda `INCIERTO` para conciliar.

### Dónde se atrapa

| Fallback | Dónde se atrapa la excepción | Por qué ahí |
|---|---|---|
| Cobertura | Dentro de `ServicioDeObrasSociales.cotizarReserva`, antes de salir del EJB | La reserva sigue en la misma transacción |
| Video | Dentro de `ServicioDeTelemedicina.crearSesion` | La confirmación sigue en la misma transacción |
| Pago | Sale del EJB de pagos (rollback) y `CobroAlConfirmar` la cambia por otra del mismo tipo | La confirmación **debe** revertirse: lo que cambia es el mensaje |

## Alternativas consideradas

### A. Seguir con el rollback y mejorar solo el mensaje

El flujo afectado dejaba de funcionar con cualquier caída, que es lo que el checkpoint pide evitar. Se descartó para cobertura y video. Se aplicó solo al pago, donde el rollback es lo correcto.

### B. Reservar como particular, sin marcar el copago como provisorio

Es lo que ADR 0004 y el documento técnico (sección 6.3) descartaron, y tenían razón: un afiliado podría terminar pagando el valor total por una falla del legado. La marca `coberturaPendiente`, más la revalidación antes del cobro, resuelve el problema que tenía esa opción.

### C. Cobrar el copago provisorio y devolver la diferencia al revalidar

Necesita un reembolso parcial, que `PasarelaDePagoAdapter` no ofrece, y expone al paciente a pagar de más por una falla ajena. Se descartó.

### D. Crear la sala con un `@ObservesAsync` después de la confirmación

Saca la llamada HTTP de la transacción, pero no deja rastro de que la sala falta si el proceso muere antes de crearla. El estado `PENDIENTE` en la base es durable y el reintento sobrevive a un reinicio del servidor.

### E. Colas JMS con reintentos para la sala y la cobertura

Es la herramienta que usa el reclamo (ADR 0002), pero acá hay que **ver** el estado pendiente en el turno y en la sala, y consultarlo por HTTP. Un `@Schedule` sobre filas en estado `PENDIENTE` es más simple y alcanza.

## Consecuencias

**Positivas**

- Con cada sistema externo caído, el flujo afectado sigue funcionando: se reserva, se confirma, o el paciente sabe qué pasó y cuánto tiempo tiene para reintentar.
- Desaparece el cobro huérfano por video caído: la confirmación ya no se revierte después de cobrar, así que no hay nada que compensar.
- El estado degradado se ve: `coberturaPendiente` en el turno y `PENDIENTE` en la sala, con sus tests, su escenario en `smoke-test.sh --resiliencia` y la carpeta `08` de Postman.

**Negativas**

- Con la cobertura pendiente, un paciente que **sí** tiene cobertura ve un copago provisorio mayor que el real hasta que el legado vuelve. La respuesta lo marca, pero el número engaña si no se lee la marca.
- Confirmar un turno con la cobertura pendiente depende de que el legado vuelva antes de que venza el hold (5 minutos). Si no vuelve, el turno se libera. No se extiende el hold: hacerlo exigiría escribir en la fila del turno desde una transacción que ya está marcada para rollback.
- La autorización que `revalidarCobertura` pide puede quedar emitida sin que el turno la use, si el hold vence justo en el medio. Es el mismo límite que ya tenía la reserva (documento técnico, sección 6.3).
- Un turno de telemedicina puede confirmarse sin sala. Si el proveedor no vuelve antes de la consulta, el paciente llega a su turno sin enlace. No hay aviso al paciente cuando la sala se crea: tiene que consultar `GET /telemedicina/turno/{id}`.
- Dos procesos más con `@Schedule` (`RevalidadorDeCoberturas` y `ReintentoDeSalas`). Son singletons con `@Lock(READ)` y sin transacción propia, igual que el barrido de `ExpiradorDeHolds`, y se reprograman en cada arranque.
- `sesiones_video.salaid`, `enlaceprofesional` y `enlacepaciente` pasan a admitir nulos. `ReparacionDeEsquema` quita el `NOT NULL` en una base existente.

## Referencias en el código

- `Cobertura.pendiente`, `ServicioDeObrasSociales.cotizarReserva` y `revalidarCobertura`, `CoberturaEnLaReserva`, `CoberturaAlConfirmar`, `RevalidadorDeCoberturas`
- `Turno.coberturaPendiente`, `ServicioDeTurnos.aplicarCoberturaRevalidada`, `PuntosDeExtension.REVALIDACION_COBERTURA`
- `SesionVideo.pendiente`, `EstadoSesionVideo.PENDIENTE`, `ServicioDeTelemedicina.crearSesion`, `ReintentoDeSalas`, `SesionVideoDAO.completarSiPendiente`
- `CobroAlConfirmar`, `TurnoReservadoSinCobroException`, `PasarelaNoDisponibleMapper`
- Pruebas: `FallbacksConSistemaExternoCaidoTest` arma el flujo real con cada sistema caído; además `ServicioDeObrasSocialesTest`, `CoberturaAlConfirmarTest`, `RevalidadorDeCoberturasTest`, `ServicioDeTelemedicinaTest`, `ReintentoDeSalasTest`, `CobroAlConfirmarTest` y `PasarelaNoDisponibleMapperTest`
- Demo: `deploy/smoke-test.sh --resiliencia` (pasos 1, 3 y 4), `deploy/demo-circuit-breaker.sh` y la carpeta `08` de Postman
