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
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuarios;
import jakarta.ws.rs.core.Response;

/**
 * Un POST sin cuerpo llega como DTO nulo: tiene que ser 400 (via
 * DatosInvalidosMapper), no un NullPointerException que sale como 500.
 */
@ExtendWith(MockitoExtension.class)
class UsuariosResourceTest {

    @Mock
    private ServicioDeUsuarios servicio;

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
}
