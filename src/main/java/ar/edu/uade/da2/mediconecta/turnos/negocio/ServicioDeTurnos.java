package ar.edu.uade.da2.mediconecta.turnos.negocio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.comun.negocio.VersionDesactualizadaException;
import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoDAO;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuarios;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJBAccessException;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateful;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.JMSRuntimeException;
import jakarta.jms.MapMessage;
import jakarta.jms.Topic;

/**
 * Componente stateful: mantiene el hold de un turno durante la conversacion
 * reservar -> confirmar/cancelar.
 *
 * La expiracion del hold NO vive aca sino en ExpiradorDeHolds. La especificacion
 * de Jakarta Enterprise Beans no permite crear timers sobre un stateful session
 * bean; ver el javadoc de ese componente para el detalle.
 */
@Stateful
@RolesAllowed({ ServicioDeUsuarios.ROL_PACIENTE, ServicioDeUsuarios.ROL_PROFESIONAL,
        ServicioDeUsuarios.ROL_ADMINISTRADOR })
public class ServicioDeTurnos implements ServicioDeTurnosLocal {

    @Resource
    private SessionContext contexto;

    private final TurnoDAO turnoDAO;

    private final ExpiradorDeHolds expirador;

    // Facade hacia ServicioDeUsuarios: ServicioDeTurnos orquesta la validacion
    // del paciente antes de reservar.
    private final ServicioDeUsuariosLocal servicioDeUsuarios;

    // Puntos de extension: obras sociales, pagos, telemedicina y el reclamo se
    // enganchan observando estos eventos, no con una dependencia desde aca.
    // Ver PuntosDeExtension para el orden y el porque.
    private final Event<TurnoEnReserva> eventoReserva;

    private final Event<TurnoEnConfirmacion> eventoConfirmacion;

    private final Event<TurnoEnCancelacion> eventoCancelacion;

    // JMSContext inyectado por el contenedor: participa de la misma transaccion
    // JTA que confirmarTurno (ver publicarTurnoConfirmado). No conoce el nombre
    // de ningun consumidor: publica en un topico y listo.
    private final JMSContext jmsContext;

    @Resource(lookup = "java:/jms/topic/TurnoConfirmado")
    private Topic topicoTurnoConfirmado;

    private Long turnoEnCursoId;

    @Inject
    public ServicioDeTurnos(TurnoDAO turnoDAO, ExpiradorDeHolds expirador,
            ServicioDeUsuariosLocal servicioDeUsuarios, Event<TurnoEnReserva> eventoReserva,
            Event<TurnoEnConfirmacion> eventoConfirmacion, Event<TurnoEnCancelacion> eventoCancelacion,
            JMSContext jmsContext) {
        this.turnoDAO = turnoDAO;
        this.expirador = expirador;
        this.servicioDeUsuarios = servicioDeUsuarios;
        this.eventoReserva = eventoReserva;
        this.eventoConfirmacion = eventoConfirmacion;
        this.eventoCancelacion = eventoCancelacion;
        this.jmsContext = jmsContext;
    }

    @PostConstruct
    public void iniciar() {
        System.out.println("[ServicioDeTurnos] Instancia creada: " + this);
    }

    @PreDestroy
    public void finalizar() {
        System.out.println("[ServicioDeTurnos] Instancia destruida: " + this);
    }

    @PermitAll
    public List<Turno> consultarDisponibilidad(Long profesionalId) {
        return turnoDAO.listarDisponiblesPorProfesional(profesionalId);
    }

    /**
     * Lectura de un turno por id, a traves de la fachada.
     *
     * La expone para que otros componentes (por ejemplo ServicioDePagos) puedan
     * resolver quien es el paciente y el profesional de un turno sin tocar el
     * TurnoDAO: la regla del sistema es que los componentes se hablan por sus
     * fachadas, nunca por la base del otro. Hereda el @RolesAllowed de clase.
     */
    public Turno obtenerTurno(Long turnoId) {
        return turnoDAO.buscarPorId(turnoId);
    }

