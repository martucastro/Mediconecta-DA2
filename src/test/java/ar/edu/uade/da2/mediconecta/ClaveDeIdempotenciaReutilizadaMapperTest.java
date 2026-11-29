package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.ClaveDeIdempotenciaReutilizadaException;
import jakarta.ws.rs.core.Response;

class ClaveDeIdempotenciaReutilizadaMapperTest {

    @Test
    void traduceA422EnProblemDetails() {
        Response respuesta = new ClaveDeIdempotenciaReutilizadaMapper().toResponse(
                new ClaveDeIdempotenciaReutilizadaException("La Idempotency-Key ya se usó con otro pedido"));

        assertEquals(422, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("Unprocessable Content", cuerpo.get("title"));
        assertEquals(422, cuerpo.get("status"));
        assertEquals("La Idempotency-Key ya se usó con otro pedido", cuerpo.get("detail"));
    }
}
