package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.datos.UsuarioDAO;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJBAccessException;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;

// @PermitAll a nivel de clase: WildFly deniega por defecto todo metodo sin
// permiso declarado en cuanto el bean tiene alguna anotacion de seguridad
// (default-missing-method-permissions-deny-access). Sin esto, anotar solo
// listarUsuarios rompe el registro y el login. Los metodos que necesitan
// restriccion la declaran individualmente y sobreescriben este permiso.
@PermitAll
@Stateless
public class ServicioDeUsuarios implements ServicioDeUsuariosLocal {

    public static final String ROL_PACIENTE = "PACIENTE";
    public static final String ROL_PROFESIONAL = "PROFESIONAL";
    public static final String ROL_ADMINISTRADOR = "ADMINISTRADOR";

    private static final Set<String> ROLES_VALIDOS =
            Set.of(ROL_PACIENTE, ROL_PROFESIONAL, ROL_ADMINISTRADOR);

    // Los espacios que \s reconocia en la expresion regular anterior.
    private static final String ESPACIOS = " \t\n\u000B\f\r";

    private static final int MINIMO_CONTRASENA = 8;

    // Sin tope, una contraseña de 200 KB se aceptaba y se hasheaba entera.
    private static final int MAXIMO_CONTRASENA = 128;

    // Largo de las columnas nombre y email (varchar(255) en Usuario). Sin este
    // chequeo un texto mas largo fallaba recien en el INSERT, como 500.
    private static final int MAXIMO_TEXTO = 255;

    // Hash de una contraseña aleatoria que nadie conoce. Se verifica contra el
    // cuando el email no existe (ver autenticar).
    private static final String HASH_DE_RELLENO = PasswordUtil.hash(UUID.randomUUID().toString());

    private final UsuarioDAO usuarioDAO;

    // Permite saber quien invoca. Hace falta porque esta regla depende de que
    // rol se esta pidiendo, y eso @RolesAllowed no lo puede expresar.
    @Resource
    private SessionContext contexto;

    // Compartido entre las instancias pooled de este bean (DEF-19: antes era un campo mutable).
    private final LimitadorDeIntentos intentos;

    @Inject
    public ServicioDeUsuarios(UsuarioDAO usuarioDAO) {
        this(usuarioDAO, LimitadorDeIntentos.COMPARTIDO, null);
    }

    // Para las pruebas: un limitador y un contexto de llamada propios.
    ServicioDeUsuarios(UsuarioDAO usuarioDAO, LimitadorDeIntentos intentos, SessionContext contexto) {
        this.usuarioDAO = usuarioDAO;
        this.intentos = intentos;
        this.contexto = contexto;
    }

    /**
     * Alta de usuario.
     *
     * El registro es publico, pero solo para pacientes: crear un PROFESIONAL o
     * un ADMINISTRADOR exige estar autenticado como administrador. Sin esta
     * regla cualquiera se autoasigna el rol mas alto, porque el valor de la
     * columna rol es literalmente el rol de seguridad que despues lee el
     * identity store.
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Usuario registrarUsuario(String nombre, String email, String rol, String contrasenaPlana) {
        return registrarUsuario(nombre, email, rol, contrasenaPlana, null);
    }

    /** Alta con la especialidad opcional del profesional (SCRUM-144). */
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public Usuario registrarUsuario(String nombre, String email, String rol, String contrasenaPlana,
            String especialidad) {

        if (nombre == null || nombre.isBlank()
                || email == null || email.isBlank()
                || rol == null || rol.isBlank()
                || contrasenaPlana == null || contrasenaPlana.isBlank()) {
            throw new DatosInvalidosException("Todos los datos son obligatorios.");
        }

        // Un email es el mismo con cualquier combinacion de mayusculas
        // (SCRUM-132): se guarda en minusculas para no tener dos cuentas.
        email = email.toLowerCase(Locale.ROOT);

        if (nombre.length() > MAXIMO_TEXTO || email.length() > MAXIMO_TEXTO) {
            throw new DatosInvalidosException(
                    "El nombre y el email admiten hasta " + MAXIMO_TEXTO + " caracteres.");
        }

        if (!tieneFormaDeEmail(email)) {
            throw new DatosInvalidosException(
                    "El email no tiene un formato válido (por ejemplo, nombre@dominio.com).");
        }

        if (contrasenaPlana.length() < MINIMO_CONTRASENA) {
            throw new DatosInvalidosException(
                    "La contraseña debe tener al menos " + MINIMO_CONTRASENA + " caracteres.");
        }

        if (contrasenaPlana.length() > MAXIMO_CONTRASENA) {
            throw new DatosInvalidosException(
                    "La contraseña admite hasta " + MAXIMO_CONTRASENA + " caracteres.");
        }

        if (!ROLES_VALIDOS.contains(rol)) {
            throw new DatosInvalidosException(
                    "Rol invalido: " + rol + ". Debe ser uno de " + ROLES_VALIDOS + ".");
        }

        Especialidad laEspecialidad = especialidadDe(especialidad);
        if (laEspecialidad != null && !ROL_PROFESIONAL.equals(rol)) {
            throw new DatosInvalidosException("Solo un profesional puede tener especialidad.");
        }

        if (!ROL_PACIENTE.equals(rol) && !contexto.isCallerInRole(ROL_ADMINISTRADOR)) {
            throw new EJBAccessException(
                    "Solo un administrador puede crear usuarios con rol " + rol + ".");
        }

        Usuario existente = usuarioDAO.buscarPorEmail(email);
        if (existente != null) {
            throw new ConflictoDeNegocioException("Ya existe un usuario registrado con ese email.");
        }

        String hash = PasswordUtil.hash(contrasenaPlana);
        Usuario nuevoUsuario = new Usuario(nombre, email, rol, hash);
        nuevoUsuario.setEspecialidad(laEspecialidad);
        usuarioDAO.guardar(nuevoUsuario);
        return nuevoUsuario;
    }

