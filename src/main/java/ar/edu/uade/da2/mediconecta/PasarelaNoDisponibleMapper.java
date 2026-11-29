package ar.edu.uade.da2.mediconecta;

import java.util.Map;

import ar.edu.uade.da2.mediconecta.pagos.negocio.PasarelaNoDisponibleException;
import ar.edu.uade.da2.mediconecta.pagos.negocio.TurnoReservadoSinCobroException;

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
        String instancia = ProblemDetails.instanciaDe(uriInfo);
        if (excepcion instanceof TurnoReservadoSinCobroException sinCobro) {
            // Fallback de pagos (SCRUM-146): el turno sigue reservado y se ofrece
            // reintentar. Mismo 502 y mismo Problem Details, con lo que el cliente
            // necesita para hacerlo.
            Map<String, Object> cuerpo = ProblemDetails.cuerpo(Response.Status.BAD_GATEWAY,
                    sinCobro.getMessage(), instancia);
            cuerpo.put("turnoId", sinCobro.getTurnoId());
            cuerpo.put("turnoReservado", true);
            cuerpo.put("cobrado", false);
            cuerpo.put("reintentar", true);
            if (sinCobro.getReservaVenceEn() != null) {
                cuerpo.put("reservaVenceEn", sinCobro.getReservaVenceEn().toString());
            }
            return Response.status(Response.Status.BAD_GATEWAY)
                    .header("Retry-After", "30")
                    .entity(cuerpo)
                    .type(ProblemDetails.CONTENT_TYPE)
                    .build();
        }
        return ProblemDetails.respuesta(Response.Status.BAD_GATEWAY, excepcion.getMessage(), instancia);
    }
}
