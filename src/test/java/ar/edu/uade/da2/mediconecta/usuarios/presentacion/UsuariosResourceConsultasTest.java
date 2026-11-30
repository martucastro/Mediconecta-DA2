package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.ProblemDetails;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.TokenJwt;
import jakarta.ws.rs.core.Response;

/** Listado y consulta por id de UsuariosResource, y el constructor que piden los proxies de CDI. */
@ExtendWith(MockitoExtension.class)
class UsuariosResourceConsultasTest {

    @Mock
    private ServicioDeUsuariosLocal servicio;

    @Mock
    private TokenJwt tokenJwt;

    private UsuariosResource recurso() {
        return new UsuariosResource(servicio, tokenJwt);
    }

    @Test
    void listarDevuelveCadaUsuarioComoDto() {
        Usuario ana = new Usuario("Ana", "ana@test.com", "PACIENTE", "hash");
        ana.setId(1L);
        when(servicio.listarUsuarios()).thenReturn(List.of(ana));

        assertEquals(List.of(new UsuarioDTO(1L, "Ana", "ana@test.com", "PACIENTE")), recurso().listar());
    }

    @Test
    void obtenerUnUsuarioExistenteEs200ConSuDto() {
        Usuario ana = new Usuario("Ana", "ana@test.com", "PACIENTE", "hash");
        ana.setId(1L);
        when(servicio.consultarUsuario(1L)).thenReturn(ana);

        Response respuesta = recurso().obtener(1L);

        assertEquals(200, respuesta.getStatus());
        assertEquals(new UsuarioDTO(ana), respuesta.getEntity());
    }

    @Test
    void obtenerUnIdInexistenteEs404ComoProblemDetails() {
        Response respuesta = recurso().obtener(99L);

        assertEquals(404, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("Usuario no encontrado.", cuerpo.get("detail"));
        assertEquals(404, cuerpo.get("status"));
    }

    @ParameterizedTest
    @ValueSource(classes = {UsuariosResource.class, AutenticacionJwt.class})
    void losBeansConAlcanceTienenElConstructorSinArgumentosQuePideElProxy(Class<?> tipo) throws Exception {
        Constructor<?> constructor = tipo.getDeclaredConstructor();

        assertFalse(Modifier.isPrivate(constructor.getModifiers()));
        assertNotNull(constructor.newInstance());
    }
}
