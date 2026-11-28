package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.ClaveDeIdempotenciaReutilizadaException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

class ClaveDeIdempotenciaReutilizadaMapperTest {

    @Test
    void traduceA422ConElMensajeEnElCuerpo() {
        Response respuesta = new ClaveDeIdempotenciaReutilizadaMapper().toResponse(
                new ClaveDeIdempotenciaReutilizadaException("La Idempotency-Key ya se usó con otro pedido"));

        assertEquals(422, respuesta.getStatus());
        assertEquals(MediaType.APPLICATION_JSON, respuesta.getMediaType().toString());
        assertEquals(Map.of("error", "La Idempotency-Key ya se usó con otro pedido"), respuesta.getEntity());
    }
}
