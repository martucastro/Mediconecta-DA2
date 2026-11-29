package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.datos.UsuarioDAO;

import java.util.List;

import jakarta.ejb.SessionContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * SCRUM-144: especialidad opcional del profesional, filtro de
 * GET /api/usuarios/profesionales y alta de un profesional con especialidad.
 */
@ExtendWith(MockitoExtension.class)
class ServicioDeUsuariosEspecialidadTest {

    @Mock
    private UsuarioDAO usuarioDAO;

    @Mock
    private SessionContext contexto;

    private ServicioDeUsuarios servicio;

    @BeforeEach
    void crear() {
        servicio = new ServicioDeUsuarios(usuarioDAO, new LimitadorDeIntentos(), contexto);
    }

    @Test
    void sinFiltroDevuelveLaMismaListaQueAntes() {
        // Diferencial: sin el parametro, la misma consulta de siempre (por rol,
        // ordenada por nombre) y la misma lista, en el mismo orden.
        List<Usuario> deSiempre = List.of(profesional("Ana", null), profesional("Bruno", Especialidad.CARDIOLOGIA));
        when(usuarioDAO.buscarPorRol("PROFESIONAL")).thenReturn(deSiempre);

        assertSame(deSiempre, servicio.listarProfesionales(null));
        assertSame(deSiempre, servicio.listarProfesionales("  "));
        verify(usuarioDAO, never()).buscarPorRolYEspecialidad(anyString(), any());
    }

    @Test
    void conFiltroBuscaSoloLaEspecialidadPedida() {
        List<Usuario> cardiologos = List.of(profesional("Bruno", Especialidad.CARDIOLOGIA));
        when(usuarioDAO.buscarPorRolYEspecialidad("PROFESIONAL", Especialidad.CARDIOLOGIA)).thenReturn(cardiologos);

        assertSame(cardiologos, servicio.listarProfesionales("CARDIOLOGIA"));
        verify(usuarioDAO, never()).buscarPorRol(anyString());
    }

    @Test
    void unaEspecialidadDesconocidaEsDatoInvalido() {
        DatosInvalidosException error = assertThrows(DatosInvalidosException.class,
                () -> servicio.listarProfesionales("BRUJERIA"));
        assertEquals(true, error.getMessage().contains("CLINICA_MEDICA"));
        assertThrows(DatosInvalidosException.class, () -> servicio.listarProfesionales("cardiologia"));
    }

    @Test
    void elAdministradorRegistraUnProfesionalConEspecialidad() {
        when(contexto.isCallerInRole("ADMINISTRADOR")).thenReturn(true);

        Usuario nuevo = servicio.registrarUsuario("Dra. Paz", "paz@a.com", "PROFESIONAL", "clave123", "DERMATOLOGIA");

        assertEquals(Especialidad.DERMATOLOGIA, nuevo.getEspecialidad());
        verify(usuarioDAO).guardar(nuevo);
    }

    @Test
    void laEspecialidadEsOpcional() {
        when(contexto.isCallerInRole("ADMINISTRADOR")).thenReturn(true);

        assertNull(servicio.registrarUsuario("Dr. Sol", "sol@a.com", "PROFESIONAL", "clave123", null).getEspecialidad());
        assertNull(servicio.registrarUsuario("Dr. Luz", "luz@a.com", "PROFESIONAL", "clave123").getEspecialidad());
    }

    @Test
    void soloUnProfesionalTieneEspecialidad() {
        assertThrows(DatosInvalidosException.class,
                () -> servicio.registrarUsuario("Ana", "a@a.com", "PACIENTE", "clave123", "PEDIATRIA"));
        verify(usuarioDAO, never()).guardar(any());
    }

    @Test
    void unaEspecialidadDesconocidaNoSeRegistra() {
        assertThrows(DatosInvalidosException.class,
                () -> servicio.registrarUsuario("Dr. X", "x@a.com", "PROFESIONAL", "clave123", "NINGUNA"));
        verify(usuarioDAO, never()).guardar(any());
    }

    private static Usuario profesional(String nombre, Especialidad especialidad) {
        Usuario usuario = new Usuario(nombre, nombre.toLowerCase() + "@test.com", "PROFESIONAL", "hash");
        usuario.setEspecialidad(especialidad);
        return usuario;
    }
}
