package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.pagos.negocio.CobroInciertoException;
import ar.edu.uade.da2.mediconecta.pagos.negocio.PasarelaNoDisponibleException;
import jakarta.ws.rs.core.Response;

/**
 * Contrato con el cliente (coleccion de Postman, carpeta 08, y smoke test): la
 * pasarela caida es 502, tambien con el circuito abierto o un cobro incierto,
 * y el cuerpo es Problem Details (RFC 9457) desde SCRUM-137.
 */
class PasarelaNoDisponibleMapperTest {

    private final PasarelaNoDisponibleMapper mapper = new PasarelaNoDisponibleMapper();

    @Test
    void traduceA502ConElMensajeEnElCuerpo() {
        Response respuesta = mapper.toResponse(new PasarelaNoDisponibleException("La pasarela no responde."));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("about:blank", cuerpo.get("type"));
        assertEquals("Bad Gateway", cuerpo.get("title"));
        assertEquals(502, cuerpo.get("status"));
        assertEquals("La pasarela no responde.", cuerpo.get("detail"));
        assertEquals("La pasarela no responde.", cuerpo.get("error"));
    }

    @Test
    void unCobroInciertoTambienEs502() {
        Response respuesta = mapper.toResponse(new CobroInciertoException("Sin respuesta.", null));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), respuesta.getStatus());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("Sin respuesta.", cuerpo.get("detail"));
        assertEquals("Sin respuesta.", cuerpo.get("error"));
    }
}
