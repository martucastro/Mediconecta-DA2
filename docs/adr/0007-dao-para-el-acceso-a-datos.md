# ADR 0007: Un DAO `@Stateless` por agregado para el acceso a datos

- **Estado:** Aceptada
- **Fecha:** 2026-09-07 (decisión); registrada como ADR el 2026-11-29

> **En una línea:** el acceso a la base pasa por diez DAO `@Stateless`, uno por agregado y siempre en el subpaquete `datos` de su componente. Son los únicos de los componentes que inyectan el `EntityManager`; los servicios de negocio solo conocen sus métodos. Los métodos con semántica transaccional propia (el lock pesimista de `TurnoDAO.buscarParaActualizar` y los `REQUIRES_NEW` de `PagoDAO`, `ReclamoDAO` y `NotificacionDAO`) viven en el DAO porque ese atributo solo actúa cuando la llamada cruza el proxy de otro bean.

## Contexto

- MediConecta usa JPA (Hibernate sobre PostgreSQL) con una única unidad de persistencia, `mediconectaPU`. Cada componente tiene tres capas (`presentacion`, `negocio` y `datos`) y es dueño de sus tablas.
- Las reglas de negocio están en los servicios `@Stateless` (`ServicioDeTurnos`, `ServicioDePagos`, `ServicioDeFacturacion`…) y necesitan leer y escribir entidades sin que cada regla arme su propia consulta JPQL.
- Algunos accesos a datos no son triviales y tienen que comportarse igual desde cualquier llamador:
  1. **Concurrencia sobre el turno.** Dos pacientes que reservan el mismo turno a la vez leen los dos `DISPONIBLE` y el segundo `merge` pisa al primero. Además, el barrido de `ExpiradorDeHolds` puede tener el turno cargado en el contexto de persistencia, y `Turno` no tiene `@Version` que detecte una copia vieja.
  2. **Rastros que sobreviven al rollback.** El intento de cobro tiene que quedar registrado aunque la pasarela falle y la confirmación se revierta; el intento fallido de un reclamo tiene que quedar aunque el MDB relance la excepción; una notificación duplicada tiene que chocar con el `UNIQUE` de `turnoId` sin arrastrar la transacción del mensaje.
  3. **Transiciones que no se pisan.** El `ReclamoMDB` que presenta un reclamo y la cancelación del turno que lo anula pueden tocar la misma fila al mismo tiempo (SCRUM-128).
- `REQUIRES_NEW` es un atributo del contenedor EJB: solo tiene efecto cuando la llamada entra por el proxy de un bean. Invocado desde un método del mismo bean, se ignora sin aviso.
- Las reglas de negocio se prueban con Mockito, sin contenedor ni base.

## Decisión

1. **Un DAO por agregado, en el subpaquete `datos` de su componente.** Son diez: `UsuarioDAO`, `TurnoDAO`, `HistoriaClinicaDAO`, `EntradaClinicaDAO`, `AfiliacionDAO`, `AutorizacionDAO`, `PagoDAO`, `SesionVideoDAO`, `NotificacionDAO` y `ReclamoDAO`. Historia clínica y obras sociales tienen dos; el resto, uno. Ningún componente importa el DAO de otro: los datos ajenos se piden a la fachada del dueño.
2. **Todos son `@Stateless` e inyectan `@PersistenceContext(unitName = "mediconectaPU")`.** Son clases concretas, sin interfaz ni clase base. Sus métodos usan el vocabulario del componente (`guardar`, `buscarPorId`, `listarPorPaciente`, `listarHoldsVencidos`…) y todos los parámetros van con `setParameter`, nunca concatenados en el JPQL.
3. **El negocio no toca el `EntityManager`.** Fuera de los subpaquetes `datos`, la única clase que lo inyecta es `ReparacionDeEsquema`, un `@Singleton @Startup` del paquete raíz que repara restricciones del esquema con SQL nativo al desplegar; no es un componente de negocio.
4. **La semántica transaccional de un acceso vive en el DAO:**

