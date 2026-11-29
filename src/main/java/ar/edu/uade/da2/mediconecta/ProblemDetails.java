package ar.edu.uade.da2.mediconecta;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * Cuerpo de error de la API en formato Problem Details (RFC 9457), SCRUM-137.
 *
 * "type" queda fijo en "about:blank" porque ningun error de la API tiene una
 * pagina propia que lo explique; "title" es el nombre estandar del codigo
 * HTTP para que no haga falta mirar una tabla. Se mantiene "error" como campo
 * de extension con el mismo mensaje que "detail": es el formato que la API
 * devolvia antes de esta tarjeta (SCRUM-132) y hay clientes que ya lo leen.
 */
public final class ProblemDetails {

    public static final String CONTENT_TYPE = "application/problem+json";

    private ProblemDetails() {
    }

    /** Respuesta completa para el caso comun: sin otro encabezado que agregar. */
    public static Response respuesta(Response.StatusType estado, String detalle) {
        return respuesta(estado, detalle, null);
    }

    public static Response respuesta(Response.StatusType estado, String detalle, String instancia) {
        return builder(estado, detalle, instancia).build();
    }

    /**
     * El ResponseBuilder con status, cuerpo y Content-Type ya puestos, para
     * cuando el llamador todavia tiene que agregar un encabezado propio (por
     * ejemplo, Retry-After).
     */
    public static Response.ResponseBuilder builder(Response.StatusType estado, String detalle, String instancia) {
        return Response.status(estado.getStatusCode(), estado.getReasonPhrase())
                .entity(cuerpo(estado, detalle, instancia))
                .type(CONTENT_TYPE);
    }

    public static Map<String, Object> cuerpo(Response.StatusType estado, String detalle) {
        return cuerpo(estado, detalle, null);
    }

    public static Map<String, Object> cuerpo(Response.StatusType estado, String detalle, String instancia) {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("type", "about:blank");
        cuerpo.put("title", estado.getReasonPhrase());
        cuerpo.put("status", estado.getStatusCode());
        cuerpo.put("detail", detalle);
        if (instancia != null) {
            cuerpo.put("instance", instancia);
        }
        cuerpo.put("error", detalle);
        return cuerpo;
    }

    /**
     * El path del pedido que produjo el error, o null si no hay contexto HTTP
     * (por ejemplo, en un mapper invocado directamente desde un test unitario).
     *
     * UriInfo.getPath() no garantiza si el path viene con "/" inicial o sin
     * ella (depende de la implementacion de JAX-RS): se normaliza aca para no
     * terminar con "//algo" ni con "algo" sin la barra.
     */
    public static String instanciaDe(UriInfo uriInfo) {
        if (uriInfo == null) {
            return null;
        }
        String path = uriInfo.getPath();
        return path.startsWith("/") ? path : "/" + path;
    }
}
