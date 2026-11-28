package ar.edu.uade.da2.mediconecta;

import java.util.LinkedHashMap;
import java.util.Map;

import ar.edu.uade.da2.mediconecta.pagos.negocio.PasarelaNoDisponibleException;
import ar.edu.uade.da2.mediconecta.pagos.negocio.TurnoReservadoSinCobroException;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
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

    @Override
    public Response toResponse(PasarelaNoDisponibleException excepcion) {
        if (excepcion instanceof TurnoReservadoSinCobroException sinCobro) {
            // Fallback de pagos (SCRUM-146): el turno sigue reservado y se ofrece
            // reintentar. Mismo 502, con lo que el cliente necesita para hacerlo.
            Map<String, Object> cuerpo = new LinkedHashMap<>();
            cuerpo.put("error", sinCobro.getMessage());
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
                    .type(MediaType.APPLICATION_JSON)
                    .build();
        }
        return Response.status(Response.Status.BAD_GATEWAY)
                .entity(Map.of("error", excepcion.getMessage()))
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