    /**
     * Igual que obtenerTurno, pero tomando el lock de escritura sobre la fila
     * (ver TurnoDAO.buscarParaActualizar).
     *
     * Para otro componente que tiene que decidir algo sobre el turno sin que
     * otro pedido lo cambie en el medio. ServicioDeTelemedicina lo usa al
     * crear la sala: dos pedidos simultaneos quedan serializados y el segundo
     * encuentra la sala del primero en vez de chocar con la restriccion unica.
     * Dentro de confirmarTurno el lock ya lo tiene la misma transaccion, asi que
     * no espera a nadie. MANDATORY porque un lock fuera de una transaccion se
     * libera en el acto y no protege nada.
     */
    @TransactionAttribute(TransactionAttributeType.MANDATORY)
    public Turno obtenerTurnoParaActualizar(Long turnoId) {
        return turnoDAO.buscarParaActualizar(turnoId);
    }

    /**
     * Lectura de un turno para la API (GET /api/turnos/{id}, SCRUM-141), a
     * diferencia de obtenerTurno, que es para otros componentes y no mira quien
     * pregunta.
     *
     * Solo su paciente, su profesional o un administrador. Un turno inexistente
     * responde igual que uno ajeno (403), con el mismo criterio que
     * ServicioDeTelemedicina: si respondiera distinto, cualquiera podria
     * recorrer ids y averiguar cuales existen.
     */
    public Turno verTurno(Long turnoId) {
        if (turnoId == null) {
            throw new DatosInvalidosException("El id del turno es obligatorio");
        }
        Turno turno = turnoDAO.buscarPorId(turnoId);
        if (turno != null && contexto.isCallerInRole(ServicioDeUsuarios.ROL_ADMINISTRADOR)) {
            return turno;
        }
        Usuario caller = usuarioAutenticado();
        boolean esParte = turno != null
                && (esElUsuario(turno.getPaciente(), caller) || esElUsuario(turno.getProfesional(), caller));
        if (!esParte) {
            throw new EJBAccessException("Solo el paciente, el profesional del turno o un "
                    + "administrador pueden verlo.");
        }
        return turno;
    }

    /**
     * Lectura de un turno para los procesos en segundo plano (SCRUM-146), que
     * corren sin usuario autenticado: el reintento de salas de video no puede
     * pasar por obtenerTurno, que exige un rol. @PermitAll solo se expone por
     * la interfaz local: no hay endpoint REST sobre este metodo.
     */
    @PermitAll
    @TransactionAttribute(TransactionAttributeType.SUPPORTS)
    public Turno obtenerTurnoDelSistema(Long turnoId) {
        return turnoDAO.buscarPorId(turnoId);
    }

    /**
     * Los holds con la cobertura pendiente de validacion (SCRUM-146), para el
     * proceso de segundo plano que los revalida. Sin usuario autenticado, igual
     * que obtenerTurnoDelSistema.
     */
    @PermitAll
    @TransactionAttribute(TransactionAttributeType.SUPPORTS)
    public List<Turno> listarConCoberturaPendiente() {
        return turnoDAO.listarConCoberturaPendiente();
    }

    /**
     * Completa la cobertura de un turno que quedo pendiente (SCRUM-146) con lo
     * que acaba de responder la obra social: copago real, porcentaje y numero de
     * autorizacion. Solo actua sobre un turno que sigue EN_HOLD con la cobertura
     * pendiente: si lo vencio el hold, lo cancelo el paciente o ya lo resolvio
     * otro proceso, no hace nada y devuelve false. Toma el lock de la fila para
     * no pisar a una confirmacion en curso.
     */
    @PermitAll
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public boolean aplicarCoberturaRevalidada(Long turnoId, boolean autorizada, BigDecimal porcentaje,
            BigDecimal copago, String numeroAutorizacion) {
        Turno turno = turnoDAO.buscarParaActualizar(turnoId);
        if (turno == null || !turno.isCoberturaPendiente() || turno.getEstado() != EstadoTurno.EN_HOLD) {
            return false;
        }
        turno.setCoberturaAutorizada(autorizada);
        turno.setCoberturaPorcentaje(porcentaje);
        turno.setCopago(copago);
        turno.setNumeroAutorizacion(numeroAutorizacion);
        turno.setCoberturaPendiente(false);
        turnoDAO.actualizar(turno);
        return true;
    }

