package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import jakarta.ws.rs.core.Response;

class ConflictoDeNegocioMapperTest {

    @Test
    void traduceA409ConElMensajeEnElCuerpo() {
        ConflictoDeNegocioMapper mapper = new ConflictoDeNegocioMapper();

        Response respuesta = mapper.toResponse(
                new ConflictoDeNegocioException("El turno ya no esta disponible"));

        assertEquals(Response.Status.CONFLICT.getStatusCode(), respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("about:blank", cuerpo.get("type"));
        assertEquals("Conflict", cuerpo.get("title"));
        assertEquals(409, cuerpo.get("status"));
        assertEquals("El turno ya no esta disponible", cuerpo.get("detail"));
        assertEquals("El turno ya no esta disponible", cuerpo.get("error"));
    }
}