    /**
     * Login (SCRUM-127). Un email inexistente igual paga una verificacion
     * PBKDF2, contra HASH_DE_RELLENO: si respondiera al instante, el tiempo de
     * respuesta delataria que emails tienen cuenta. Los fallos se cuentan por
     * email en LimitadorDeIntentos; superado el limite, se rechaza con
     * DemasiadosIntentosException (429) aunque la contraseña sea correcta.
     */
    public Usuario autenticar(String email, String contrasenaPlana) {
        if (intentos.estaBloqueado(email)) {
            throw new DemasiadosIntentosException();
        }
        Usuario usuario = usuarioDAO.buscarPorEmail(email);
        String hash = usuario != null ? usuario.getContrasenaHash() : HASH_DE_RELLENO;
        boolean coincide = PasswordUtil.verificar(contrasenaPlana, hash);
        if (usuario == null || !coincide) {
            intentos.registrarFallo(email);
            return null;
        }
        intentos.registrarExito(email);
        return usuario;
    }

    public Usuario obtenerUsuario(Long id) {
        return usuarioDAO.buscarPorId(id);
    }


    /**
     * Consulta de un usuario por id desde la API (GET /api/usuarios/{id}).
     *
     * Un administrador puede consultar a cualquiera. Cualquier otro rol solo
     * puede consultar su propio id: @RolesAllowed dice "es PACIENTE", nunca
     * "este id es el suyo", asi que esa parte se resuelve aca, comparando el
     * caller autenticado contra el id pedido.
     *
     * La pertenencia se verifica ANTES de buscar el id pedido, para que un
     * no-administrador reciba el mismo 403 exista o no el usuario y no pueda
     * descubrir que ids estan ocupados. Un administrador con un id inexistente
     * recibe null (404 en la capa de presentacion).
     *
     * Es un metodo aparte de obtenerUsuario a proposito: ese lo usan otros
     * componentes por dentro (obras sociales, historia clinica) y no debe
     * restringirse.
     */
    @RolesAllowed({ROL_PACIENTE, ROL_PROFESIONAL, ROL_ADMINISTRADOR})
    public Usuario consultarUsuario(Long id) {
        if (!contexto.isCallerInRole(ROL_ADMINISTRADOR)) {
            String emailDelCaller = contexto.getCallerPrincipal().getName();
            Usuario solicitante = obtenerPorEmail(emailDelCaller);

            if (solicitante == null || !solicitante.getId().equals(id)) {
                throw new EJBAccessException(
                        "Solo se puede consultar el propio usuario.");
            }
        }
        return usuarioDAO.buscarPorId(id);
    }

    /**
     * Busca por email, que es el nombre con el que el contenedor identifica al
     * usuario autenticado. Lo necesitan otros componentes para resolver "quien
     * es el que esta haciendo este pedido" sin tocar la tabla de usuarios.
     */
    public Usuario obtenerPorEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return usuarioDAO.buscarPorEmail(email);
    }

    @RolesAllowed("ADMINISTRADOR")
    public List<Usuario> listarUsuarios() {
        return usuarioDAO.listarTodos();
    }

    /**
     * Profesionales registrados, para que un paciente elija con quien sacar
     * turno. Es publico a proposito (hereda el @PermitAll de la clase): el
     * paciente lo necesita antes de reservar. La capa de presentacion es la
     * que decide que campos salen; aca solo se filtra por rol y, si se pide,
     * por especialidad (SCRUM-144). Sin especialidad es la misma consulta de
     * siempre.
     */
    public List<Usuario> listarProfesionales(String especialidad) {
        Especialidad filtro = especialidadDe(especialidad);
        if (filtro == null) {
            return usuarioDAO.buscarPorRol(ROL_PROFESIONAL);
        }
        return usuarioDAO.buscarPorRolYEspecialidad(ROL_PROFESIONAL, filtro);
    }

    /**
     * Forma basica de un email: algo@algo.tld, sin espacios (SCRUM-126). Que
     * exista de verdad solo se sabria mandandole un mail. Acepta lo mismo que
     * la expresion [^\s@]+@[^\s@]+\.[^\s@]+, pero en tiempo lineal (esa
     * expresion retrocedia de forma super-lineal con entradas largas).
     */
    static boolean tieneFormaDeEmail(String email) {
        int arroba = email.indexOf('@');
        if (arroba <= 0 || arroba != email.lastIndexOf('@')) {
            return false;
        }
        for (int i = 0; i < email.length(); i++) {
            if (ESPACIOS.indexOf(email.charAt(i)) >= 0) {
                return false;
            }
        }
        // Un punto en el dominio con al menos un caracter antes y uno despues.
        String dominio = email.substring(arroba + 1);
        int punto = dominio.indexOf('.', 1);
        return punto > 0 && punto < dominio.length() - 1;
    }

    /**
     * Null o vacía es "sin especialidad". Cualquier otro texto tiene que ser
     * exactamente el nombre de una constante; si no, 400 con la lista valida
     * (sin repetir el valor recibido).
     */
    static Especialidad especialidadDe(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return Especialidad.valueOf(valor.trim());
        } catch (IllegalArgumentException e) {
            throw new DatosInvalidosException(
                    "Especialidad invalida. Debe ser una de " + Arrays.toString(Especialidad.values()) + ".");
        }
    }
}