package ar.edu.uade.da2.mediconecta;

import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.ClaveDeIdempotenciaReutilizadaException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Traduce ClaveDeIdempotenciaReutilizadaException a HTTP 422: la
 * Idempotency-Key ya se uso con otro pedido (SCRUM-141). En Problem Details,
 * como el resto de la API.
 */
@Provider
public class ClaveDeIdempotenciaReutilizadaMapper
        implements ExceptionMapper<ClaveDeIdempotenciaReutilizadaException> {

    // 422 Unprocessable Content (RFC 9110) no esta en el enum Response.Status
    // de JAX-RS. ProblemDetails toma el title de la frase de este estado.
    static final Response.StatusType UNPROCESSABLE_CONTENT = new Response.StatusType() {
        @Override
        public int getStatusCode() {
            return 422;
        }

        @Override
        public Response.Status.Family getFamily() {
            return Response.Status.Family.CLIENT_ERROR;
        }

        @Override
        public String getReasonPhrase() {
            return "Unprocessable Content";
        }
    };

    @Context
    private UriInfo uriInfo;

    @Override
    public Response toResponse(ClaveDeIdempotenciaReutilizadaException excepcion) {
        return ProblemDetails.respuesta(UNPROCESSABLE_CONTENT, excepcion.getMessage(),
                ProblemDetails.instanciaDe(uriInfo));
    }
}
