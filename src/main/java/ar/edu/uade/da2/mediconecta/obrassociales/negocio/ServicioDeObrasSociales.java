package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.logging.Logger;

import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AfiliacionDAO;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AfiliacionDePaciente;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AutorizacionDAO;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AutorizacionDePrestacion;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJBAccessException;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;

/**
 * Patrón Adapter, lado de adentro: el resto del sistema pregunta por la
 * cobertura de un paciente en términos de dominio (pacienteId, Prestacion) y
 * recibe una Cobertura. Cómo se identifica ese paciente ante la obra social y
 * cómo se habla con ella queda encerrado en este componente.
 *
 * Stateless porque cada consulta es autocontenida.
 *
 * @PermitAll de clase por la misma razón que ServicioDeUsuarios: WildFly
 * deniega por defecto los métodos sin anotación en cuanto el bean tiene alguna.
 * Quién puede reservar o autorizar lo decide la fachada que invoca a este
 * componente (ServicioDeTurnos), que es la que conoce el caso de uso.
 */
@PermitAll
@Stateless
public class ServicioDeObrasSociales implements ServicioDeObrasSocialesLocal {

    private static final Logger LOGGER = Logger.getLogger(ServicioDeObrasSociales.class.getName());

    private static final String ROL_PACIENTE = "PACIENTE";

    private final SistemaDeObraSocial obraSocial;

    private final AfiliacionDAO afiliacionDAO;

    private final AutorizacionDAO autorizacionDAO;

    // Dependencia hacia otro componente, siempre a través de su fachada.
    private final ServicioDeUsuariosLocal servicioDeUsuarios;

    // Para completar la cobertura de un turno que quedo pendiente (revalidarCobertura).
    private final ServicioDeTurnosLocal servicioDeTurnos;

    // Identifica al paciente autenticado en obtenerMiAfiliacion.
    @Resource
    private SessionContext contexto;

    @Inject
    public ServicioDeObrasSociales(SistemaDeObraSocial obraSocial, AfiliacionDAO afiliacionDAO,
            AutorizacionDAO autorizacionDAO, ServicioDeUsuariosLocal servicioDeUsuarios,
            ServicioDeTurnosLocal servicioDeTurnos) {
        this(obraSocial, afiliacionDAO, autorizacionDAO, servicioDeUsuarios, servicioDeTurnos, null);
    }

    // Para las pruebas: un contexto de llamada propio.
    ServicioDeObrasSociales(SistemaDeObraSocial obraSocial, AfiliacionDAO afiliacionDAO,
            AutorizacionDAO autorizacionDAO, ServicioDeUsuariosLocal servicioDeUsuarios,
            ServicioDeTurnosLocal servicioDeTurnos, SessionContext contexto) {
        this.obraSocial = obraSocial;
        this.afiliacionDAO = afiliacionDAO;
        this.autorizacionDAO = autorizacionDAO;
        this.servicioDeUsuarios = servicioDeUsuarios;
        this.servicioDeTurnos = servicioDeTurnos;
        this.contexto = contexto;
    }

    // Las pruebas de turnos lo crean asi e inyectan sus dobles por reflexion.
    public ServicioDeObrasSociales() {
        this(null, null, null, null, null, null);
    }

    /**
     * Consulta la cobertura sin comprometer nada: no pide autorización ni
     * persiste. NOT_SUPPORTED porque es una llamada remota que puede tardar
     * hasta el timeout, y no hay nada que proteger con una transacción.
     */
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public Cobertura validarCobertura(Long pacienteId, Prestacion prestacion) {
        AfiliacionDePaciente afiliacion = afiliacionDe(pacienteId, prestacion);
        return obraSocial.consultar(afiliacion.getDni(), afiliacion.getNumeroAfiliado(), prestacion);
    }

