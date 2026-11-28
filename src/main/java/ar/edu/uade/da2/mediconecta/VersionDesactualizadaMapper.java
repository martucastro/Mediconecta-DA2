package ar.edu.uade.da2.mediconecta;

import java.util.Map;

import ar.edu.uade.da2.mediconecta.comun.negocio.VersionDesactualizadaException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Traduce VersionDesactualizadaException a HTTP 412 Precondition Failed: el
 * If-Match del pedido no coincide con la version vigente del recurso
 * (SCRUM-141).
 */
@Provider
public class VersionDesactualizadaMapper implements ExceptionMapper<VersionDesactualizadaException> {

    @Override
    public Response toResponse(VersionDesactualizadaException excepcion) {
        return Response.status(Response.Status.PRECONDITION_FAILED)
                .entity(Map.of("error", excepcion.getMessage()))
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
