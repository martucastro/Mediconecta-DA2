package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.negocio.VersionDesactualizadaException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

class VersionDesactualizadaMapperTest {

    @Test
    void traduceA412ConElMensajeEnElCuerpo() {
        Response respuesta = new VersionDesactualizadaMapper().toResponse(
                new VersionDesactualizadaException("El turno cambió"));

        assertEquals(412, respuesta.getStatus());
        assertEquals(MediaType.APPLICATION_JSON, respuesta.getMediaType().toString());
        assertEquals(Map.of("error", "El turno cambió"), respuesta.getEntity());
    }
}
