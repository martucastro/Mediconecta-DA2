package ar.edu.uade.da2.mediconecta;

import java.io.IOException;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.core.Response;

/**
 * Cuerpo JSON para los 401 y 403 que arma el contenedor (SCRUM-132), en
 * formato Problem Details (RFC 9457) desde SCRUM-137.
 *
 * Esos rechazos no pasan por JAX-RS ni por sus mappers: los produce la capa
 * web antes de llegar al recurso (AutenticacionBasica con responseUnauthorized,
 * o un auth-constraint de web.xml que no incluye el rol del caller), y Undertow
 * respondia con su pagina HTML de error. web.xml manda aca esos dos codigos con
 * error-page. El despacho de error descarta solo el cuerpo: el encabezado
 * WWW-Authenticate que haya puesto AutenticacionBasica (o su ausencia, para el
 * SPA) llega igual al cliente.
 *
 * El cuerpo se concatena a mano, sin pasar por el Jsonb de JsonEstricto (este
 * servlet no es un recurso JAX-RS): los mensajes son constantes sin comillas,
 * no hace falta escaparlos, pero "instance" es el path del pedido, que pone
 * quien llama, asi que si se escapa.
 */
@WebServlet("/errores/seguridad")
public class ErrorDeSeguridadServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    static final String MENSAJE_401 = "Se requiere iniciar sesión con credenciales válidas.";

    @Override
    protected void service(HttpServletRequest pedido, HttpServletResponse respuesta) throws IOException {
        Object codigo = pedido.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        int estado;
        String mensaje;
        if (Integer.valueOf(HttpServletResponse.SC_UNAUTHORIZED).equals(codigo)) {
            estado = HttpServletResponse.SC_UNAUTHORIZED;
            mensaje = MENSAJE_401;
        } else if (Integer.valueOf(HttpServletResponse.SC_FORBIDDEN).equals(codigo)) {
            estado = HttpServletResponse.SC_FORBIDDEN;
            mensaje = AccesoDenegadoMapper.MENSAJE;
        } else {
            // Pedido directo a esta URL, sin un error que la haya traido.
            estado = HttpServletResponse.SC_NOT_FOUND;
            mensaje = "No existe el recurso pedido.";
        }

        respuesta.setStatus(estado);
        respuesta.setContentType(ProblemDetails.CONTENT_TYPE);
        respuesta.setCharacterEncoding("UTF-8");
        String titulo = Response.Status.fromStatusCode(estado).getReasonPhrase();
        respuesta.getWriter().write("{\"type\":\"about:blank\""
                + ",\"title\":\"" + titulo + "\""
                + ",\"status\":" + estado
                + ",\"detail\":\"" + mensaje + "\""
                + ",\"instance\":\"" + escaparJson(pedido.getRequestURI()) + "\""
                + ",\"error\":\"" + mensaje + "\"}");
    }

    /** Escapa comillas, barras invertidas y controles para que el valor entre como string JSON valido. */
    private static String escaparJson(String valor) {
        StringBuilder escapado = new StringBuilder(valor.length());
        for (int i = 0; i < valor.length(); i++) {
            char caracter = valor.charAt(i);
            switch (caracter) {
                case '"' -> escapado.append("\\\"");
                case '\\' -> escapado.append("\\\\");
                case '\n' -> escapado.append("\\n");
                case '\r' -> escapado.append("\\r");
                case '\t' -> escapado.append("\\t");
                default -> {
                    if (caracter < 0x20) {
                        escapado.append(String.format("\\u%04x", (int) caracter));
                    } else {
                        escapado.append(caracter);
                    }
                }
            }
        }
        return escapado.toString();
    }
}
