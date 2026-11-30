package ar.edu.uade.da2.mediconecta.pagos.negocio;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.logging.Logger;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.pagos.datos.EstadoPago;
import ar.edu.uade.da2.mediconecta.pagos.datos.Pago;
import ar.edu.uade.da2.mediconecta.pagos.datos.PagoDAO;
import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuarios;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJBAccessException;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

/**
 * Patrón Facade: única puerta de entrada al componente de pagos.
 *
 * Es stateless porque cada operación es autocontenida: no hay conversación con el
 * cliente que haya que recordar entre llamadas. El estado del cobro es durable en
 * la fila de Pago, no conversacional en el bean.
 *
 * La integración externa (llamada REST a la pasarela) no vive acá sino detrás del
 * Adapter PasarelaDePagoAdapter: la fachada orquesta y persiste, pero no conoce el
 * formato del proveedor.
 */
@Stateless
@RolesAllowed({ ServicioDeUsuarios.ROL_PACIENTE, ServicioDeUsuarios.ROL_ADMINISTRADOR })
public class ServicioDePagos implements ServicioDePagosLocal {

    private static final Logger LOGGER = Logger.getLogger(ServicioDePagos.class.getName());

    private static final int MAX_MONEDA = 3;

    // Un token real de la pasarela mide decenas de caracteres. Sin tope, uno de
    // 200 KB se aceptaba y se mandaba a cobrar.
    private static final int MAX_TOKEN = 255;

    private final PagoDAO pagoDAO;

    private final PasarelaDePagoAdapter pasarela;

    // Identifica al usuario autenticado. @RolesAllowed no alcanza para las reglas
    // que dependen de *cual* pago o turno se esta operando.
    @Resource
    private SessionContext contexto;

    // Dependencias hacia otros componentes, siempre a traves de su fachada:
    // ServicioDeUsuarios resuelve al caller; ServicioDeTurnos dice de quien es el
    // turno. Nunca se consultan sus tablas directamente desde aca.
    private final ServicioDeUsuariosLocal servicioDeUsuarios;

    private final ServicioDeTurnosLocal servicioDeTurnos;

    // Aviso transaccional de que salio dinero: si la transaccion que cobro no
    // se confirma, CompensacionDeCobro lo devuelve (ver cobrar).
    private final Event<CobroAprobado> cobroAprobado;

    @Inject
    public ServicioDePagos(PagoDAO pagoDAO, PasarelaDePagoAdapter pasarela,
            ServicioDeUsuariosLocal servicioDeUsuarios, ServicioDeTurnosLocal servicioDeTurnos,
            Event<CobroAprobado> cobroAprobado) {
        this(pagoDAO, pasarela, servicioDeUsuarios, servicioDeTurnos, cobroAprobado, null);
    }

    // Para las pruebas: el contexto de llamada que el contenedor inyecta con @Resource.
    ServicioDePagos(PagoDAO pagoDAO, PasarelaDePagoAdapter pasarela,
            ServicioDeUsuariosLocal servicioDeUsuarios, ServicioDeTurnosLocal servicioDeTurnos,
            Event<CobroAprobado> cobroAprobado, SessionContext contexto) {
        this.pagoDAO = pagoDAO;
        this.pasarela = pasarela;
        this.servicioDeUsuarios = servicioDeUsuarios;
        this.servicioDeTurnos = servicioDeTurnos;
        this.cobroAprobado = cobroAprobado;
        this.contexto = contexto;
    }

    @PostConstruct
    public void inicializar() {
        LOGGER.info("ServicioDePagos: instancia creada por el contenedor.");
    }

    @PreDestroy
    public void liberar() {
        LOGGER.info("ServicioDePagos: instancia destruida por el contenedor.");
    }

