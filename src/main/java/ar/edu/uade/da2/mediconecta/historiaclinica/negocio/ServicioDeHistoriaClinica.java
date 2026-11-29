package ar.edu.uade.da2.mediconecta.historiaclinica.negocio;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.EntradaClinica;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.EntradaClinicaDAO;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.HistoriaClinica;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.HistoriaClinicaDAO;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.TipoEntrada;

import java.util.List;
import java.util.logging.Logger;

import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJBAccessException;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;

/**
 * Patrón Facade: única puerta de entrada al componente de historia clínica.
 *
 * Es stateless porque cada operación es autocontenida — no hay conversación con
 * el cliente que haya que recordar entre llamadas. El componente que sí va a ser
 * stateful es ServicioDeTurnos, que mantiene el hold del turno mientras el
 * paciente confirma.
 */
@Stateless
public class ServicioDeHistoriaClinica implements ServicioDeHistoriaClinicaLocal {

    private static final Logger LOGGER =
            Logger.getLogger(ServicioDeHistoriaClinica.class.getName());

    private static final String ROL_PACIENTE = "PACIENTE";
    private static final String ROL_PROFESIONAL = "PROFESIONAL";
    private static final String ROL_ADMINISTRADOR = "ADMINISTRADOR";

    private final HistoriaClinicaDAO historiaDAO;

    private final EntradaClinicaDAO entradaDAO;

    private final EntradaClinicaFactory factory;

    // Dependencia hacia otro componente, siempre a través de su fachada:
    // nunca se consulta la tabla de usuarios directamente desde acá.
    private final ServicioDeUsuariosLocal servicioDeUsuarios;

    // Identifica al usuario autenticado. @RolesAllowed no alcanza para las
    // reglas que dependen de *cual* historia se esta pidiendo.
    @Resource
    private SessionContext contexto;

    @Inject
    public ServicioDeHistoriaClinica(HistoriaClinicaDAO historiaDAO, EntradaClinicaDAO entradaDAO,
                                     EntradaClinicaFactory factory, ServicioDeUsuariosLocal servicioDeUsuarios) {
        this(historiaDAO, entradaDAO, factory, servicioDeUsuarios, null);
    }

    // Para las pruebas: un contexto de llamada propio.
    ServicioDeHistoriaClinica(HistoriaClinicaDAO historiaDAO, EntradaClinicaDAO entradaDAO,
                              EntradaClinicaFactory factory, ServicioDeUsuariosLocal servicioDeUsuarios,
                              SessionContext contexto) {
        this.historiaDAO = historiaDAO;
        this.entradaDAO = entradaDAO;
        this.factory = factory;
        this.servicioDeUsuarios = servicioDeUsuarios;
        this.contexto = contexto;
    }

    @PostConstruct
    public void inicializar() {
        LOGGER.info("ServicioDeHistoriaClinica: instancia creada por el contenedor.");
    }

    @PreDestroy
    public void liberar() {
        LOGGER.info("ServicioDeHistoriaClinica: instancia destruida por el contenedor.");
    }

    @Override
    @RolesAllowed("PROFESIONAL")
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public HistoriaClinica crearHistoria(Long pacienteId) {
        validarPaciente(pacienteId);

        if (historiaDAO.buscarPorPaciente(pacienteId) != null) {
            throw new ConflictoDeNegocioException(
                    "El paciente " + pacienteId + " ya tiene una historia clínica abierta.");
        }

        HistoriaClinica historia = new HistoriaClinica(pacienteId);
        historiaDAO.guardar(historia);
        return historia;
    }

    @Override
    @RolesAllowed({"PROFESIONAL", "PACIENTE", "ADMINISTRADOR"})
    public HistoriaClinica obtenerHistoriaDePaciente(Long pacienteId) {
        if (pacienteId == null) {
            throw new DatosInvalidosException("El id del paciente es obligatorio.");
        }
        verificarQuePuedeLeerLaHistoria(pacienteId);
        return historiaDAO.buscarPorPaciente(pacienteId);
    }

    @Override
    @RolesAllowed("PROFESIONAL")
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public EntradaClinica agregarEntrada(Long pacienteId, NuevaEntradaDTO datos) {
        if (datos == null) {
            throw new DatosInvalidosException("Los datos de la entrada son obligatorios.");
        }
        validarPaciente(pacienteId);
        Long autorId = profesionalAutenticado();

        HistoriaClinica historia = obtenerOCrearHistoria(pacienteId);

        EntradaClinica entrada = factory.crear(datos, historia, autorId);
        entradaDAO.guardar(entrada);
        historia.agregarEntrada(entrada);
        return entrada;
    }