    /**
     * Turnos del usuario autenticado: lo que necesita su home (proximo turno)
     * o su agenda (en hold, confirmados y los confirmados que cancelo).
     *
     * El id nunca llega por parametro, siempre sale del caller autenticado:
     * si viniera del cliente, un paciente podria pedir los turnos de otro
     * pasandole un id ajeno. ADMINISTRADOR queda afuera a proposito, con
     * @RolesAllowed propio en vez del de la clase: este endpoint es la vista
     * personal de un paciente o un profesional, no una consulta administrativa
     * sobre cualquier agenda.
     *
     * El filtro de fecha solo aplica al profesional (agenda del dia); para un
     * paciente se ignora, porque sus turnos ya son pocos.
     */
    @RolesAllowed({ ServicioDeUsuarios.ROL_PACIENTE, ServicioDeUsuarios.ROL_PROFESIONAL })
    public List<Turno> misTurnos(LocalDate fecha) {
        Usuario usuario = usuarioAutenticado();
        if (contexto.isCallerInRole(ServicioDeUsuarios.ROL_PROFESIONAL)) {
            return turnoDAO.listarPorProfesional(usuario.getId(), fecha);
        }
        return turnoDAO.listarPorPaciente(usuario.getId());
    }

    /**
     * Abre una franja disponible en la agenda del profesional autenticado.
     * Sin esto no hay forma de que existan turnos para reservar.
     *
     * modalidad null equivale a PRESENCIAL. El consultorio solo aplica a las
     * franjas presenciales: un turno de telemedicina con consultorio le diria al
     * paciente que se presente en un lugar al que no tiene que ir.
     */
    @RolesAllowed(ServicioDeUsuarios.ROL_PROFESIONAL)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Turno abrirDisponibilidad(LocalDateTime fechaHora, ModalidadTurno modalidad,
            String consultorio) {
        // La validacion vive aca y no en el recurso REST: es una regla del
        // negocio (una franja sin horario no es una franja), y tiene que valer
        // igual si manana se invoca al componente desde otro canal.
        if (fechaHora == null) {
            throw new DatosInvalidosException("Falta la fecha y hora de la franja");
        }
        if (fechaHora.isBefore(LocalDateTime.now())) {
            throw new DatosInvalidosException("No se puede abrir una franja en el pasado");
        }
        // Tope razonable de agenda. Sin el, una fecha absurda
        // (+999999-12-31) llegaba a PostgreSQL y salia 500 (timestamp out of range).
        if (fechaHora.isAfter(LocalDateTime.now().plusYears(2))) {
            throw new DatosInvalidosException(
                    "No se puede abrir una franja a más de dos años de hoy");
        }
        ModalidadTurno modalidadEfectiva = modalidad != null ? modalidad : ModalidadTurno.PRESENCIAL;
        String consultorioEfectivo = consultorio != null && !consultorio.isBlank()
                ? consultorio.trim() : null;
        if (modalidadEfectiva == ModalidadTurno.TELEMEDICINA && consultorioEfectivo != null) {
            throw new DatosInvalidosException("Un turno de telemedicina no lleva consultorio");
        }
        if (consultorioEfectivo != null && consultorioEfectivo.length() > 60) {
            throw new DatosInvalidosException("El consultorio admite hasta 60 caracteres");
        }
        Usuario profesional = usuarioAutenticado();
        // Una franja por horario (SCRUM-125). Se valida aca y no con una
        // restriccion unica en la base: las bases ya creadas pueden tener
        // duplicados y hbm2ddl update fallaria al agregarla.
        // ponytail: dos pedidos simultaneos aun pueden colarse; restriccion
        // unica parcial si alguna vez hace falta.
        // Se compara al minuto: 10:00:00 y 10:00:30 son la misma franja.
        LocalDateTime minuto = fechaHora.truncatedTo(ChronoUnit.MINUTES);
        boolean ocupada = turnoDAO.listarPorProfesional(profesional.getId(), fechaHora.toLocalDate())
                .stream()
                .anyMatch(t -> t.getEstado() != EstadoTurno.CANCELADO
                        && t.getFechaHora().truncatedTo(ChronoUnit.MINUTES).equals(minuto));
        if (ocupada) {
            throw new ConflictoDeNegocioException("El profesional ya tiene una franja abierta el "
                    + FECHA_HORA_PARA_PERSONAS.format(fechaHora));
        }
        Turno turno = new Turno(profesional, fechaHora, modalidadEfectiva, consultorioEfectivo);
        turnoDAO.guardar(turno);
        return turno;
    }