    /**
     * Pide la autorización y, si la obra social la otorga, la guarda con su
     * número y fecha para facturación.
     *
     * Participa de la transacción de quien lo invoque: si la reserva del turno
     * falla después, la autorización guardada se deshace con ella. La llamada al
     * legado no es transaccional, pero los timeouts acotan cuánto puede retener
     * la transacción.
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Cobertura autorizarPrestacion(Long pacienteId, Prestacion prestacion) {
        AfiliacionDePaciente afiliacion = afiliacionDe(pacienteId, prestacion);
        Cobertura cobertura = obraSocial.autorizar(
                afiliacion.getDni(), afiliacion.getNumeroAfiliado(), prestacion);

        if (cobertura.autorizada()) {
            // Una autorización sin número no sirve para facturar: se trata como
            // una respuesta inutilizable del legado, no como un éxito.
            if (cobertura.numeroAutorizacion() == null || cobertura.numeroAutorizacion().isBlank()) {
                throw new ObraSocialNoDisponibleException(
                        "La obra social autorizó la prestación pero no informó número de autorización.");
            }
            autorizacionDAO.guardar(new AutorizacionDePrestacion(pacienteId, prestacion.name(),
                    cobertura.numeroAutorizacion(), LocalDateTime.now(),
                    cobertura.porcentaje(), cobertura.copago()));
            LOGGER.info("Autorización " + cobertura.numeroAutorizacion() + " registrada para el paciente "
                    + pacienteId + " (" + prestacion + ").");
        }
        return cobertura;
    }

    /**
     * Presenta ante la obra social una prestación ya autorizada, para que
     * facturación pueda cobrarle su parte. NOT_SUPPORTED por el mismo motivo
     * que validarCobertura: es una llamada remota que no tiene por qué
     * arrastrar la transacción de quien la invoca (ServicioDeFacturacion), y
     * su propia excepción de negocio no puede arriesgarse a hacer rollback de
     * una transacción que no es suya.
     */
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public ResultadoPresentacion presentarReclamo(Long pacienteId, String numeroAutorizacion) {
        AfiliacionDePaciente afiliacion = afiliacionDelPaciente(pacienteId);
        return obraSocial.presentar(afiliacion.getDni(), afiliacion.getNumeroAfiliado(), numeroAutorizacion);
    }

    /**
     * Resuelve la afiliación del paciente sin exigir una Prestación: a
     * diferencia de afiliacionDe, presentarReclamo ya recibe el número de
     * autorización y no necesita volver a consultar el plan.
     */
    private AfiliacionDePaciente afiliacionDelPaciente(Long pacienteId) {
        validarPaciente(pacienteId);
        AfiliacionDePaciente afiliacion = afiliacionDAO.buscarPorPaciente(pacienteId);
        if (afiliacion == null) {
            throw new DatosInvalidosException(
                    "El paciente " + pacienteId + " no tiene una obra social registrada.");
        }
        return afiliacion;
    }