| Método | Qué hace | Por qué en el DAO |
|---|---|---|
| `TurnoDAO.buscarParaActualizar` | `em.find` con `PESSIMISTIC_WRITE` y, si hay fila, `em.refresh` | Serializa reservar, confirmar, cancelar y liberar holds, y relee la fila aunque el contexto ya tuviera una copia. Las lecturas que no deciden nada usan `buscarPorId`, sin lock |
| `PagoDAO.guardarEnNuevaTransaccion`, `actualizarEnNuevaTransaccion` y `registrarCompensacion` | `REQUIRES_NEW` | `ServicioDePagos` y `CompensacionDeCobro` las llaman a través del proxy del DAO, así que el rastro del pago se confirma aunque el cobro se revierta |
| `ReclamoDAO.registrarIntentoFallido` | `REQUIRES_NEW` y `UPDATE` condicional (`WHERE estado = PENDIENTE`) | `ServicioDeFacturacion` lo llama a través del proxy; el intento sobrevive al rollback del mensaje |
| `ReclamoDAO.marcarEnviado` y `cambiarEstado` | `UPDATE` condicional que devuelve si tocó la fila | De dos transiciones concurrentes gana una sola, sin tomar el lock al leer |
| `NotificacionDAO.guardar` | `REQUIRES_NEW` | El choque con el `UNIQUE` revierte solo el insert, y `ServicioDeNotificaciones` descarta el duplicado |

5. **En las pruebas, el DAO es el punto de reemplazo.** Las pruebas de negocio (`ServicioDeTurnosTest`, `ServicioDeFacturacionTest`, entre otras) declaran el DAO como `@Mock`. Los DAO con lógica propia tienen su prueba con un `EntityManager` simulado: `TurnoDAOTest` verifica el orden `find` con lock y después `refresh`, y `UsuarioDAOTest`, la normalización del email.

## Alternativas consideradas

### A. Inyectar el `EntityManager` directamente en los servicios de negocio

Se descartó por tres motivos:

- **`REQUIRES_NEW` no funcionaría.** El método que guarda el rastro tendría que estar en el mismo servicio que cobra, y una llamada interna no pasa por el proxy: el atributo se ignoraría y el rollback del cobro se llevaría el rastro. Habría que inventar un bean aparte solo para eso, que es un DAO con otro nombre.
- **El lock y el `refresh` se repetirían.** `ServicioDeTurnos` y `ExpiradorDeHolds` toman el turno con lock por separado. Cada uno tendría que recordar el `refresh`, y el defecto del barrido que devolvía a `DISPONIBLE` un turno recién confirmado reaparecería en el que lo olvidara.
- **Las pruebas de negocio tendrían que simular JPA.** Hoy un `when(turnoDAO.listarPorProfesional(...))` alcanza; con el `EntityManager` en el servicio, cada prueba tendría que simular `createQuery`, `setParameter` y `getResultList`.

### B. Un DAO genérico o una clase base (`GenericDAO<T, ID>`, al estilo de Spring Data)

Se descartó porque lo único que los diez DAO tienen en común es `guardar` con `em.persist` y, en algunos, `buscarPorId` con `em.find`. Todo lo demás es específico: `buscarParaActualizar`, los `UPDATE` condicionales de `ReclamoDAO`, los `REQUIRES_NEW`. Una clase base ahorraría dos líneas por DAO y agregaría herencia entre EJB, y un `actualizar` genérico invitaría a usarlo donde el código necesita un `UPDATE` condicional. Spring Data, además, no forma parte del stack de Jakarta EE sobre WildFly.

### C. Active Record: que cada entidad sepa guardarse

Se descartó porque las entidades JPA no pueden recibir un `EntityManager` inyectado ni atributos transaccionales: no son beans. `Turno`, además, ya tiene su propio comportamiento (el patrón State de ADR 0006), y sumarle la persistencia mezclaría dos motivos de cambio en la misma clase.

## Consecuencias

### Positivas

