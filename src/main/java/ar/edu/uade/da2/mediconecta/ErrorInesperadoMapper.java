package ar.edu.uade.da2.mediconecta;

import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.json.bind.JsonbException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Red de contencion para cualquier excepcion que no tenga un mapeo propio.
 *
 * Sin esto el mensaje crudo viaja al cliente en el cuerpo del 500: en un error
 * de Hibernate eso incluye el nombre de la tabla, la definicion de las columnas
 * y el SQL del INSERT. El detalle queda en el log del servidor, que es donde
 * tiene que estar, y el cliente recibe solo un aviso generico.
 */
@Provider
public class ErrorInesperadoMapper implements ExceptionMapper<Throwable> {

    private static final Logger LOGGER = Logger.getLogger(ErrorInesperadoMapper.class.getName());

    private static final int MAX_CAUSAS = 10;

    @Context
    private UriInfo uriInfo;

    @Override
    public Response toResponse(Throwable excepcion) {
        // Las excepciones propias de JAX-RS (404, 405, 415, etc.) ya traen su
        // respuesta armada. Si no tiene cuerpo, se le agrega el Problem Details
        // de toda la API (SCRUM-132, formato RFC 9457 desde SCRUM-137),
        // conservando estado y encabezados (por ejemplo Allow en un 405).
        if (excepcion instanceof WebApplicationException webException) {
            Response respuesta = webException.getResponse();
            if (respuesta.hasEntity()) {
                return respuesta;
            }
            Response.StatusType estado = respuesta.getStatusInfo();
            return Response.fromResponse(respuesta)
                    .entity(ProblemDetails.cuerpo(estado, mensajeDe(estado), ProblemDetails.instanciaDe(uriInfo)))
                    .type(ProblemDetails.CONTENT_TYPE)
                    .build();
        }

        // Un cuerpo que JSON-B no puede leer (JSON roto, un texto donde va un
        // numero, un enum o una fecha que no existen) llega como
        // ProcessingException de RESTEasy con una JsonbException como causa:
        // es un error del cliente, 400. Una ProcessingException por otra causa
        // (un cliente saliente que no conecta) es un error nuestro y sigue al 500.
        if (esErrorDeJsonb(excepcion)) {
            LOGGER.log(Level.INFO, "Cuerpo del pedido ilegible: {0}", excepcion.getMessage());
            return ProblemDetails.respuesta(Response.Status.BAD_REQUEST,
                    "El cuerpo del pedido no es JSON válido o tiene tipos incorrectos.",
                    ProblemDetails.instanciaDe(uriInfo));
        }

        LOGGER.log(Level.SEVERE, "Error no controlado procesando la peticion", excepcion);

        return ProblemDetails.respuesta(Response.Status.INTERNAL_SERVER_ERROR,
                "Error interno del servidor. Consulte el log para el detalle.",
                ProblemDetails.instanciaDe(uriInfo));
    }

    private static String mensajeDe(Response.StatusType estado) {
        return switch (estado.getStatusCode()) {
            case 403 -> AccesoDenegadoMapper.MENSAJE;
            case 404 -> "No existe el recurso pedido.";
            case 405 -> "El recurso no admite ese método HTTP.";
            case 415 -> "El cuerpo del pedido tiene que ser application/json.";
            default -> estado.getReasonPhrase();
        };
    }

    private static boolean esErrorDeJsonb(Throwable excepcion) {
        // Tope de saltos: una cadena de causas puede formar un ciclo (A -> B -> A)
        // y recorrerla sin limite colgaria el hilo del pedido.
        // ponytail: con RESTEasy la JsonbException esta a 1 o 2 saltos; si
        // apareciera mas abajo de MAX_CAUSAS, el pedido sale como 500.
        int saltos = 0;
        for (Throwable t = excepcion; t != null && saltos++ < MAX_CAUSAS; t = t.getCause()) {
            if (t instanceof JsonbException) {
                return true;
            }
        }
        return false;
    }
}
