package ar.edu.uade.da2.mediconecta;

import ar.edu.uade.da2.mediconecta.obrassociales.negocio.ObraSocialNoDisponibleException;

import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Traduce ObraSocialNoDisponibleException a HTTP 503.
 *
 * Sin este mapper, un legado caido saldria como 500, que es lo que el cliente
 * recibe ante un error nuestro. 503 dice lo que pasa: el servicio del que
 * dependemos no esta disponible y se puede reintentar.
 *
 * Vive en el paquete raiz con los demas mappers: armar respuestas HTTP es
 * trabajo de la presentacion, no de la capa de negocio de obras sociales.
 */
@Provider
public class ObraSocialNoDisponibleMapper implements ExceptionMapper<ObraSocialNoDisponibleException> {

    @Context
    private UriInfo uriInfo;

    @Override
    public Response toResponse(ObraSocialNoDisponibleException excepcion) {
        return ProblemDetails.builder(Response.Status.SERVICE_UNAVAILABLE, excepcion.getMessage(),
                        ProblemDetails.instanciaDe(uriInfo))
                .header("Retry-After", "30")
                .build();
    }
}
