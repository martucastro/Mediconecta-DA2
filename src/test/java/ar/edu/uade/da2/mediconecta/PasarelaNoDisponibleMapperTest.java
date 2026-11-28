package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.pagos.negocio.CobroInciertoException;
import ar.edu.uade.da2.mediconecta.pagos.negocio.PasarelaNoDisponibleException;
import ar.edu.uade.da2.mediconecta.pagos.negocio.TurnoReservadoSinCobroException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Contrato con el cliente (coleccion de Postman, carpeta 08, y smoke test): la
 * pasarela caida es 502, tambien con el circuito abierto o un cobro incierto.
 */
class PasarelaNoDisponibleMapperTest {

    private final PasarelaNoDisponibleMapper mapper = new PasarelaNoDisponibleMapper();

    @Test
    void traduceA502ConElMensajeEnElCuerpo() {
        Response respuesta = mapper.toResponse(new PasarelaNoDisponibleException("La pasarela no responde."));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), respuesta.getStatus());
        assertEquals(MediaType.APPLICATION_JSON, respuesta.getMediaType().toString());
        assertEquals(Map.of("error", "La pasarela no responde."), respuesta.getEntity());
    }

    @Test
    void laPasarelaCaidaConElTurnoReservadoEs502ConLoNecesarioParaReintentar() {
        // SCRUM-146: mismo 502, mas el turno reservado y hasta cuando se puede reintentar.
        Response respuesta = mapper.toResponse(new TurnoReservadoSinCobroException(42L,
                LocalDateTime.of(2027, 1, 18, 10, 5), new PasarelaNoDisponibleException("timeout")));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), respuesta.getStatus());
        assertEquals("30", respuesta.getHeaderString("Retry-After"));
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals(42L, cuerpo.get("turnoId"));
        assertEquals(true, cuerpo.get("turnoReservado"));
        assertEquals(false, cuerpo.get("cobrado"));
        assertEquals(true, cuerpo.get("reintentar"));
        assertEquals("2027-01-18T10:05", cuerpo.get("reservaVenceEn"));
        assertTrue(cuerpo.get("error").toString().contains("sigue reservado"));
    }

    @Test
    void sinVencimientoConocidoElCuerpoNoInventaUno() {
        Response respuesta = mapper.toResponse(new TurnoReservadoSinCobroException(42L, null, null));

        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertFalse(cuerpo.containsKey("reservaVenceEn"));
    }

    @Test
    void unCobroInciertoTambienEs502() {
        Response respuesta = mapper.toResponse(new CobroInciertoException("Sin respuesta.", null));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), respuesta.getStatus());
        assertEquals(Map.of("error", "Sin respuesta."), respuesta.getEntity());
    }
}
