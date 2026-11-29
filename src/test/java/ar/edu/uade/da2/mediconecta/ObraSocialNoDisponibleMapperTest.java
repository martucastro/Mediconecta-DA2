package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.obrassociales.negocio.ObraSocialNoDisponibleException;
import jakarta.ws.rs.core.Response;

class ObraSocialNoDisponibleMapperTest {

    @Test
    void traduceA503ConElMensajeEnElCuerpo() {
        ObraSocialNoDisponibleMapper mapper = new ObraSocialNoDisponibleMapper();

        Response respuesta = mapper.toResponse(
                new ObraSocialNoDisponibleException("El sistema de la obra social no respondió."));

        assertEquals(Response.Status.SERVICE_UNAVAILABLE.getStatusCode(), respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        assertEquals("30", respuesta.getHeaderString("Retry-After"));
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("about:blank", cuerpo.get("type"));
        assertEquals("Service Unavailable", cuerpo.get("title"));
        assertEquals(503, cuerpo.get("status"));
        assertEquals("El sistema de la obra social no respondió.", cuerpo.get("detail"));
        assertEquals("El sistema de la obra social no respondió.", cuerpo.get("error"));
    }
}