    /**
     * Flujo crítico de varios pasos con transacción declarativa.
     *
     * Los pasos —abrir la historia si hace falta, persistir el diagnóstico y
     * persistir cada receta— ocurren dentro de la misma transacción que demarca
     * el contenedor. Si el factory rechaza la tercera receta, el rollback deshace
     * también el diagnóstico y las dos recetas anteriores: la historia nunca
     * queda con una consulta a medio registrar.
     */
    @Override
    @RolesAllowed("PROFESIONAL")
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public HistoriaClinica registrarConsulta(Long pacienteId, RegistrarConsultaDTO datos) {
        if (datos == null) {
            throw new DatosInvalidosException("Los datos de la consulta son obligatorios.");
        }
        if (datos.getDiagnostico() == null) {
            throw new DatosInvalidosException("La consulta debe incluir un diagnóstico.");
        }
        validarPaciente(pacienteId);
        Long autorId = profesionalAutenticado();

        HistoriaClinica historia = obtenerOCrearHistoria(pacienteId);

        datos.getDiagnostico().setTipo(TipoEntrada.DIAGNOSTICO);
        EntradaClinica diagnostico =
                factory.crear(datos.getDiagnostico(), historia, autorId);
        entradaDAO.guardar(diagnostico);
        historia.agregarEntrada(diagnostico);

        if (datos.getRecetas() != null) {
            for (NuevaEntradaDTO datosReceta : datos.getRecetas()) {
                // "recetas":[null] llega asi desde JSON-B; el rollback deshace
                // lo ya guardado, igual que cuando el factory rechaza una receta.
                if (datosReceta == null) {
                    throw new DatosInvalidosException("Las recetas no pueden ser nulas.");
                }
                datosReceta.setTipo(TipoEntrada.RECETA);
                EntradaClinica receta =
                        factory.crear(datosReceta, historia, autorId);
                entradaDAO.guardar(receta);
                historia.agregarEntrada(receta);
            }
        }

        return historia;
    }

    @Override
    @RolesAllowed({"PROFESIONAL", "PACIENTE", "ADMINISTRADOR"})
    public List<EntradaClinica> listarEntradas(Long pacienteId) {
        HistoriaClinica historia = obtenerHistoriaDePaciente(pacienteId);
        if (historia == null) {
            return List.of();
        }
        return entradaDAO.listarPorHistoria(historia.getId());
    }

    /**
     * Autorizacion que depende del dato, no del rol.
     *
     * Un profesional o un administrador pueden leer cualquier historia: lo
     * necesitan para atender. Un paciente solo puede leer la propia.
     *
     * Esto no se puede declarar con @RolesAllowed porque esa anotacion no ve
     * los argumentos del metodo: solo sabe responder "este usuario tiene rol
     * PACIENTE", nunca "esta historia es la suya". Por eso se resuelve de forma
     * programatica, resolviendo el caller autenticado contra el id pedido.
     */
    private void verificarQuePuedeLeerLaHistoria(Long pacienteId) {
        if (contexto.isCallerInRole(ROL_PROFESIONAL)
                || contexto.isCallerInRole(ROL_ADMINISTRADOR)) {
            return;
        }

        String emailDelCaller = contexto.getCallerPrincipal().getName();
        Usuario solicitante = servicioDeUsuarios.obtenerPorEmail(emailDelCaller);

        if (solicitante == null || !pacienteId.equals(solicitante.getId())) {
            throw new EJBAccessException(
                    "Un paciente solo puede consultar su propia historia clinica.");
        }
    }

    private HistoriaClinica obtenerOCrearHistoria(Long pacienteId) {
        HistoriaClinica historia = historiaDAO.buscarPorPaciente(pacienteId);
        if (historia == null) {
            historia = new HistoriaClinica(pacienteId);
            historiaDAO.guardar(historia);
        }
        return historia;
    }

    /**
     * Mismo mensaje si el id no existe o si no es de un paciente (SCRUM-127):
     * distinguirlos dejaba enumerar que ids estan ocupados y con que rol.
     */
    private void validarPaciente(Long pacienteId) {
        if (pacienteId == null) {
            throw new DatosInvalidosException("El id del paciente es obligatorio.");
        }
        Usuario paciente = servicioDeUsuarios.obtenerUsuario(pacienteId);
        if (paciente == null || !ROL_PACIENTE.equals(paciente.getRol())) {
            throw new DatosInvalidosException("El paciente indicado no es válido.");
        }
    }

    /**
     * El autor de una entrada es siempre el profesional autenticado. Si saliera
     * del cuerpo del pedido, cualquier profesional podria firmar a nombre de
     * otro: por eso el profesionalId de los DTO se ignora (queda solo para no
     * romper a los clientes que lo siguen mandando). El rol ya lo garantiza
     * el @RolesAllowed("PROFESIONAL") de los metodos que lo llaman.
     */
    private Long profesionalAutenticado() {
        String email = contexto.getCallerPrincipal().getName();
        Usuario profesional = servicioDeUsuarios.obtenerPorEmail(email);
        if (profesional == null) {
            throw new EJBAccessException("No se pudo resolver el usuario autenticado: " + email);
        }
        return profesional.getId();
    }
}
