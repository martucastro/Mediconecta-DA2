package ar.edu.uade.da2.mediconecta;

import java.util.Map;

import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.ClaveDeIdempotenciaReutilizadaException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Traduce ClaveDeIdempotenciaReutilizadaException a HTTP 422: la
 * Idempotency-Key ya se uso con otro pedido (SCRUM-141).
 */
@Provider
public class ClaveDeIdempotenciaReutilizadaMapper
        implements ExceptionMapper<ClaveDeIdempotenciaReutilizadaException> {

    // 422 Unprocessable Content no esta en el enum Response.Status de JAX-RS.
    static final int UNPROCESSABLE_CONTENT = 422;

    @Override
    public Response toResponse(ClaveDeIdempotenciaReutilizadaException excepcion) {
        return Response.status(UNPROCESSABLE_CONTENT)
                .entity(Map.of("error", excepcion.getMessage()))
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
