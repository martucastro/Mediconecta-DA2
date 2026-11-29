package ar.edu.uade.da2.mediconecta.web;

import java.io.IOException;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Headers de seguridad en toda respuesta (SCRUM-153).
 *
 * dispatcherTypes incluye ERROR además de REQUEST, a proposito: los 401
 * y 403 que arma el contenedor (AutenticacionJwt sin token valido, o un
 * auth-constraint de web.xml sin el rol del caller) no pasan por la request
 * original. El contenedor nunca llega a invocar un recurso para ese pedido:
 * lo redirige internamente a ErrorDeSeguridadServlet (error-page en
 * web.xml), y eso es una dispatch ERROR, no REQUEST. Sin incluir ERROR acá,
 * esos dos códigos quedarían sin estos headers. El resto de los errores
 * (400/404/409/503 de Problem Details, incluido un 404 de una ruta de la
 * API inexistente) los arma JAX-RS dentro de la misma request original, así
 * que ya les alcanza con REQUEST.
 */
@WebFilter(urlPatterns = "/*", dispatcherTypes = { DispatcherType.REQUEST, DispatcherType.ERROR })
public class EncabezadosDeSeguridad extends HttpFilter {

    private static final long serialVersionUID = 1L;

    // 'unsafe-inline' solo en style-src: varios componentes de React usan
    // estilos en linea (style={{...}}), no <style> sueltos; CSP los trata
    // igual que un <style> y sin esto se rompe la UI. script-src se mantiene
    // estricto ('self' nada más) porque Vite no genera scripts en línea: todo
    // el JS sale de archivos con hash, del mismo origen.
    static final String CSP = "default-src 'self'; script-src 'self'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data:; "
            + "font-src 'self'; connect-src 'self'; object-src 'none'; "
            + "base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    // El frontend abre Jitsi en otra pestaña con <a target="_blank">, nunca en
    // un iframe propio: el origen de MediConecta nunca necesita camara,
    // microfono ni geolocalizacion, y tampoco cobra desde este origen.
    static final String PERMISSIONS_POLICY = "camera=(), microphone=(), geolocation=(), payment=()";

    @Override
    protected void doFilter(HttpServletRequest pedido, HttpServletResponse respuesta, FilterChain cadena)
            throws IOException, ServletException {
        respuesta.setHeader("X-Content-Type-Options", "nosniff");
        respuesta.setHeader("X-Frame-Options", "DENY");
        respuesta.setHeader("Referrer-Policy", "same-origin");
        respuesta.setHeader("Content-Security-Policy", CSP);
        respuesta.setHeader("Permissions-Policy", PERMISSIONS_POLICY);

        // Server y X-Powered-By NO se tocan aca a proposito: un setHeader(...,
        // "") deja la linea igual en la respuesta (vacia), y ZAP (regla 10037)
        // marca esos headers por su sola presencia, no por su valor. Undertow
        // no manda Server por defecto, y X-Powered-By se deshabilita de raiz
        // con /subsystem=undertow/servlet-container=default/setting=jsp,
        // atributo x-powered-by=false (deploy/mediconecta-setup.cli); asi la
        // linea nunca llega a existir, en vez de existir vacia.

        // Las respuestas de /api/* nunca se cachean: pueden traer datos de un
        // usuario autenticado, y un proxy o el propio navegador no tienen
        // forma de saber que son privadas si no se lo decimos.
        if (esApi(pedido)) {
            respuesta.setHeader("Cache-Control", "no-store");
        }

        cadena.doFilter(pedido, respuesta);
    }

    private static boolean esApi(HttpServletRequest pedido) {
        String ruta = pedido.getServletPath() + (pedido.getPathInfo() == null ? "" : pedido.getPathInfo());
        return (ruta + "/").startsWith("/api/");
    }
}
