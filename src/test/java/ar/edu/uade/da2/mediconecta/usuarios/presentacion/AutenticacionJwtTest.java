package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.usuarios.negocio.TokenJwt;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.TokenJwt.ClaimsJwt;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.CallerPrincipal;
import jakarta.security.enterprise.authentication.mechanism.http.HttpMessageContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * AutenticacionJwt reemplaza a AutenticacionBasica (SCRUM-145): un 401 contra
 * la API no debe disparar el popup nativo del navegador, y ahora la realm se
 * anuncia como Bearer. El resto del comportamiento (notificar login, proteger
 * recursos, doNothing en los demas casos) tiene que ser el mismo.
 */
@ExtendWith(MockitoExtension.class)
class AutenticacionJwtTest {

    private static final String REALM_ESPERADO = "Bearer realm=\"MediConecta\"";

    @Mock
    private TokenJwt tokenJwt;
    @Mock
    private HttpServletRequest request;
    @Mock
    private HttpServletResponse response;
    @Mock
    private HttpMessageContext contexto;

    @InjectMocks
    private AutenticacionJwt mecanismo;

    @BeforeEach
    void preparar() {
        // Por defecto no hay encabezado AJAX; cada test lo pisa si lo necesita.
        lenient().when(request.getHeader("X-Requested-With")).thenReturn(null);
    }

    @Test
    void unTokenValidoNotificaAlContenedorConElRolDelToken() throws Exception {
        when(request.getHeader("Authorization")).thenReturn("Bearer un.jwt.valido");
        when(tokenJwt.verificar("un.jwt.valido"))
                .thenReturn(Optional.of(new ClaimsJwt("paciente@mediconecta.com", "PACIENTE")));
        when(contexto.notifyContainerAboutLogin(any(CallerPrincipal.class), any(Set.class)))
                .thenReturn(AuthenticationStatus.SUCCESS);

        AuthenticationStatus resultado = mecanismo.validateRequest(request, response, contexto);

        assertEquals(AuthenticationStatus.SUCCESS, resultado);
        verify(contexto).notifyContainerAboutLogin(
                argThat((CallerPrincipal p) -> p.getName().equals("paciente@mediconecta.com")),
                eq(Set.of("PACIENTE")));
        verify(contexto, never()).responseUnauthorized();
        verify(response, never()).setHeader(any(), any());
    }

    @Test
    void elEsquemaBearerNoDistingueMayusculas() throws Exception {
        when(tokenJwt.verificar("un.jwt.valido"))
                .thenReturn(Optional.of(new ClaimsJwt("admin@mediconecta.com", "ADMINISTRADOR")));
        when(contexto.notifyContainerAboutLogin(any(CallerPrincipal.class), any()))
                .thenReturn(AuthenticationStatus.SUCCESS);

        for (String esquema : new String[] { "bearer ", "BEARER ", "BeArEr " }) {
            when(request.getHeader("Authorization")).thenReturn(esquema + "un.jwt.valido");
            assertEquals(AuthenticationStatus.SUCCESS, mecanismo.validateRequest(request, response, contexto),
                    esquema);
        }
    }

    @Test
    void sinTokenRecursoProtegidoSinAjax_devuelve401ConWwwAuthenticateBearer() throws Exception {
        when(request.getHeader("Authorization")).thenReturn(null);
        when(contexto.isProtected()).thenReturn(true);
        when(contexto.responseUnauthorized()).thenReturn(AuthenticationStatus.SEND_FAILURE);

        AuthenticationStatus resultado = mecanismo.validateRequest(request, response, contexto);

        assertEquals(AuthenticationStatus.SEND_FAILURE, resultado);
        verify(response).setHeader("WWW-Authenticate", REALM_ESPERADO);
    }

    @Test
    void sinTokenRecursoProtegidoConAjax_devuelve401SinWwwAuthenticate() throws Exception {
        when(request.getHeader("Authorization")).thenReturn(null);
        when(request.getHeader("X-Requested-With")).thenReturn("XMLHttpRequest");
        when(contexto.isProtected()).thenReturn(true);
        when(contexto.responseUnauthorized()).thenReturn(AuthenticationStatus.SEND_FAILURE);

        AuthenticationStatus resultado = mecanismo.validateRequest(request, response, contexto);

        assertEquals(AuthenticationStatus.SEND_FAILURE, resultado);
        verify(response, never()).setHeader(any(), any());
    }

    @Test
    void sinTokenRecursoNoProtegido_noHaceNada() throws Exception {
        when(request.getHeader("Authorization")).thenReturn(null);
        when(contexto.isProtected()).thenReturn(false);
        when(contexto.doNothing()).thenReturn(AuthenticationStatus.NOT_DONE);

        AuthenticationStatus resultado = mecanismo.validateRequest(request, response, contexto);

        assertEquals(AuthenticationStatus.NOT_DONE, resultado);
        verify(contexto, never()).responseUnauthorized();
    }

    @Test
    void unTokenVencidoOConFirmaAlteradaEsComoNoTenerToken() throws Exception {
        // TokenJwt ya distingue vencido de firma alterada de alg=none (TokenJwtTest);
        // para el mecanismo los tres son el mismo caso: verificar() da vacio.
        when(request.getHeader("Authorization")).thenReturn("Bearer un.jwt.invalido");
        when(tokenJwt.verificar("un.jwt.invalido")).thenReturn(Optional.empty());
        when(contexto.isProtected()).thenReturn(true);
        when(contexto.responseUnauthorized()).thenReturn(AuthenticationStatus.SEND_FAILURE);

        AuthenticationStatus resultado = mecanismo.validateRequest(request, response, contexto);

        assertEquals(AuthenticationStatus.SEND_FAILURE, resultado);
        verify(contexto, never()).notifyContainerAboutLogin(any(CallerPrincipal.class), any(Set.class));
    }

    @Test
    void unEncabezadoSinElPrefijoBearerSeTrataComoAusente() throws Exception {
        when(request.getHeader("Authorization")).thenReturn("un.jwt.sin.prefijo");
        when(contexto.isProtected()).thenReturn(false);
        when(contexto.doNothing()).thenReturn(AuthenticationStatus.NOT_DONE);

        AuthenticationStatus resultado = mecanismo.validateRequest(request, response, contexto);

        assertEquals(AuthenticationStatus.NOT_DONE, resultado);
        verify(tokenJwt, never()).verificar(any());
    }
}
