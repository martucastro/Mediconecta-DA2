# Decisiones de arquitectura (ADR)

Cada ADR registra una decisión de arquitectura relevante de MediConecta: el problema, lo que se decidió, las alternativas que se descartaron y por qué, y lo que la decisión cuesta. Todas citan las clases reales del código y se verificaron contra `src/main/java`.

| N.º | Decisión | Estado | Fecha |
|---|---|---|---|
| [0001](0001-estado-del-hold-en-la-fila-del-turno.md) | El estado del hold vive en la fila del turno, no en la memoria del bean stateful | Aceptada | 2026-09-13 |
| [0002](0002-topico-para-avisar-cola-para-el-reclamo.md) | Tópico `TurnoConfirmado` para avisar, cola `ReclamosFacturacion` para el reclamo | Aceptada | 2026-10-01 |
| [0003](0003-puntos-de-extension-con-eventos-cdi-sincronicos.md) | Puntos de extensión del turno con eventos CDI sincrónicos, no con JMS | Aceptada (matizada por 0012) | 2026-09-28 |
| [0004](0004-adapter-para-el-legado-soap.md) | Adapter propio para el legado SOAP de la obra social | Aceptada (parcialmente reemplazada por 0012) | 2026-09-28 |
| [0005](0005-jwt-en-vez-de-http-basic.md) | JWT en vez de HTTP Basic para autenticar a la SPA | Aceptada | 2026-11-28 |
| [0006](0006-patron-state-en-la-entidad-turno.md) | Patrón State en la entidad `Turno`, con el enum `EstadoTurno` como portador del comportamiento | Aceptada | 2026-11-29 |
| [0007](0007-dao-para-el-acceso-a-datos.md) | Un DAO `@Stateless` por agregado para el acceso a datos | Aceptada | 2026-09-07 |
| [0008](0008-fachada-por-componente.md) | Una fachada `@Local` por componente como única puerta de entrada | Aceptada | 2026-09-12 |
| [0009](0009-factory-para-las-entradas-clinicas.md) | Factory para crear y validar las entradas de la historia clínica | Aceptada | 2026-09-12 |
| [0010](0010-circuit-breaker-propio-para-los-sistemas-externos.md) | Circuit breaker propio para los sistemas externos | Aceptada | 2026-11-12 |
| [0011](0011-gateway-de-ia-para-sugerir-especialidad.md) | Gateway de IA para sugerir la especialidad por síntomas | Aceptada | 2026-11-29 |
| [0012](0012-fallbacks-ante-sistemas-externos-caidos.md) | Un fallback por integración cuando el sistema externo cae: cobertura pendiente, sala diferida, pago sin cobrar | Aceptada | 2026-11-28 |

La fecha es la de la decisión. Los primeros cuatro ADR se redactaron el 2026-11-17, a partir del código y de los documentos técnicos; el 0005 se redactó el mismo día de la decisión. Del 0007 al 0010 se redactaron el 2026-11-29 y registran patrones que ya estaban en el código; la fecha de cada uno es la del commit que introdujo el patrón. El 0011 se redactó el mismo día de la decisión.

## Cómo leerlos

- **Por dónde empezar.** 0001 explica el componente stateful. 0002 y 0003 son las dos caras de la misma línea divisoria: lo que decide si un paso del turno ocurre es síncrono y comparte su transacción (0003); lo que reacciona a un hecho ya confirmado es asincrónico y corre en su propia transacción (0002). 0004 es la integración con el tercero que impone su contrato. 0005 reemplaza el mecanismo de autenticación que usan todas las demás. 0006 mete el ciclo de vida del turno dentro de la entidad con el patrón State, y se apoya en el orden de los eventos que fija 0003. 0007 a 0010 son los patrones estructurales sobre los que se apoyan todas las anteriores: 0008 fija cómo se entra a un componente, 0007 cómo llega cada componente a la base, 0009 cómo se crean las entradas de la historia clínica y 0010 cómo se protegen los adaptadores de 0004 cuando un tercero no responde. 0011 aplica esas mismas piezas (fachada, adapter y circuit breaker) al gateway de IA que sugiere la especialidad. 0012 dice qué pasa con cada integración externa cuando el tercero no responde: cada una tiene su fallback.
- **Formato.** Es el de Michael Nygard: título, estado, fecha, contexto, decisión, alternativas consideradas (cada una con el motivo del descarte) y consecuencias, positivas y negativas. Cada ADR cierra con las referencias al código.
- **Un ADR no se reescribe.** Si una decisión cambia, se agrega un ADR nuevo con el número siguiente, y el anterior pasa a estado "Reemplazada por ADR NNNN".
