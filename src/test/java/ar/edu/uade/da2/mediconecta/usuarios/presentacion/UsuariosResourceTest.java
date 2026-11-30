package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.ProblemDetails;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuarios;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.TokenJwt;
import jakarta.ws.rs.core.Response;

/**
 * Un POST sin cuerpo llega como DTO nulo: tiene que ser 400 (via
 * DatosInvalidosMapper), no un NullPointerException que sale como 500.
 */
@ExtendWith(MockitoExtension.class)
class UsuariosResourceTest {

    @Mock
    private ServicioDeUsuarios servicio;

    @Mock
    private TokenJwt tokenJwt;

    @InjectMocks
    private UsuariosResource recurso;

    @Test
    void registrarSinCuerpoEsDatoInvalido() {
        assertThrows(DatosInvalidosException.class, () -> recurso.registrar(null));
    }

    @Test
    void loginSinCuerpoEsDatoInvalido() {
        assertThrows(DatosInvalidosException.class, () -> recurso.login(null));
    }

    // ---- Login y JWT (SCRUM-145) ----------------------------------------------

    @Test
    void loginCorrectoDevuelveLaSesionConElToken() {
        LoginDTO credenciales = new LoginDTO();
        credenciales.setEmail("paciente@mediconecta.com");
        credenciales.setContrasena("cambiar123");
        Usuario usuario = new Usuario("Paciente", "paciente@mediconecta.com", "PACIENTE", "hash-no-importa-aca");
        when(servicio.autenticar("paciente@mediconecta.com", "cambiar123")).thenReturn(usuario);
        when(tokenJwt.emitir("paciente@mediconecta.com", "PACIENTE")).thenReturn("un.jwt.emitido");
        when(tokenJwt.expiraEn()).thenReturn(1_700_003_600L);

        Response respuesta = recurso.login(credenciales);

        assertEquals(200, respuesta.getStatus());
        SesionDTO sesion = (SesionDTO) respuesta.getEntity();
        assertEquals("paciente@mediconecta.com", sesion.getEmail());
        assertEquals("PACIENTE", sesion.getRol());
        assertEquals("un.jwt.emitido", sesion.getToken());
        assertEquals(1_700_003_600L, sesion.getExpiraEn());
    }

    // ---- Errores en Problem Details (SCRUM-132 / SCRUM-137) -------------------

    @Test
    void unLoginIncorrectoEs401ComoProblemDetails() {
        LoginDTO credenciales = new LoginDTO();
        credenciales.setEmail("ana@test.com");
        credenciales.setContrasena("incorrecta");
        when(servicio.autenticar("ana@test.com", "incorrecta")).thenReturn(null);

        Response respuesta = recurso.login(credenciales);

        assertEquals(401, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("Unauthorized", cuerpo.get("title"));
        assertEquals(401, cuerpo.get("status"));
        assertEquals("Email o contraseña incorrectos.", cuerpo.get("detail"));
        assertEquals("Email o contraseña incorrectos.", cuerpo.get("error"));
    }

    @Test
    void unUsuarioInexistenteEs404ComoProblemDetails() {
        when(servicio.consultarUsuario(99L)).thenReturn(null);

        Response respuesta = recurso.obtener(99L);

        assertEquals(404, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("Not Found", cuerpo.get("title"));
        assertEquals(404, cuerpo.get("status"));
        assertEquals("Usuario no encontrado.", cuerpo.get("detail"));
        assertEquals("Usuario no encontrado.", cuerpo.get("error"));
    }

    // ---- Profesionales y especialidad (SCRUM-144) ------------------------------

    @Test
    void profesionalesSinFiltroDevuelveLosMismosEnElMismoOrden() {
        Usuario ana = new Usuario("Ana", "ana@test.com", "PROFESIONAL", "h");
        ana.setId(1L);
        Usuario bruno = new Usuario("Bruno", "bruno@test.com", "PROFESIONAL", "h");
        bruno.setId(2L);
        bruno.setEspecialidad(Especialidad.CARDIOLOGIA);
        when(servicio.listarProfesionales(null)).thenReturn(java.util.List.of(ana, bruno));

        java.util.List<ProfesionalDTO> lista = recurso.listarProfesionales(null);

        assertEquals(java.util.List.of(1L, 2L), lista.stream().map(ProfesionalDTO::getId).toList());
        assertEquals(java.util.Arrays.asList(null, Especialidad.CARDIOLOGIA),
                lista.stream().map(ProfesionalDTO::getEspecialidad).toList());
    }

    @Test
    void profesionalesPasaElFiltroAlServicio() {
        when(servicio.listarProfesionales("PEDIATRIA")).thenReturn(java.util.List.of());

        assertEquals(0, recurso.listarProfesionales("PEDIATRIA").size());
    }

    @Test
    void registrarPasaLaEspecialidadAlServicio() {
        RegistroUsuarioDTO datos = new RegistroUsuarioDTO();
        datos.setNombre("Dra. Paz");
        datos.setEmail("paz@a.com");
        datos.setRol("PROFESIONAL");
        datos.setContrasena("clave123");
        datos.setEspecialidad("DERMATOLOGIA");
        Usuario creado = new Usuario("Dra. Paz", "paz@a.com", "PROFESIONAL", "h");
        when(servicio.registrarUsuario("Dra. Paz", "paz@a.com", "PROFESIONAL", "clave123", "DERMATOLOGIA"))
                .thenReturn(creado);

        assertEquals(201, recurso.registrar(datos).getStatus());
    }

    @Test
    void obtenerSinIdEsUnPedidoInvalido() {
        // Un id en blanco llega como null; antes el EJB lo rechazaba y la API devolvia 500.
        assertThrows(DatosInvalidosException.class, () -> recurso.obtener(null));
    }
}