- **JPA queda en la capa de datos.** Un `grep` de `@PersistenceContext` en `src/main/java` encuentra once clases: los diez DAO y `ReparacionDeEsquema`.
- **La semántica delicada tiene un solo lugar.** El lock con relectura y los rastros en transacción propia están escritos una vez, con el porqué en el Javadoc, y todos los llamadores los heredan.
- **El negocio se prueba sin base.** El DAO se reemplaza con un `@Mock` y la prueba verifica qué se guarda y cuándo.
- **Las consultas son parametrizadas por construcción.** Las pruebas de inyección SQL/JPQL de SCRUM-153 dependen de que todo pase por `setParameter` en los DAO.

### Negativas

- **Boilerplate repetido.** Los diez DAO repiten el mismo `@PersistenceContext` y casi todos el mismo `guardar`. Es el precio de la alternativa B.
- **Convenciones dispares entre DAO.** Una búsqueda sin resultado devuelve `null`, pero se resuelve de dos formas: `getResultList` vacío (`HistoriaClinicaDAO.buscarPorPaciente`) o `NoResultException` atrapada (`ReclamoDAO.buscarPorTurno`). No hay `Optional`.
- **`REQUIRES_NEW` depende de una regla que el compilador no ve.** Si alguien mueve una llamada a `guardarEnNuevaTransaccion` dentro del propio DAO, el atributo deja de actuar sin error. La regla está documentada en el Javadoc de cada método, no en el tipo.
- **El DAO no esconde la entidad.** Devuelve entidades administradas: lo que el negocio cambia en ellas se persiste al confirmar la transacción aunque no llame a `actualizar` (así funciona `TurnoEnReserva.getTurno()`). Y el contexto de persistencia es uno por transacción JTA, así que `PagoDAO.sincronizar` manda a la base también lo que escribieron otros componentes.
- **Sin interfaz, el DAO concreto es el contrato.** Las pruebas lo reemplazan con un doble de Mockito sobre la clase; cambiar de tecnología de persistencia obligaría a tocar cada DAO, aunque no a sus llamadores.

## Referencias en el código

- [`turnos/datos/TurnoDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/datos/TurnoDAO.java), usado por [`ServicioDeTurnos.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/negocio/ServicioDeTurnos.java) y [`ExpiradorDeHolds.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/negocio/ExpiradorDeHolds.java)
- [`pagos/datos/PagoDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/pagos/datos/PagoDAO.java), usado por [`ServicioDePagos.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/pagos/negocio/ServicioDePagos.java) y [`CompensacionDeCobro.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/pagos/negocio/CompensacionDeCobro.java)
- [`facturacion/datos/ReclamoDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/facturacion/datos/ReclamoDAO.java), usado por [`ServicioDeFacturacion.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/facturacion/negocio/ServicioDeFacturacion.java)
- [`notificaciones/datos/NotificacionDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/notificaciones/datos/NotificacionDAO.java)
- [`usuarios/datos/UsuarioDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/datos/UsuarioDAO.java), [`historiaclinica/datos/HistoriaClinicaDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/datos/HistoriaClinicaDAO.java), [`EntradaClinicaDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/datos/EntradaClinicaDAO.java), [`obrassociales/datos/AfiliacionDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/obrassociales/datos/AfiliacionDAO.java), [`AutorizacionDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/obrassociales/datos/AutorizacionDAO.java) y [`telemedicina/datos/SesionVideoDAO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/telemedicina/datos/SesionVideoDAO.java)
- [`ReparacionDeEsquema.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ReparacionDeEsquema.java), la única clase fuera de `datos` que inyecta el `EntityManager`
- [`TurnoDAOTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/turnos/datos/TurnoDAOTest.java), [`UsuarioDAOTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/usuarios/datos/UsuarioDAOTest.java) y [`ServicioDeTurnosTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/turnos/negocio/ServicioDeTurnosTest.java)
- Documento técnico, [sección 8.1](../documento-tecnico.md); documento final, [§4](../documento-final.md)