    @Override
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Pago cobrar(CobroDTO datos) {
        validarCobro(datos);
        // Solo se puede cobrar un turno propio: el paciente tiene que ser quien lo
        // reservo. Sin esto, con el rol PACIENTE bastaba para pagar un turno ajeno.
        verificarQueElTurnoEsDelCaller(datos.getTurnoId());
        rechazarSiHayUnCobroIncierto(datos.getTurnoId());

        // Se registra el intento en su propia transaccion (REQUIRES_NEW) antes de
        // llamar a la pasarela: si esa llamada falla y hace rollback del cobro, el
        // rastro del pago (en estado PENDIENTE) igual sobrevive. Con la transaccion
        // unica del metodo, el rollback tambien se lo llevaria.
        Pago pago = new Pago(datos.getTurnoId(), datos.getMonto(),
                datos.getMoneda().trim().toUpperCase());
        pagoDAO.guardarEnNuevaTransaccion(pago);

        ResultadoPasarela resultado;
        try {
            resultado = pasarela.cobrar(pago.getMonto(), pago.getMoneda(), datos.getTokenMedioDePago());
        } catch (CobroInciertoException e) {
            // El pedido salio y no hubo respuesta: la pasarela pudo haber cobrado
            // y no hay id para reembolsar. Queda INCIERTO, en su propia
            // transaccion, para que un administrador lo concilie; el 502 sigue.
            // El log va primero: tiene los datos para conciliar aunque falle la base.
            LOGGER.warning(() -> "Cobro incierto: la pasarela no respondio al pago " + pago.getId()
                    + " del turno " + pago.getTurnoId() + " (" + pago.getMonto() + " " + pago.getMoneda()
                    + "). Queda INCIERTO: conciliar con la pasarela antes de reembolsar o reintentar.");
            pago.setEstado(EstadoPago.INCIERTO);
            pagoDAO.actualizarEnNuevaTransaccion(pago);
            throw e;
        }

        pago.setEstado(resultado.getEstado());
        pago.setIdTransaccionExterna(resultado.getIdTransaccionExterna());
        // Un rechazo es un resultado conocido, pero CobroAlConfirmar lo
        // convierte en 409 y la confirmacion se revierte: con actualizar() el
        // intento quedaba PENDIENTE para siempre. Se guarda aparte. Si la
        // pasarela no estaba disponible (excepcion arriba), el intento queda
        // PENDIENTE; si el pedido salio y no hubo respuesta, INCIERTO.
        if (resultado.getEstado() == EstadoPago.RECHAZADO) {
            return pagoDAO.actualizarEnNuevaTransaccion(pago);
        }
        // Desde aca el dinero ya salio y esta actualizacion depende de que la
        // transaccion se confirme. Si falla un paso posterior (la sala, el
        // topico) o el commit, el rollback la deshace pero no a la pasarela:
        // CompensacionDeCobro observa este evento AFTER_FAILURE y reembolsa.
        if (resultado.getEstado() == EstadoPago.APROBADO) {
            cobroAprobado.fire(new CobroAprobado(pago.getId(), pago.getTurnoId(),
                    pago.getIdTransaccionExterna()));
        }
        return pagoDAO.actualizar(pago);
    }

    @Override
    @RolesAllowed({ ServicioDeUsuarios.ROL_PACIENTE, ServicioDeUsuarios.ROL_PROFESIONAL,
            ServicioDeUsuarios.ROL_ADMINISTRADOR })
    public Pago consultarPago(Long pagoId) {
        if (pagoId == null) {
            throw new DatosInvalidosException("El id del pago es obligatorio.");
        }
        Pago pago = pagoDAO.buscarPorId(pagoId);
        if (pago == null) {
            // Un no-administrador recibe el mismo 403 que con un pago ajeno
            // (SCRUM-127): un 404 aca le dejaba enumerar los ids ocupados. El
            // administrador ve todos los pagos, asi que recibe null (404).
            if (!contexto.isCallerInRole(ServicioDeUsuarios.ROL_ADMINISTRADOR)) {
                throw new EJBAccessException("No tiene acceso a ese pago.");
            }
            return null;
        }
        // Un paciente solo puede ver el pago de un turno suyo.
        verificarQueElTurnoEsDelCaller(pago.getTurnoId());
        return pago;
    }

    @Override
    @RolesAllowed({ ServicioDeUsuarios.ROL_PACIENTE, ServicioDeUsuarios.ROL_PROFESIONAL,
            ServicioDeUsuarios.ROL_ADMINISTRADOR })
    public List<Pago> listarPorTurno(Long turnoId) {
        if (turnoId == null) {
            throw new DatosInvalidosException("El id del turno es obligatorio.");
        }
        verificarQueElTurnoEsDelCaller(turnoId);
        return pagoDAO.listarPorTurno(turnoId);
    }