    /**
     * Retiene el turno a nombre del paciente autenticado durante 5 minutos.
     *
     * El paciente se resuelve del caller principal y no de un parametro: si
     * viniera del cuerpo de la peticion, cualquiera podria reservar a nombre de
     * otro.
     *
     * Un hold vigente por paciente (SCRUM-132): cada reserva pide una
     * autorizacion al legado de la obra social, y sin tope un paciente podia
     * retener la agenda entera. Un hold vencido que el barrido todavia no
     * libero no cuenta. Se verifica antes del evento, asi no se pide otra
     * autorizacion.
     */
    @RolesAllowed(ServicioDeUsuarios.ROL_PACIENTE)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Turno reservarTurno(Long turnoId) {
        if (turnoId == null) {
            throw new DatosInvalidosException("El id del turno es obligatorio");
        }
        Usuario paciente = usuarioAutenticado();

        Turno turno = turnoDAO.buscarParaActualizar(turnoId);
        if (turno == null) {
            throw new DatosInvalidosException("No existe el turno " + turnoId);
        }
        turno.verificarReservable();
        // La agenda todavia lista franjas DISPONIBLE ya pasadas; reservarlas no.
        if (turno.getFechaHora().isBefore(LocalDateTime.now())) {
            throw new ConflictoDeNegocioException("El turno ya pasó: no se puede reservar");
        }
        // ponytail: dos reservas simultaneas del mismo paciente todavia pueden
        // pasar las dos (el lock es del turno, no del paciente); tomar el lock
        // de la fila del paciente si alguna vez hace falta.
        boolean tieneOtroHold = turnoDAO.listarPorPaciente(paciente.getId()).stream()
                .anyMatch(t -> t.getEstado() == EstadoTurno.EN_HOLD && !holdVencido(t));
        if (tieneOtroHold) {
            throw new ConflictoDeNegocioException("Ya tenés otro turno reservado sin confirmar: "
                    + "confirmalo o cancelalo antes de reservar uno nuevo.");
        }

        turno.setPaciente(paciente);

        // PUNTO DE EXTENSION (reserva). Observadores previstos:
        //   COBERTURA (SCRUM-91, CoberturaEnLaReserva): consulta la cobertura y
        //   completa los campos de cobertura y copago del turno; si la obra
        //   social no responde, la reserva falla entera.
        // Va despues de asignar el paciente (la cobertura es suya) y antes de
        // retenerlo: si la cobertura rechaza, no queda ningun hold que liberar.
        eventoReserva.fire(new TurnoEnReserva(turno));

        turno.reservar();
        turnoDAO.actualizar(turno);
        // La respuesta lleva la version en el ETag: tiene que ser la nueva.
        turnoDAO.sincronizar();

        this.turnoEnCursoId = turnoId;
        expirador.programar(turnoId, turno.getInicioHold(), ExpiradorDeHolds.DURACION_HOLD_MS);

        return turno;
    }

    @RolesAllowed(ServicioDeUsuarios.ROL_PACIENTE)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Turno confirmarTurno(Long turnoId) {
        return confirmarTurno(turnoId, null);
    }

    /**
     * Confirma el hold y, si el turno tiene copago, lo cobra con el token del
     * medio de pago que viaja en el cuerpo del PUT (ver CobroAlConfirmar).
     *
     * El token no se persiste ni se mira aca: solo se adjunta al evento para que
     * el observador del cobro lo use durante esta misma transaccion. Un turno sin
     * copago (cobertura total o aun sin cotizar) se confirma sin token.
     */
    @RolesAllowed(ServicioDeUsuarios.ROL_PACIENTE)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Turno confirmarTurno(Long turnoId, String tokenMedioDePago) {
        return confirmarTurno(turnoId, tokenMedioDePago, null);
    }

