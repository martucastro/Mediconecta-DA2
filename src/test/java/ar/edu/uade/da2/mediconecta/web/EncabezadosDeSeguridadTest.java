package ar.edu.uade.da2.mediconecta.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * SCRUM-153: headers de seguridad en toda respuesta, incluidos los 401/403
 * que arma el contenedor (dispatch ERROR, no REQUEST).
 */
class EncabezadosDeSeguridadTest {

    private final EncabezadosDeSeguridad filtro = new EncabezadosDeSeguridad();
    private final HttpServletResponse respuesta = mock(HttpServletResponse.class);
    private final FilterChain cadena = mock(FilterChain.class);

    private static HttpServletRequest pedido(String servletPath, String pathInfo) {
        HttpServletRequest pedido = mock(HttpServletRequest.class);
        when(pedido.getServletPath()).thenReturn(servletPath);
        when(pedido.getPathInfo()).thenReturn(pathInfo);
        return pedido;
    }

    @Test
    void agregaLosHeadersBasicosYSigueLaCadena() throws Exception {
        HttpServletRequest pedido = pedido("/home", null);

        filtro.doFilter(pedido, respuesta, cadena);

        verify(respuesta).setHeader("X-Content-Type-Options", "nosniff");
        verify(respuesta).setHeader("X-Frame-Options", "DENY");
        verify(respuesta).setHeader("Referrer-Policy", "same-origin");
        verify(respuesta).setHeader("Content-Security-Policy", EncabezadosDeSeguridad.CSP);
        verify(respuesta).setHeader("Permissions-Policy", EncabezadosDeSeguridad.PERMISSIONS_POLICY);
        verify(cadena).doFilter(pedido, respuesta);
    }

    @Test
    void laPermissionsPolicyNiegaCamaraMicrofonoGeolocalizacionYPago() {
        // Jitsi se abre en otra pestaña con <a target="_blank">, nunca en un
        // iframe propio: este origen no necesita ninguno de los cuatro.
        assertTrue(EncabezadosDeSeguridad.PERMISSIONS_POLICY.contains("camera=()"));
        assertTrue(EncabezadosDeSeguridad.PERMISSIONS_POLICY.contains("microphone=()"));
        assertTrue(EncabezadosDeSeguridad.PERMISSIONS_POLICY.contains("geolocation=()"));
        assertTrue(EncabezadosDeSeguridad.PERMISSIONS_POLICY.contains("payment=()"));
    }

    @Test
    void laCspPermiteEstilosEnLineaPeroNoScriptsEnLinea() {
        // 'unsafe-inline' solo en style-src (React usa style={{...}}); script-src
        // se mantiene estricto porque Vite no genera scripts en linea.
        assertTrue(EncabezadosDeSeguridad.CSP.contains("style-src 'self' 'unsafe-inline'"));
        assertTrue(EncabezadosDeSeguridad.CSP.contains("script-src 'self';"));
        assertFalse(EncabezadosDeSeguridad.CSP.contains("script-src 'self' 'unsafe-inline'"));
    }

    @Test
    void noTocaServerNiXPoweredBy() throws Exception {
        // setHeader(..., "") deja la linea en la respuesta igual, vacia, y
        // ZAP (regla 10037) marca estos dos por su sola presencia. Que el
        // filtro no los toque es lo correcto: Undertow no manda Server por
        // defecto, y X-Powered-By se deshabilita de raiz con
        // deploy/mediconecta-setup.cli (setting=jsp, x-powered-by=false), asi
        // la linea nunca llega a existir.
        filtro.doFilter(pedido("/home", null), respuesta, cadena);

        verify(respuesta, never()).setHeader(eq("Server"), anyString());
        verify(respuesta, never()).setHeader(eq("X-Powered-By"), anyString());
    }

    @ParameterizedTest
    @CsvSource({
            "/api, /turnos/mios",
            "/api, /usuarios/login",
            "/api,",
    })
    void laApiLlevaCacheControlNoStore(String servletPath, String pathInfo) throws Exception {
        filtro.doFilter(pedido(servletPath, pathInfo), respuesta, cadena);

        verify(respuesta).setHeader("Cache-Control", "no-store");
    }

    @ParameterizedTest
    @CsvSource({
            "/home,",
            "/legado/obrasocial,",
            "/assets/logo.svg,",
            "/errores/seguridad,",
    })
    void fueraDeLaApiNoLlevaCacheControl(String servletPath, String pathInfo) throws Exception {
        filtro.doFilter(pedido(servletPath, pathInfo), respuesta, cadena);

        verify(respuesta, never()).setHeader(eq("Cache-Control"), anyString());
    }

    @Test
    void elFiltroSeAplicaTambienALaDispatchError() {
        // Los 401/403 del contenedor (AutenticacionJwt, un auth-constraint de
        // web.xml) redirigen internamente a ErrorDeSeguridadServlet: eso es una
        // dispatch ERROR, no la REQUEST original. Sin este tipo en la
        // anotacion, esos dos codigos quedarian sin los headers de este filtro.
        WebFilter anotacion = EncabezadosDeSeguridad.class.getAnnotation(WebFilter.class);
        List<DispatcherType> tipos = Arrays.asList(anotacion.dispatcherTypes());

        assertTrue(tipos.contains(DispatcherType.REQUEST));
        assertTrue(tipos.contains(DispatcherType.ERROR));
    }
}
