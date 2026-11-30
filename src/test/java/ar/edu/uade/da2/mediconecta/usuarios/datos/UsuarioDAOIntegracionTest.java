package ar.edu.uade.da2.mediconecta.usuarios.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;

class UsuarioDAOIntegracionTest extends BaseDeDatosDePrueba {

    private UsuarioDAO dao;

    @BeforeEach
    void crearDao() {
        dao = nuevoDao(UsuarioDAO.class);
    }

    @Test
    void guardarPersisteTodasLasColumnasYLaEspecialidadComoTexto() {
        Usuario usuario = new Usuario("Dra. Paz", "paz@mediconecta.com", "PROFESIONAL", "hash-1");
        usuario.setEspecialidad(Especialidad.CARDIOLOGIA);
        dao.guardar(usuario);
        confirmar();

        Usuario leido = enOtraSesion(otra -> otra.find(Usuario.class, usuario.getId()));
        assertEquals("Dra. Paz", leido.getNombre());
        assertEquals("paz@mediconecta.com", leido.getEmail());
        assertEquals("PROFESIONAL", leido.getRol());
        assertEquals("hash-1", leido.getContrasenaHash());
        assertEquals(Especialidad.CARDIOLOGIA, leido.getEspecialidad());
        assertEquals("CARDIOLOGIA",
                valorEnLaBase("SELECT especialidad FROM usuarios WHERE id = ?1", usuario.getId()));
    }

    @Test
    void laEspecialidadEsOpcional() {
        Usuario paciente = new Usuario("Ana", "ana@mail.com", "PACIENTE", "hash");
        dao.guardar(paciente);
        confirmar();

        assertNull(dao.buscarPorId(paciente.getId()).getEspecialidad());
        assertNull(valorEnLaBase("SELECT especialidad FROM usuarios WHERE id = ?1", paciente.getId()));
    }

    @Test
    void buscarPorIdDevuelveNullSiNoExiste() {
        assertNull(dao.buscarPorId(999L));
    }

    @Test
    void buscarPorEmailNormalizaElParametro() {
        dao.guardar(new Usuario("Ana", "ana@mail.com", "PACIENTE", "hash"));
        confirmar();

        assertEquals("Ana", dao.buscarPorEmail("  Ana@Mail.COM ").getNombre());
    }

    @Test
    void buscarPorEmailNoEncuentraUnaFilaViejaConMayusculas() {
        dao.guardar(new Usuario("Admin viejo", "ADMIN@x.com", "ADMINISTRADOR", "hash"));
        confirmar();

        assertNull(dao.buscarPorEmail("admin@x.com"));
        assertNull(dao.buscarPorEmail("ADMIN@x.com"));
    }

    @Test
    void buscarPorEmailDevuelveNullSinEmailOSinCoincidencia() {
        dao.guardar(new Usuario("Ana", "ana@mail.com", "PACIENTE", "hash"));
        confirmar();

        assertNull(dao.buscarPorEmail(null));
        assertNull(dao.buscarPorEmail("otra@mail.com"));
    }

    @Test
    void listarTodosDevuelveCadaUsuarioGuardado() {
        dao.guardar(new Usuario("Ana", "ana@mail.com", "PACIENTE", "h"));
        dao.guardar(new Usuario("Dra. Paz", "paz@mail.com", "PROFESIONAL", "h"));
        confirmar();

        assertEquals(List.of("ana@mail.com", "paz@mail.com"),
                dao.listarTodos().stream().map(Usuario::getEmail).sorted().toList());
    }

    @Test
    void buscarPorRolFiltraYOrdenaPorNombre() {
        dao.guardar(profesional("Zoe", "zoe@mail.com", Especialidad.PEDIATRIA));
        dao.guardar(new Usuario("Ana", "ana@mail.com", "PACIENTE", "h"));
        dao.guardar(profesional("Bruno", "bruno@mail.com", Especialidad.CARDIOLOGIA));
        confirmar();

        assertEquals(List.of("Bruno", "Zoe"),
                dao.buscarPorRol("PROFESIONAL").stream().map(Usuario::getNombre).toList());
        assertEquals(List.of(), dao.buscarPorRol("ADMINISTRADOR"));
    }

    @Test
    void buscarPorRolYEspecialidadFiltraPorAmbos() {
        dao.guardar(profesional("Zoe", "zoe@mail.com", Especialidad.CARDIOLOGIA));
        dao.guardar(profesional("Bruno", "bruno@mail.com", Especialidad.CARDIOLOGIA));
        dao.guardar(profesional("Carla", "carla@mail.com", Especialidad.PEDIATRIA));
        Usuario pacienteConEspecialidad = new Usuario("Ana", "ana@mail.com", "PACIENTE", "h");
        pacienteConEspecialidad.setEspecialidad(Especialidad.CARDIOLOGIA);
        dao.guardar(pacienteConEspecialidad);
        confirmar();

        assertEquals(List.of("Bruno", "Zoe"),
                dao.buscarPorRolYEspecialidad("PROFESIONAL", Especialidad.CARDIOLOGIA).stream()
                        .map(Usuario::getNombre).toList());
        assertEquals(List.of(),
                dao.buscarPorRolYEspecialidad("PROFESIONAL", Especialidad.NEUROLOGIA));
    }

    private static Usuario profesional(String nombre, String email, Especialidad especialidad) {
        Usuario usuario = new Usuario(nombre, email, "PROFESIONAL", "h");
        usuario.setEspecialidad(especialidad);
        return usuario;
    }
}