    /**
     * Lo que pide la reserva de un turno: la cobertura del paciente con la
     * autorización ya pedida, o, si no tiene obra social registrada, la
     * cobertura de un particular (nada cubierto, copago igual al arancel).
     *
     * Participa de la transaccion de la reserva. Si el legado no responde
     * (SCRUM-146, fallback) la reserva NO falla: se devuelve una cobertura
     * pendiente de validacion con el copago provisorio igual al arancel, y el
     * proceso RevalidadorDeCoberturas la completa cuando el legado vuelve. La
     * excepcion se atrapa aca, antes de cruzar el limite del EJB, para que no
     * marque la transaccion de la reserva para rollback; no se guarda ninguna
     * autorizacion (autorizarPrestacion falla antes de persistir).
     *
     * Solo la caida del legado degrada: un dato invalido o un rechazo sigue
     * siendo un error de quien pide.
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Cobertura cotizarReserva(Long pacienteId, Prestacion prestacion) {
        if (prestacion == null) {
            throw new DatosInvalidosException("La prestación es obligatoria.");
        }
        validarPaciente(pacienteId);
        if (afiliacionDAO.buscarPorPaciente(pacienteId) == null) {
            return new Cobertura(false, 0, prestacion.getArancel(), null,
                    "El paciente no tiene obra social registrada: se reserva como particular.");
        }
        try {
            return autorizarPrestacion(pacienteId, prestacion);
        } catch (ObraSocialNoDisponibleException e) {
            LOGGER.warning(() -> "Obra social no disponible al reservar (" + e.getMessage()
                    + "): el paciente " + pacienteId + " reserva con la cobertura pendiente de validacion.");
            return Cobertura.pendiente(prestacion.getArancel());
        }
    }

    /**
     * Revalida la cobertura de un turno que quedo pendiente y, si el legado
     * responde, le completa copago, porcentaje y autorizacion (SCRUM-146).
     *
     * Lo llaman el proceso de segundo plano RevalidadorDeCoberturas y la
     * confirmacion del turno (CoberturaAlConfirmar), que no cobra un copago
     * provisorio. Si el legado sigue caido lanza ObraSocialNoDisponibleException
     * (con rollback): no se guarda nada y el turno sigue pendiente.
     *
     * @return true si el turno se actualizo; false si ya no estaba pendiente
     *         (vencio el hold, lo cancelaron o lo resolvio otro proceso).
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public boolean revalidarCobertura(Long turnoId, Long pacienteId, Prestacion prestacion) {
        Cobertura cobertura = autorizarPrestacion(pacienteId, prestacion);
        boolean aplicada = servicioDeTurnos.aplicarCoberturaRevalidada(turnoId, cobertura.autorizada(),
                BigDecimal.valueOf(cobertura.porcentaje()), cobertura.copago(),
                cobertura.numeroAutorizacion());
        if (aplicada) {
            LOGGER.info("Cobertura del turno " + turnoId + " revalidada: copago " + cobertura.copago()
                    + (cobertura.autorizada() ? ", autorizacion " + cobertura.numeroAutorizacion() : "") + ".");
        }
        return aplicada;
    }

    /**
     * Registra o corrige con qué DNI y número de afiliado conoce la obra social
     * al paciente.
     */
    @RolesAllowed("ADMINISTRADOR")
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public AfiliacionDePaciente registrarAfiliacion(Long pacienteId, String dni, String numeroAfiliado) {
        validarPaciente(pacienteId);
        if (dni == null || dni.isBlank() || numeroAfiliado == null || numeroAfiliado.isBlank()) {
            throw new DatosInvalidosException("El DNI y el número de afiliado son obligatorios.");
        }

        AfiliacionDePaciente afiliacion = afiliacionDAO.buscarPorPaciente(pacienteId);
        if (afiliacion == null) {
            afiliacion = new AfiliacionDePaciente(pacienteId, dni.trim(), numeroAfiliado.trim());
            afiliacionDAO.guardar(afiliacion);
        } else {
            afiliacion.setDni(dni.trim());
            afiliacion.setNumeroAfiliado(numeroAfiliado.trim());
        }
        return afiliacion;
    }

    /**
     * La afiliación del paciente autenticado, o null si no tiene obra social
     * registrada. El paciente sale del caller, nunca de un parámetro: si
     * viniera del pedido, cualquiera podría ver la afiliación de otro.
     */
    @RolesAllowed(ROL_PACIENTE)
    @TransactionAttribute(TransactionAttributeType.SUPPORTS)
    public AfiliacionDePaciente obtenerMiAfiliacion() {
        String email = contexto.getCallerPrincipal().getName();
        Usuario paciente = servicioDeUsuarios.obtenerPorEmail(email);
        if (paciente == null) {
            throw new EJBAccessException("No se pudo resolver el usuario autenticado.");
        }
        return afiliacionDAO.buscarPorPaciente(paciente.getId());
    }

    private AfiliacionDePaciente afiliacionDe(Long pacienteId, Prestacion prestacion) {
        if (prestacion == null) {
            throw new DatosInvalidosException("La prestación es obligatoria.");
        }
        validarPaciente(pacienteId);
        AfiliacionDePaciente afiliacion = afiliacionDAO.buscarPorPaciente(pacienteId);
        if (afiliacion == null) {
            throw new DatosInvalidosException(
                    "El paciente " + pacienteId + " no tiene una obra social registrada.");
        }
        return afiliacion;
    }

    private void validarPaciente(Long pacienteId) {
        if (pacienteId == null) {
            throw new DatosInvalidosException("El id del paciente es obligatorio.");
        }
        Usuario paciente = servicioDeUsuarios.obtenerUsuario(pacienteId);
        if (paciente == null) {
            throw new DatosInvalidosException("No existe un usuario con id " + pacienteId + ".");
        }
        if (!ROL_PACIENTE.equals(paciente.getRol())) {
            throw new DatosInvalidosException(
                    "El usuario " + pacienteId + " no tiene rol " + ROL_PACIENTE + ".");
        }
    }
}
