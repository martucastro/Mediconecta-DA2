# ADR 0008: Una fachada `@Local` por componente como única puerta de entrada

- **Estado:** Aceptada
- **Fecha:** 2026-09-12 (decisión); registrada como ADR el 2026-11-29

> **En una línea:** cada componente publica una sola interfaz `@Local` (`ServicioDe<Componente>Local`) en su paquete `negocio`, implementada por un session bean. Ahí se declaran los roles y las transacciones de cada operación, y es lo único que invocan los recursos REST, los MDB, los observadores y los demás componentes. Ningún componente toca los DAO de otro.

## Contexto

- MediConecta tiene ocho componentes Java dentro del mismo WAR: usuarios, turnos, historia clínica, obras sociales, pagos, telemedicina, notificaciones y facturación. Cada uno tiene varias piezas internas: DAO, factory, adaptadores a terceros y observadores.
- Cada componente tiene varios tipos de consumidor:
  - recursos REST (`HistoriaClinicaResource`, `TurnosResource`, `PagosResource`…), que son beans CDI `@ApplicationScoped` y no EJB;
  - MDB (`NotificacionMDB`, `ReclamoMDB`, `TurnoConfirmadoFacturacionMDB`);
  - observadores de los eventos del turno (`CobroAlConfirmar`, `SalaAlConfirmar`, `CoberturaEnLaReserva`…, ADR 0003);
  - otros componentes: casi todos necesitan a usuarios, y pagos, telemedicina y facturación necesitan a turnos.
- Algunas operaciones son varios pasos que tienen que ocurrir juntos. `registrarConsulta` abre la historia si hace falta, guarda el diagnóstico y guarda cada receta; si el factory rechaza la tercera receta, nada de lo anterior puede quedar.
- Hay reglas de acceso que dependen del caller y no solo del rol: un paciente lee solo su propia historia y un usuario no administrador consulta solo su propio id.
- La primera fachada con interfaz fue la de historia clínica (`ServicioDeHistoriaClinicaLocal`, 2026-09-12), cuyo Javadoc ya dice "Patrón Facade: única puerta de entrada al componente". Pagos la siguió el 2026-09-28 y el 2026-11-17 se generalizó a los seis componentes restantes.

## Decisión

1. **Una interfaz `@Local` por componente.** Son ocho: `ServicioDeUsuariosLocal`, `ServicioDeTurnosLocal`, `ServicioDeHistoriaClinicaLocal`, `ServicioDeObrasSocialesLocal`, `ServicioDePagosLocal`, `ServicioDeTelemedicinaLocal`, `ServicioDeNotificacionesLocal` y `ServicioDeFacturacionLocal`. Su Javadoc documenta, por operación, quién la invoca, su transacción, sus roles y sus excepciones.
2. **La implementa un session bean.** Siete son `@Stateless`; `ServicioDeTurnos` es `@Stateful` porque sostiene el turno en curso (ADR 0001). Al implementar una interfaz `@Local` sin `@LocalBean`, el bean pierde la vista sin interfaz: inyectar la clase concreta no despliega. Los métodos públicos que no están en la interfaz (`validarCobertura`, `getTurnoEnCursoId`) no se pueden invocar desde fuera.
3. **Roles y transacciones se declaran en la fachada.** `@RolesAllowed`, `@PermitAll` y `@TransactionAttribute` van sobre el bean, no sobre el recurso REST. El contenedor intercepta la invocación al EJB, así que la regla se aplica igual para cualquier consumidor. Las reglas que dependen del caller se resuelven adentro, con `SessionContext` (`verificarQuePuedeLeerLaHistoria`, `consultarUsuario`). `web.xml` solo exige estar autenticado por ruta.
4. **Atomicidad declarativa.** `registrarConsulta` es `REQUIRED` y `DatosInvalidosException` es `@ApplicationException(rollback = true)`: si una receta es inválida, la transacción del contenedor deshace también el diagnóstico y las recetas anteriores.
5. **Entre componentes, solo por la fachada.** Un componente inyecta el `*Local` del otro, nunca su DAO ni su clase concreta: `ServicioDeHistoriaClinica` valida al paciente con `ServicioDeUsuariosLocal` en lugar de leer la tabla de usuarios, y `ServicioDeTelemedicina` obtiene el turno con `ServicioDeTurnosLocal`.

## Alternativas consideradas

### A. Que los recursos REST llamen directamente a los DAO

Se descartó por tres motivos:

- **No hay transacción ni roles declarativos.** Los recursos son beans CDI, no EJB. `registrarConsulta` armada desde el recurso con tres DAO perdería la atomicidad, o cada recurso tendría que demarcar la transacción a mano.
- **La regla se repetiría por consumidor.** Los MDB y los observadores también invocan operaciones de negocio; cada uno tendría que reimplementar las validaciones y los controles de acceso.
- **Mezcla HTTP y negocio.** El recurso hoy solo traduce: recibe, delega y arma el DTO.

### B. Que cada componente inyecte los DAO o el bean concreto de otro

