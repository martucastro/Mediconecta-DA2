package ar.edu.uade.da2.mediconecta;

import ar.edu.uade.da2.mediconecta.comun.negocio.VersionDesactualizadaException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Traduce VersionDesactualizadaException a HTTP 412 Precondition Failed: el
 * If-Match del pedido no coincide con la version vigente del recurso
 * (SCRUM-141). En Problem Details, como el resto de la API.
 */
@Provider
public class VersionDesactualizadaMapper implements ExceptionMapper<VersionDesactualizadaException> {

    @Context
    private UriInfo uriInfo;

    @Override
    public Response toResponse(VersionDesactualizadaException excepcion) {
        return ProblemDetails.respuesta(Response.Status.PRECONDITION_FAILED, excepcion.getMessage(),
                ProblemDetails.instanciaDe(uriInfo));
    }
}
