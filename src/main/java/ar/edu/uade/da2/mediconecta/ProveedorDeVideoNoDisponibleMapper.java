package ar.edu.uade.da2.mediconecta;

import ar.edu.uade.da2.mediconecta.telemedicina.negocio.ProveedorDeVideoNoDisponibleException;

import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Traduce ProveedorDeVideoNoDisponibleException a HTTP 503, igual que
 * ObraSocialNoDisponibleMapper. Retry-After le sugiere al cliente cuanto
 * esperar antes de reintentar.
 *
 * La excepcion es de telemedicina, pero el mapper vive en el paquete raiz con
 * los demas: armar respuestas HTTP no es trabajo de la capa de negocio.
 */
@Provider
public class ProveedorDeVideoNoDisponibleMapper
        implements ExceptionMapper<ProveedorDeVideoNoDisponibleException> {

    @Context
    private UriInfo uriInfo;

    @Override
    public Response toResponse(ProveedorDeVideoNoDisponibleException excepcion) {
        return ProblemDetails.builder(Response.Status.SERVICE_UNAVAILABLE, excepcion.getMessage(),
                        ProblemDetails.instanciaDe(uriInfo))
                .header("Retry-After", "30")
                .build();
    }
}
