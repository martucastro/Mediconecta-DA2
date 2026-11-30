package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import java.util.Set;

import ar.edu.uade.da2.mediconecta.usuarios.negocio.TokenJwt;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.TokenJwt.ClaimsJwt;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.security.enterprise.AuthenticationException;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.CallerPrincipal;
import jakarta.security.enterprise.authentication.mechanism.http.HttpAuthenticationMechanism;
import jakarta.security.enterprise.authentication.mechanism.http.HttpMessageContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Mecanismo de autenticación por JWT (SCRUM-145), reemplaza a
 * AutenticacionBasica.
 *
 * Lee "Authorization: Bearer &lt;token&gt;", y TokenJwt.verificar hace todo
 * el trabajo criptográfico (firma, algoritmo, vencimiento). No hay
 * IdentityStoreHandler ni consulta a la base en este camino: la firma y el
 * vencimiento ya certifican la identidad, así que notifyContainerAboutLogin
 * se llama directo con el principal y el rol que trae el token, sin
 * ConfiguracionDeSeguridad (que se borró con esta tarjeta).
 *
 * El resto del comportamiento replica a AutenticacionBasica a propósito: un
 * token válido notifica el login al contenedor sin importar si el recurso
 * está protegido; un token ausente o inválido solo da 401 si el recurso lo
 * está, y si no, se deja pasar el pedido (doNothing) para que un endpoint
 * público (el registro, el login, /turnos?profesionalId=) no dependa de
 * tener sesión. Igual que antes, WWW-Authenticate se omite en los pedidos
 * marcados por el SPA con X-Requested-With: XMLHttpRequest (ver
 * frontend/src/api.ts): sin eso el navegador muestra su popup nativo antes
 * de que el fetch pueda manejar la respuesta. Para cualquier otro cliente
 * (curl, Postman), WWW-Authenticate dice "Bearer" en vez de "Basic".
 *
 * @RolesAllowed y los auth-constraint de web.xml no cambian: siguen
 * decidiendo con el grupo que se publique, sin saber cómo se estableció.
 */
@ApplicationScoped
public class AutenticacionJwt implements HttpAuthenticationMechanism {

    private static final String REALM = "MediConecta";
    private static final String ENCABEZADO_AUTORIZACION = "Authorization";
    private static final String PREFIJO_BEARER = "Bearer ";
    private static final String ENCABEZADO_PEDIDO_AJAX = "X-Requested-With";
    private static final String VALOR_PEDIDO_AJAX = "XMLHttpRequest";

    private final TokenJwt tokenJwt;

    @Inject
    public AutenticacionJwt(TokenJwt tokenJwt) {
        this.tokenJwt = tokenJwt;
    }

    // El proxy del alcance de aplicacion necesita un constructor sin argumentos; no atiende pedidos.
    protected AutenticacionJwt() {
        this(null);
    }

    @Override
    public AuthenticationStatus validateRequest(HttpServletRequest request, HttpServletResponse response,
            HttpMessageContext httpMessageContext) throws AuthenticationException {

        String token = tokenDe(request);
        if (token != null) {
            var claims = tokenJwt.verificar(token);
            if (claims.isPresent()) {
                ClaimsJwt c = claims.get();
                return httpMessageContext.notifyContainerAboutLogin(
                        new CallerPrincipal(c.email()), Set.of(c.rol()));
            }
        }

        if (!httpMessageContext.isProtected()) {
            return httpMessageContext.doNothing();
        }
        if (!esPedidoAjax(request)) {
            response.setHeader("WWW-Authenticate", PREFIJO_BEARER.trim() + " realm=\"" + REALM + "\"");
        }
        return httpMessageContext.responseUnauthorized();
    }

    private boolean esPedidoAjax(HttpServletRequest request) {
        return VALOR_PEDIDO_AJAX.equals(request.getHeader(ENCABEZADO_PEDIDO_AJAX));
    }

    /** El token del encabezado Authorization: Bearer, o null ante cualquier ausencia o malformación. */
    private String tokenDe(HttpServletRequest request) {
        String encabezado = request.getHeader(ENCABEZADO_AUTORIZACION);
        if (encabezado == null || !encabezado.regionMatches(true, 0, PREFIJO_BEARER, 0, PREFIJO_BEARER.length())) {
            return null;
        }
        String token = encabezado.substring(PREFIJO_BEARER.length()).trim();
        return token.isEmpty() ? null : token;
    }
}
