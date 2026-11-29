package ar.edu.uade.da2.mediconecta;

import ar.edu.uade.da2.mediconecta.usuarios.negocio.DemasiadosIntentosException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Traduce DemasiadosIntentosException a HTTP 429 Too Many Requests.
 */
@Provider
public class DemasiadosIntentosMapper implements ExceptionMapper<DemasiadosIntentosException> {

    @Context
    private UriInfo uriInfo;

    @Override
    public Response toResponse(DemasiadosIntentosException excepcion) {
        return ProblemDetails.respuesta(Response.Status.TOO_MANY_REQUESTS, excepcion.getMessage(),
                ProblemDetails.instanciaDe(uriInfo));
    }
}