    /**
     * versionesAceptadas viene del If-Match (SCRUM-141); null es "sin
     * precondicion". Ver verificarVersion.
     */
    @RolesAllowed(ServicioDeUsuarios.ROL_PACIENTE)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Turno confirmarTurno(Long turnoId, String tokenMedioDePago, Set<Long> versionesAceptadas) {
        if (turnoId == null) {
            throw new DatosInvalidosException("El id del turno es obligatorio");
        }
        Turno turno = turnoDAO.buscarParaActualizar(turnoId);
        if (turno == null) {
            throw new DatosInvalidosException("No existe el turno " + turnoId);
        }
        verificarQueElHoldEsDelCaller(turno);
        verificarVersion(turno, versionesAceptadas);
        turno.verificarConfirmable();
        // El temporizador de ExpiradorDeHolds no es persistente: tras un
        // reinicio un hold vencido sigue EN_HOLD hasta el proximo barrido
        // (hasta 60 s). Sin este chequeo se podia confirmar en ese hueco.
        if (holdVencido(turno)) {
            throw new ConflictoDeNegocioException("La reserva del turno venció: ya no se puede confirmar");
        }

        // PUNTO DE EXTENSION (confirmacion). Observadores, en este orden:
        //   1. COBRO_COPAGO (SCRUM-93): cobra el copago si el turno lo tiene
        //      (pagos.negocio.CobroAlConfirmar). Si la pasarela no responde o
        //      rechaza el cobro, la confirmacion entera falla.
        //   2. SALA_DE_VIDEO (SCRUM-95): crea la sala si es TELEMEDICINA
        //      (telemedicina.negocio.SalaAlConfirmar). Si el proveedor de video
        //      no responde, la confirmacion entera falla.
        //   3. RECLAMO: encola el reclamo a la obra social. Pendiente.
        // Se dispara antes de tocar el estado: si cualquiera falla, la
        // excepcion revierte la transaccion, el turno sigue EN_HOLD con su
        // temporizador vivo y el paciente puede reintentar mientras dure el
        // hold. La sala se crea aca y nunca en reservarTurno: un hold que vence
        // no tiene que dejar salas colgadas.
        eventoConfirmacion.fire(new TurnoEnConfirmacion(turno, tokenMedioDePago));

        turno.confirmar();
        expirador.cancelar(turnoId);
        Turno confirmado = turnoDAO.actualizar(turno);
        turnoDAO.sincronizar();
        publicarTurnoConfirmado(confirmado);
        return confirmado;
    }

    /**
     * Libera un hold o cancela un turno confirmado.
     *
     * Cancelar un CONFIRMADO deshace lo que dejo la confirmacion (SCRUM-124):
     * anula el reclamo, cancela la sala y reembolsa el copago, en ese orden
     * (PuntosDeExtension). El turno se marca CANCELADO antes de avisar, y
     * ServicioDePagos manda a la base todo lo escrito antes de llamar a la
     * pasarela (SCRUM-128): una falla al escribir el turno, el reclamo o la
     * sala sale antes del reembolso, revierte todo y no devuelve nada. Antes el
     * estado cambiaba despues del reembolso, y una falla al guardarlo dejaba el
     * dinero devuelto con el turno CONFIRMADO.
     *
     * Limite que queda: el commit en si todavia puede fallar despues del
     * reembolso (se corta la base, falla el commit en dos fases). El turno
     * vuelve a CONFIRMADO, pero el pago ya quedo REEMBOLSADO en su propia
     * transaccion: la base no miente sobre el dinero, y si el paciente
     * reintenta la cancelacion termina sin reembolsar dos veces.
     */
    @RolesAllowed(ServicioDeUsuarios.ROL_PACIENTE)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Turno cancelarTurno(Long turnoId) {
        return cancelarTurno(turnoId, null);
    }

    /** versionesAceptadas viene del If-Match (SCRUM-141); ver verificarVersion. */
    @RolesAllowed(ServicioDeUsuarios.ROL_PACIENTE)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Turno cancelarTurno(Long turnoId, Set<Long> versionesAceptadas) {
        if (turnoId == null) {
            throw new DatosInvalidosException("El id del turno es obligatorio");
        }
        Turno turno = turnoDAO.buscarParaActualizar(turnoId);
        if (turno == null) {
            throw new DatosInvalidosException("No existe el turno " + turnoId);
        }
        verificarQueElHoldEsDelCaller(turno);
        verificarVersion(turno, versionesAceptadas);

        boolean confirmado = turno.getEstado() == EstadoTurno.CONFIRMADO;
        turno.cancelar();

        if (confirmado) {
            // Deshace lo que dejo la confirmacion, con el turno ya CANCELADO
            // (ver el javadoc). Si algun paso falla, la cancelacion entera se
            // revierte y el turno sigue CONFIRMADO.
            eventoCancelacion.fire(new TurnoEnCancelacion(turno));
        }
        expirador.cancelar(turnoId);
        Turno cancelado = turnoDAO.actualizar(turno);
        turnoDAO.sincronizar();
        return cancelado;
    }

    // Expone el estado conversacional que mantiene esta instancia stateful:
    // que turno esta reteniendo esta conversacion en este momento.
    @PermitAll
    public Long getTurnoEnCursoId() {
        return turnoEnCursoId;
    }