Se descartó porque saltea las reglas del dueño de los datos. Leer `UsuarioDAO` desde historia clínica evitaría el control de `consultarUsuario` y acoplaría a historia clínica con el esquema de otra tabla. Con la interfaz `@Local`, además, el bean concreto no se puede inyectar.

### C. Una sola fachada global para toda la aplicación

Se descartó porque el ciclo de vida no es el mismo para todos: turnos es `@Stateful` y el resto `@Stateless`. Una fachada única obligaría a que todo fuera stateful o a partirla igual. También juntaría en una clase los roles y las transacciones de ocho componentes.

### D. Interfaces `@Remote`

Se descartó porque no hay consumidores en otra JVM: todo corre en el mismo WAR, y el servicio de recordatorios en Node.js recibe el tópico `TurnoConfirmado` por AMQP (ADR 0002), no invoca EJB. `@Remote` pasa los argumentos por valor, serializa las entidades y agrega un costo que nadie aprovecha.

## Consecuencias

### Positivas

- **Las reglas están en un solo lugar.** El recurso REST, el MDB y el observador pasan por el mismo interceptor de seguridad y transacción.
- **Las dependencias entre componentes se leen en los campos inyectados.** De otro componente solo se inyecta su `*Local`; ningún archivo importa el DAO de otro componente.
- **Las pruebas reemplazan componentes enteros.** `ServicioDeTelemedicinaTest` usa dobles de `ServicioDeTurnosLocal` y `ServicioDeUsuariosLocal` sin contenedor ni base.
- **El contrato está documentado.** El Javadoc de cada interfaz describe sus operaciones, y [`docs/interfaces-componentes.md`](../interfaces-componentes.md) las resume.

### Negativas

- **La fachada oculta los DAO, no el modelo.** Las operaciones devuelven entidades JPA: pagos, telemedicina, facturación y obras sociales importan `turnos.datos.Turno`, y casi todos importan `usuarios.datos.Usuario`. Un cambio en esas entidades llega a los demás componentes.
- **Las constantes de rol viven en la clase concreta.** Cinco componentes importan `ServicioDeUsuarios` para usar `ROL_PACIENTE`, `ROL_PROFESIONAL` y `ROL_ADMINISTRADOR`. No la invocan, pero dependen de la implementación al compilar.
- **Lo documentado y lo declarado pueden divergir.** El Javadoc de la interfaz describe roles y transacciones; las anotaciones están en el bean. El compilador no compara los dos.
- **La regla tiene excepciones.** `UsuariosResource.listar` repite `@RolesAllowed("ADMINISTRADOR")`, que ya aplica `listarUsuarios`. `PagoDAO`, `ReclamoDAO` y `NotificacionDAO` declaran `REQUIRES_NEW` para que un registro sobreviva al rollback de la fachada.
- **Los atributos solo actúan al cruzar el proxy.** Cuando `cotizarReserva` llama a `autorizarPrestacion` dentro del mismo bean, el `@TransactionAttribute` de `autorizarPrestacion` no se evalúa. Hoy coincide (`REQUIRED` en las dos), pero no lo garantiza nada.
- **La fachada no es el único contrato.** Los eventos de `PuntosDeExtension` (ADR 0003) son una segunda forma de engancharse a turnos que no pasa por `ServicioDeTurnosLocal`.

## Referencias en el código

- [`historiaclinica/negocio/ServicioDeHistoriaClinicaLocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/ServicioDeHistoriaClinicaLocal.java) y [`ServicioDeHistoriaClinica.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/ServicioDeHistoriaClinica.java)
- [`historiaclinica/presentacion/HistoriaClinicaResource.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/presentacion/HistoriaClinicaResource.java)
- [`usuarios/negocio/ServicioDeUsuariosLocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/negocio/ServicioDeUsuariosLocal.java) y [`ServicioDeUsuarios.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/negocio/ServicioDeUsuarios.java)
- [`turnos/negocio/ServicioDeTurnosLocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/turnos/negocio/ServicioDeTurnosLocal.java), [`obrassociales/negocio/ServicioDeObrasSocialesLocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/obrassociales/negocio/ServicioDeObrasSocialesLocal.java), [`pagos/negocio/ServicioDePagosLocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/pagos/negocio/ServicioDePagosLocal.java), [`telemedicina/negocio/ServicioDeTelemedicinaLocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/telemedicina/negocio/ServicioDeTelemedicinaLocal.java), [`notificaciones/negocio/ServicioDeNotificacionesLocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/notificaciones/negocio/ServicioDeNotificacionesLocal.java) y [`facturacion/negocio/ServicioDeFacturacionLocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/facturacion/negocio/ServicioDeFacturacionLocal.java)
- [`comun/negocio/DatosInvalidosException.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/comun/negocio/DatosInvalidosException.java)
- [`ServicioDeTelemedicinaTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/telemedicina/negocio/ServicioDeTelemedicinaTest.java)
- [`docs/interfaces-componentes.md`](../interfaces-componentes.md) y documento final, [secciones 2.1 y 4](../documento-final.md)