    /**
     * Reembolso suelto, del administrador (PUT /api/pagos/{id}/reembolso).
     *
     * Acepta un pago APROBADO o COMPENSACION_PENDIENTE (un cobro huérfano cuyo
     * reembolso automático falló, ver CompensacionDeCobro). Un copago APROBADO
     * de un turno que sigue CONFIRMADO se rechaza con 409 (SCRUM-132): antes se
     * devolvía y el turno quedaba confirmado, con su reclamo ENVIADO a la obra
     * social, sin pago. Para devolverlo se cancela el turno, y la cancelación
     * lo reembolsa. Si la pasarela no confirma el reembolso, 409 y el pago no
     * cambia.
     */
    @Override
    @RolesAllowed(ServicioDeUsuarios.ROL_ADMINISTRADOR)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Pago reembolsar(Long pagoId) {
        Pago pago = consultarPago(pagoId);
        if (pago == null) {
            throw new DatosInvalidosException("No existe un pago con id " + pagoId + ".");
        }
        if (pago.getEstado() != EstadoPago.APROBADO
                && pago.getEstado() != EstadoPago.COMPENSACION_PENDIENTE) {
            throw new ConflictoDeNegocioException(
                    "Solo se puede reembolsar un pago APROBADO o COMPENSACION_PENDIENTE; el pago "
                            + pagoId + " está en estado " + pago.getEstado() + ".");
        }
        if (pago.getEstado() == EstadoPago.APROBADO) {
            Turno turno = servicioDeTurnos.obtenerTurno(pago.getTurnoId());
            if (turno != null && turno.getEstado() == EstadoTurno.CONFIRMADO) {
                throw new ConflictoDeNegocioException("El turno " + pago.getTurnoId()
                        + " sigue confirmado: para devolver su copago hay que cancelar el turno,"
                        + " y la cancelación lo reembolsa.");
            }
        }

        ResultadoPasarela resultado = pasarela.reembolsar(pago.getIdTransaccionExterna());
        if (resultado.getEstado() != EstadoPago.REEMBOLSADO) {
            throw new ConflictoDeNegocioException("La pasarela no confirmó el reembolso del pago "
                    + pagoId + " (estado " + resultado.getEstado() + ").");
        }
        pago.setEstado(EstadoPago.REEMBOLSADO);
        return pagoDAO.actualizar(pago);
    }

    /**
     * Devuelve el copago cobrado de un turno que el paciente cancela (SCRUM-124).
     * Solo lo llama ReembolsoAlCancelar, dentro de la transaccion de
     * cancelarTurno: no hay endpoint REST, asi que el reembolso suelto sigue
     * siendo solo del ADMINISTRADOR. Hereda el @RolesAllowed de la clase.
     *
     * Pasarela caida: PasarelaNoDisponibleException (rollback=true, 502).
     * Pasarela que no confirma el reembolso: ConflictoDeNegocioException (409).
     * En ambos casos la cancelacion entera se revierte. Sin pago APROBADO
     * (copago 0 o sin cotizar) no hay nada que devolver.
     *
     * La llamada a la pasarela es lo unico que el rollback no deshace (SCRUM-128):
     * antes se manda a la base todo lo que la cancelacion ya escribio (el turno
     * CANCELADO, el reclamo, la sala), asi un error de base sale antes de
     * devolver el dinero. Y cada reembolso confirmado se guarda en su propia
     * transaccion: si despues falla el commit, el pago no vuelve a figurar
     * APROBADO con el dinero ya devuelto, y reintentar la cancelacion no lo
     * reembolsa dos veces. Ver ServicioDeTurnos.cancelarTurno.
     */
    @Override
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public void reembolsarCopagoDelTurno(Long turnoId) {
        verificarQueElTurnoEsDelCaller(turnoId);
        List<Pago> aprobados = pagoDAO.listarPorTurno(turnoId).stream()
                .filter(pago -> pago.getEstado() == EstadoPago.APROBADO)
                .toList();
        if (aprobados.isEmpty()) {
            return;
        }
        pagoDAO.sincronizar();
        for (Pago pago : aprobados) {
            ResultadoPasarela resultado = pasarela.reembolsar(pago.getIdTransaccionExterna());
            if (resultado.getEstado() != EstadoPago.REEMBOLSADO) {
                throw new ConflictoDeNegocioException("La pasarela no confirmo el reembolso del pago "
                        + pago.getId() + " (estado " + resultado.getEstado() + ").");
            }
            pago.setEstado(resultado.getEstado());
            pagoDAO.actualizarEnNuevaTransaccion(pago);
        }
    }

