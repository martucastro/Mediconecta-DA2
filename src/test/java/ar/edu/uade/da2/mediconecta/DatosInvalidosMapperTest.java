package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import jakarta.ws.rs.core.Response;

class DatosInvalidosMapperTest {

    @Test
    void traduceA400ConElMensajeEnElCuerpo() {
        DatosInvalidosMapper mapper = new DatosInvalidosMapper();

        Response respuesta = mapper.toResponse(new DatosInvalidosException("Falta la fecha y hora de la franja"));

        assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("about:blank", cuerpo.get("type"));
        assertEquals("Bad Request", cuerpo.get("title"));
        assertEquals(400, cuerpo.get("status"));
        assertEquals("Falta la fecha y hora de la franja", cuerpo.get("detail"));
        assertEquals("Falta la fecha y hora de la franja", cuerpo.get("error"));
    }
}
