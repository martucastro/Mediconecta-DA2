package ar.edu.uade.da2.mediconecta;

import ar.edu.uade.da2.mediconecta.pagos.negocio.PasarelaNoDisponibleException;

import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Traduce PasarelaNoDisponibleException a HTTP 502.
 *
 * La excepcion es de pagos, pero el mapper vive en el paquete raiz con los
 * demas: armar respuestas HTTP no es trabajo de la capa de negocio.
 */
@Provider
public class PasarelaNoDisponibleMapper implements ExceptionMapper<PasarelaNoDisponibleException> {

    @Context
    private UriInfo uriInfo;

    @Override
    public Response toResponse(PasarelaNoDisponibleException excepcion) {
        return ProblemDetails.respuesta(Response.Status.BAD_GATEWAY, excepcion.getMessage(),
                ProblemDetails.instanciaDe(uriInfo));
    }
}
