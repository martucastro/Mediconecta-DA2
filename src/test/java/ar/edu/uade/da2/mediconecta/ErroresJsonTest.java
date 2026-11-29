package ar.edu.uade.da2.mediconecta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import jakarta.ejb.EJBAccessException;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.NotAllowedException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;

/**
 * SCRUM-132 / SCRUM-137: todo error de la API sale como Problem Details
 * (RFC 9457, application/problem+json), venga de un mapper, de JAX-RS o del
 * contenedor (los 401 y 403 de la capa web). "error" se mantiene como campo
 * de extension con el mismo mensaje que "detail".
 */
class ErroresJsonTest {

    @Test
    void unAccesoDenegadoEs403ComoProblemDetails() {
        Response respuesta = new AccesoDenegadoMapper().toResponse(new EJBAccessException("detalle interno"));

        assertEquals(403, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("about:blank", cuerpo.get("type"));
        assertEquals("Forbidden", cuerpo.get("title"));
        assertEquals(403, cuerpo.get("status"));
        assertEquals(AccesoDenegadoMapper.MENSAJE, cuerpo.get("detail"));
        assertEquals(AccesoDenegadoMapper.MENSAJE, cuerpo.get("error"));
    }

    @Test
    void unaExcepcionDeJaxRsSinCuerpoRecibeUnProblemDetails() {
        Response respuesta = new ErrorInesperadoMapper().toResponse(new NotFoundException());

        assertEquals(404, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("No existe el recurso pedido.", cuerpo.get("detail"));
        assertEquals("No existe el recurso pedido.", cuerpo.get("error"));
    }

    @Test
    void unaExcepcionDeJaxRsConservaSusEncabezados() {
        // 405 trae Allow con los metodos validos: no hay que perderlo.
        Response respuesta = new ErrorInesperadoMapper().toResponse(new NotAllowedException("GET"));

        assertEquals(405, respuesta.getStatus());
        assertEquals("GET", respuesta.getHeaderString("Allow"));
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
    }

    @Test
    void unaExcepcionDeJaxRsConCuerpoPropioSePasaTalCual() {
        Response armada = Response.status(409).entity(Map.of("error", "propio")).build();

        assertSame(armada, new ErrorInesperadoMapper().toResponse(new jakarta.ws.rs.WebApplicationException(armada)));
    }

    @Test
    void elContenedorResponde401Y403ComoProblemDetails() throws Exception {
        String cuerpo401 = servletCon(401);
        assertEquals("about:blank", campoTexto(cuerpo401, "type"));
        assertEquals("Unauthorized", campoTexto(cuerpo401, "title"));
        assertEquals(401, campoNumero(cuerpo401, "status"));
        assertEquals(ErrorDeSeguridadServlet.MENSAJE_401, campoTexto(cuerpo401, "detail"));
        assertEquals(ErrorDeSeguridadServlet.MENSAJE_401, campoTexto(cuerpo401, "error"));
        assertEquals("/api/usuarios/1", campoTexto(cuerpo401, "instance"));

        String cuerpo403 = servletCon(403);
        assertEquals("Forbidden", campoTexto(cuerpo403, "title"));
        assertEquals(403, campoNumero(cuerpo403, "status"));
        assertEquals(AccesoDenegadoMapper.MENSAJE, campoTexto(cuerpo403, "detail"));
        assertEquals(AccesoDenegadoMapper.MENSAJE, campoTexto(cuerpo403, "error"));
    }

    @Test
    void sinAtributoDeErrorElServletResponde404() throws Exception {
        String cuerpo = servletCon(null);

        assertEquals(404, campoNumero(cuerpo, "status"));
        assertFalse(campoTexto(cuerpo, "detail").isBlank());
    }

    private static String servletCon(Integer estado) throws Exception {
        HttpServletRequest pedido = mock(HttpServletRequest.class);
        HttpServletResponse respuesta = mock(HttpServletResponse.class);
        StringWriter cuerpo = new StringWriter();
        when(pedido.getAttribute(RequestDispatcher.ERROR_STATUS_CODE)).thenReturn(estado);
        when(pedido.getRequestURI()).thenReturn("/api/usuarios/1");
        when(respuesta.getWriter()).thenReturn(new PrintWriter(cuerpo));

        new ErrorDeSeguridadServlet().service(pedido, respuesta);

        if (estado != null) {
            verify(respuesta).setStatus(estado);
        }
        verify(respuesta).setContentType(ProblemDetails.CONTENT_TYPE);
        return cuerpo.toString();
    }

    private static String campoTexto(String json, String campo) {
        Matcher coincidencia = Pattern.compile("\"" + campo + "\":\"([^\"]*)\"").matcher(json);
        return coincidencia.find() ? coincidencia.group(1) : null;
    }

    private static int campoNumero(String json, String campo) {
        Matcher coincidencia = Pattern.compile("\"" + campo + "\":(\\d+)").matcher(json);
        return coincidencia.find() ? Integer.parseInt(coincidencia.group(1)) : -1;
    }
}