    /**
     * DEF-23: un cobro INCIERTO pudo haber salido. El 502 revierte la
     * confirmacion y su Idempotency-Key, pero el pago INCIERTO se guardo en su
     * propia transaccion y sigue ahi: con el, un reintento (con la misma clave
     * o con otra) no vuelve a llamar a la pasarela hasta que un administrador
     * lo concilie. Un pago PENDIENTE (pasarela caida) o RECHAZADO no cobro.
     * Solo cuentan los pagos de la reserva actual (desde el inicio del hold): el
     * pago no guarda el paciente, y un INCIERTO de una reserva anterior que ya
     * vencio no puede bloquear para siempre al siguiente paciente del turno.
     */
    private void rechazarSiHayUnCobroIncierto(Long turnoId) {
        Turno turno = servicioDeTurnos.obtenerTurno(turnoId);
        LocalDateTime inicioDeLaReserva = turno == null ? null : turno.getInicioHold();
        boolean hayIncierto = pagoDAO.listarPorTurno(turnoId).stream()
                .anyMatch(pago -> pago.getEstado() == EstadoPago.INCIERTO
                        && (inicioDeLaReserva == null || pago.getFecha() == null
                                || !pago.getFecha().isBefore(inicioDeLaReserva)));
        if (hayIncierto) {
            throw new ConflictoDeNegocioException("El turno " + turnoId
                    + " tiene un pago anterior en estado INCIERTO: la pasarela no respondio y"
                    + " puede haberse cobrado. Un administrador tiene que conciliarlo antes de"
                    + " volver a confirmar el turno.");
        }
    }

    private void validarCobro(CobroDTO datos) {
        if (datos == null) {
            throw new DatosInvalidosException("Los datos del cobro son obligatorios.");
        }
        if (datos.getTurnoId() == null) {
            throw new DatosInvalidosException("El id del turno es obligatorio.");
        }
        if (datos.getMonto() == null || datos.getMonto().compareTo(BigDecimal.ZERO) <= 0) {
            throw new DatosInvalidosException("El monto debe ser mayor a cero.");
        }
        if (datos.getMoneda() == null || datos.getMoneda().isBlank()) {
            throw new DatosInvalidosException("La moneda es obligatoria (por ejemplo ARS).");
        }
        if (datos.getMoneda().trim().length() != MAX_MONEDA) {
            throw new DatosInvalidosException(
                    "La moneda debe ser un código ISO de 3 letras (por ejemplo ARS, USD).");
        }
        if (datos.getTokenMedioDePago() == null || datos.getTokenMedioDePago().isBlank()) {
            throw new DatosInvalidosException("El token del medio de pago es obligatorio.");
        }
        if (datos.getTokenMedioDePago().length() > MAX_TOKEN) {
            throw new DatosInvalidosException(
                    "El token del medio de pago admite hasta " + MAX_TOKEN + " caracteres.");
        }
    }

    private Usuario usuarioAutenticado() {
        String email = contexto.getCallerPrincipal().getName();
        Usuario usuario = servicioDeUsuarios.obtenerPorEmail(email);
        if (usuario == null) {
            throw new EJBAccessException("No se pudo resolver el usuario autenticado: " + email);
        }
        return usuario;
    }

    /**
     * Autorizacion que depende del dato, no del rol.
     *
     * Un administrador opera sobre cualquier pago. Para el resto, el turno tiene
     * que ser suyo: el paciente que lo reservo o el profesional que lo atiende.
     *
     * No se puede expresar con @RolesAllowed porque esa anotacion no ve los
     * argumentos del metodo: sabe que el caller es PACIENTE, no que este turno sea
     * suyo. Se resuelve el turno a traves de la fachada de ServicioDeTurnos, no
     * consultando su tabla. Mismo criterio que ServicioDeTurnos e
     * ServicioDeHistoriaClinica.
     */
    private void verificarQueElTurnoEsDelCaller(Long turnoId) {
        if (contexto.isCallerInRole(ServicioDeUsuarios.ROL_ADMINISTRADOR)) {
            return;
        }
        Turno turno = servicioDeTurnos.obtenerTurno(turnoId);
        if (turno == null) {
            // Mismo rechazo que un turno ajeno (SCRUM-127): un 400 distinto
            // dejaba saber que turnos existen.
            throw new EJBAccessException("No tiene acceso a ese turno.");
        }
        Usuario caller = usuarioAutenticado();
        boolean esElPaciente = turno.getPaciente() != null
                && caller.getId().equals(turno.getPaciente().getId());
        boolean esElProfesional = turno.getProfesional() != null
                && caller.getId().equals(turno.getProfesional().getId());
        if (!esElPaciente && !esElProfesional) {
            throw new EJBAccessException(
                    "El turno " + turnoId + " pertenece a otro paciente.");
        }
    }
}
