package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * SCRUM-137: el cuerpo de error de toda la API sigue Problem Details
 * (RFC 9457) a traves de este helper unico.
 */
class ProblemDetailsTest {

    @Test
    void elCuerpoTraeLosCamposDelRfcMasElCampoDeExtensionError() {
        Map<String, Object> cuerpo = ProblemDetails.cuerpo(Response.Status.NOT_FOUND, "No existe el recurso.");

        assertEquals("about:blank", cuerpo.get("type"));
        assertEquals("Not Found", cuerpo.get("title"));
        assertEquals(404, cuerpo.get("status"));
        assertEquals("No existe el recurso.", cuerpo.get("detail"));
        assertEquals("No existe el recurso.", cuerpo.get("error"));
        assertFalse(cuerpo.containsKey("instance"));
    }

    @Test
    void conInstanciaElCuerpoLaIncluye() {
        Map<String, Object> cuerpo = ProblemDetails.cuerpo(Response.Status.FORBIDDEN, "Sin permisos.",
                "/api/pagos/1");

        assertEquals("/api/pagos/1", cuerpo.get("instance"));
    }

    @Test
    void sinInstanciaElCuerpoNoTraeEseCampo() {
        Map<String, Object> cuerpo = ProblemDetails.cuerpo(Response.Status.FORBIDDEN, "Sin permisos.", null);

        assertFalse(cuerpo.containsKey("instance"));
    }

    @Test
    void laRespuestaUsaElContentTypeDeProblemDetails() {
        Response respuesta = ProblemDetails.respuesta(Response.Status.CONFLICT, "Ya existe.");

        assertEquals(409, respuesta.getStatus());
        assertEquals("application/problem+json", respuesta.getMediaType().toString());
    }

    @Test
    void elBuilderPermiteAgregarUnEncabezadoPropio() {
        Response respuesta = ProblemDetails.builder(Response.Status.SERVICE_UNAVAILABLE, "Caido.", null)
                .header("Retry-After", "30")
                .build();

        assertEquals(503, respuesta.getStatus());
        assertEquals("30", respuesta.getHeaderString("Retry-After"));
        assertEquals("application/problem+json", respuesta.getMediaType().toString());
    }

    @Test
    void instanciaDeSinUriInfoEsNull() {
        assertNull(ProblemDetails.instanciaDe(null));
    }

    @Test
    void instanciaDeConPathSinBarraInicialLeAgregaUna() {
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getPath()).thenReturn("usuarios/999999999");

        assertEquals("/usuarios/999999999", ProblemDetails.instanciaDe(uriInfo));
    }

    @Test
    void instanciaDeConPathConBarraInicialNoLaDuplica() {
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getPath()).thenReturn("/usuarios/999999999");

        assertEquals("/usuarios/999999999", ProblemDetails.instanciaDe(uriInfo));
    }
}
