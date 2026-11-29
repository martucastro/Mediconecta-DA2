package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.negocio.VersionDesactualizadaException;
import jakarta.ws.rs.core.Response;

class VersionDesactualizadaMapperTest {

    @Test
    void traduceA412EnProblemDetails() {
        Response respuesta = new VersionDesactualizadaMapper().toResponse(
                new VersionDesactualizadaException("El turno cambió"));

        assertEquals(412, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("Precondition Failed", cuerpo.get("title"));
        assertEquals(412, cuerpo.get("status"));
        assertEquals("El turno cambió", cuerpo.get("detail"));
    }
}
