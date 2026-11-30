package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.telemedicina.negocio.ProveedorDeVideoNoDisponibleException;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.DemasiadosIntentosException;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotSupportedException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

/**
 * Los mappers y el servlet de errores que no tenian prueba propia: cada uno
 * responde su estado con el cuerpo Problem Details de toda la API.
 */
class MappersDeRespuestaTest {

    @Test
    void demasiadosIntentosEs429ConElMensajeDeLaExcepcion() {
        Response respuesta = new DemasiadosIntentosMapper()
                .toResponse(new DemasiadosIntentosException("Probá en unos minutos."));

        assertEquals(429, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        Map<String, Object> cuerpo = cuerpo(respuesta);
        assertEquals("Too Many Requests", cuerpo.get("title"));
        assertEquals(429, cuerpo.get("status"));
        assertEquals("Probá en unos minutos.", cuerpo.get("detail"));
        assertEquals("Probá en unos minutos.", cuerpo.get("error"));
    }

    @Test
    void proveedorDeVideoNoDisponibleEs503ConRetryAfter() {
        Response respuesta = new ProveedorDeVideoNoDisponibleMapper()
                .toResponse(new ProveedorDeVideoNoDisponibleException("El proveedor de video no responde."));

        assertEquals(503, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        assertEquals("30", respuesta.getHeaderString("Retry-After"));
        Map<String, Object> cuerpo = cuerpo(respuesta);
        assertEquals("Service Unavailable", cuerpo.get("title"));
        assertEquals(503, cuerpo.get("status"));
        assertEquals("El proveedor de video no responde.", cuerpo.get("detail"));
    }

    @Test
    void unaExcepcionDeJaxRsSinCuerpoRecibeElMensajeDeSuEstado() {
        ErrorInesperadoMapper mapper = new ErrorInesperadoMapper();

        assertEquals(AccesoDenegadoMapper.MENSAJE, cuerpo(mapper.toResponse(new ForbiddenException())).get("detail"));
        assertEquals("El cuerpo del pedido tiene que ser application/json.",
                cuerpo(mapper.toResponse(new NotSupportedException())).get("detail"));
        Response conflicto = mapper.toResponse(new WebApplicationException(409));
        assertEquals(409, conflicto.getStatus());
        assertEquals("Conflict", cuerpo(conflicto).get("detail"));
    }

    @Test
    void laApiSePublicaBajoApi() {
        assertEquals("/api", ApiActivator.class.getAnnotation(ApplicationPath.class).value());
        assertEquals(0, new ApiActivator().getClasses().size());
    }

    @Test
    void elServletEscapaLaUriParaQueElJsonSigaSiendoValido() throws Exception {
        HttpServletRequest pedido = mock(HttpServletRequest.class);
        HttpServletResponse respuesta = mock(HttpServletResponse.class);
        StringWriter escrito = new StringWriter();
        when(pedido.getAttribute(RequestDispatcher.ERROR_STATUS_CODE)).thenReturn(401);
        when(pedido.getRequestURI()).thenReturn("/api/\"a\\b\nc\rd\te\u0001");
        when(respuesta.getWriter()).thenReturn(new PrintWriter(escrito));

        new ErrorDeSeguridadServlet().service(pedido, respuesta);

        String json = escrito.toString();
        assertEquals(true, json.contains("\"instance\":\"/api/\\\"a\\\\b\\nc\\rd\\te\\u0001\""), json);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cuerpo(Response respuesta) {
        return (Map<String, Object>) respuesta.getEntity();
    }
}