    /**
     * Publica el evento de dominio TurnoConfirmado en el topico JMS.
     *
     * Va dentro de la misma transaccion JTA que confirmarTurno: el JMSContext
     * inyectado se enlista en esa transaccion, asi que si el metodo termina
     * haciendo rollback (o si publicar falla y eso hace abortar la
     * transaccion), el mensaje nunca sale. No hay forma de confirmar sin
     * publicar ni de publicar sin haber confirmado.
     *
     * Formato provisorio (MapMessage, no JSON) mientras se acuerda el contrato
     * final con quien implemente ServicioDeNotificaciones: turnoId, pacienteId
     * y profesionalId como long, fechaHora como String ISO-8601 (MapMessage no
     * admite LocalDateTime).
     *
     * ServicioDeTurnos no importa nada de ServicioDeNotificaciones: publica en
     * un topico por nombre JNDI, sin saber quien esta escuchando ni si hay
     * alguien escuchando.
     */
    private void publicarTurnoConfirmado(Turno turno) {
        try {
            MapMessage mensaje = jmsContext.createMapMessage();
            mensaje.setLong("turnoId", turno.getId());
            mensaje.setLong("pacienteId", turno.getPaciente().getId());
            mensaje.setLong("profesionalId", turno.getProfesional().getId());
            mensaje.setString("fechaHora", turno.getFechaHora().toString());
            jmsContext.createProducer().send(topicoTurnoConfirmado, mensaje);
        } catch (JMSException e) {
            throw new JMSRuntimeException(e.getMessage(), e.getErrorCode(), e);
        }
    }

    private static boolean holdVencido(Turno turno) {
        return turno.getInicioHold() != null && turno.getInicioHold()
                .plus(ExpiradorDeHolds.DURACION_HOLD_MS, ChronoUnit.MILLIS)
                .isBefore(LocalDateTime.now());
    }

    // Los mensajes de error llegan tal cual a la pantalla: fechas y estados se
    // escriben como los lee una persona, no en ISO-8601 ni con el nombre del enum.
    private static final DateTimeFormatter FECHA_HORA_PARA_PERSONAS =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private Usuario usuarioAutenticado() {
        String email = contexto.getCallerPrincipal().getName();
        Usuario usuario = servicioDeUsuarios.obtenerPorEmail(email);
        if (usuario == null) {
            throw new EJBAccessException("No se pudo resolver el usuario autenticado: " + email);
        }
        return usuario;
    }

    /**
     * Un paciente solo puede confirmar o cancelar el turno que el mismo retuvo.
     *
     * No se puede expresar con @RolesAllowed porque esa anotacion no ve los
     * argumentos del metodo: sabe que el caller es PACIENTE, no que este turno
     * sea suyo. Mismo criterio que usa ServicioDeHistoriaClinica.
     *
     * Va antes de mirar el estado: si no, un 409 "esta CONFIRMADO" le contaba
     * a otro paciente en que estado esta un turno ajeno. Un turno sin paciente
     * (libre, o un hold que ya vencio) no es de nadie: pasa, y el chequeo de
     * estado que sigue responde 409, que es lo que HoldPage muestra como
     * "reserva vencida".
     */
    /**
     * Precondicion del If-Match (SCRUM-141). Se evalua con el lock de la fila
     * ya tomado (buscarParaActualizar): nadie puede cambiar el turno entre la
     * comparacion y el cambio. Si se comparara en el recurso, antes de llamar
     * al servicio, quedaba una ventana para que otro pedido lo cambiara en el
     * medio.
     *
     * Va despues de verificar que el turno es del caller, por lo mismo que el
     * chequeo de estado: un 412 le contaria a otro paciente que un turno ajeno
     * cambio.
     */
    private static void verificarVersion(Turno turno, Set<Long> versionesAceptadas) {
        if (versionesAceptadas != null && !versionesAceptadas.contains(turno.getVersion())) {
            throw new VersionDesactualizadaException(
                    "El turno cambió desde que lo consultaste: volvé a cargarlo antes de seguir.");
        }
    }

    private static boolean esElUsuario(Usuario usuario, Usuario caller) {
        return usuario != null && caller.getId().equals(usuario.getId());
    }

    private void verificarQueElHoldEsDelCaller(Turno turno) {
        if (turno.getPaciente() == null
                || contexto.isCallerInRole(ServicioDeUsuarios.ROL_ADMINISTRADOR)) {
            return;
        }
        Usuario caller = usuarioAutenticado();
        if (!caller.getId().equals(turno.getPaciente().getId())) {
            throw new EJBAccessException("El turno fue reservado por otro paciente.");
        }
    }
}
