package ar.edu.uade.da2.mediconecta.telemedicina.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.net.SocketTimeoutException;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * La traduccion de la respuesta del proveedor al dominio y el camino de
 * crearSala con un Client doble (como PasarelaDePagoRestClientTest): el
 * classpath de test no trae una implementacion del cliente JAX-RS ni JSON-B.
 * La llamada HTTP en si se verifica contra el servidor desplegado
 * (deploy/smoke-test.sh).
 */
class ProveedorDeVideoRestClientTest {

    @Test
    void elAnfitrionEsElProfesionalYElInvitadoElPaciente() {
        SalaDeVideo sala = ProveedorDeVideoRestClient.traducir(respuesta("r1", "host", "guest"));

        assertEquals("r1", sala.salaId());
        assertEquals("host", sala.enlaceProfesional());
        assertEquals("guest", sala.enlacePaciente());
    }

    @Test
    void unaRespuestaIncompletaEsUnaFallaDelProveedor() {
        assertThrows(ProveedorDeVideoNoDisponibleException.class,
                () -> ProveedorDeVideoRestClient.traducir(null));
        assertThrows(ProveedorDeVideoNoDisponibleException.class,
                () -> ProveedorDeVideoRestClient.traducir(respuesta("r1", "host", " ")));
        assertThrows(ProveedorDeVideoNoDisponibleException.class,
                () -> ProveedorDeVideoRestClient.traducir(respuesta(null, "host", "guest")));
    }

    @Test
    void unErrorDelClienteNoEsUnProveedorCaido() {
        // Un 4xx es un pedido que el proveedor entendio y no acepta: reintentar
        // no lo arregla, asi que no es un 503 con Retry-After sino un 409.
        for (int status : new int[] {400, 404, 409, 422}) {
            assertThrows(ConflictoDeNegocioException.class,
                    () -> ProveedorDeVideoRestClient.verificar(Response.status(status).build()),
                    "HTTP " + status);
        }
    }

    @Test
    void unErrorDelServidorSigueSiendoProveedorNoDisponible() {
        for (int status : new int[] {500, 503, 504}) {
            assertThrows(ProveedorDeVideoNoDisponibleException.class,
                    () -> ProveedorDeVideoRestClient.verificar(Response.status(status).build()),
                    "HTTP " + status);
        }
    }

    @Test
    void laUrlSeLeeEnCadaLlamadaParaCambiarlaSinRedesplegar() {
        String anterior = System.getProperty(ProveedorDeVideoRestClient.PROPIEDAD_URL);
        try {
            System.setProperty(ProveedorDeVideoRestClient.PROPIEDAD_URL, "http://127.0.0.1:1/salas");
            assertEquals("http://127.0.0.1:1/salas", ProveedorDeVideoRestClient.urlBase());
        } finally {
            if (anterior == null) {
                System.clearProperty(ProveedorDeVideoRestClient.PROPIEDAD_URL);
            } else {
                System.setProperty(ProveedorDeVideoRestClient.PROPIEDAD_URL, anterior);
            }
        }
    }

    private static SalaExternaResponse respuesta(String roomId, String hostUrl, String guestUrl) {
        return new SalaExternaResponse(roomId, hostUrl, guestUrl);
    }

    // ---- crearSala con un Client doble ----------------------------------------

    private static final LocalDateTime FECHA = LocalDateTime.of(2027, 3, 16, 10, 0);

    @Test
    void conUn200PideLaSalaDelTurnoYLaTraduce() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        Response ok = respuestaHttp(200, respuesta("r1", "https://v/r1#host", "https://v/r1#guest"));
        when(pedido.post(any())).thenReturn(ok);
        ProveedorDeVideoRestClient adaptador = conCliente(pedido);

        SalaDeVideo sala = adaptador.crearSala(7L, FECHA);

        assertEquals(new SalaDeVideo("r1", "https://v/r1#host", "https://v/r1#guest"), sala);
        @SuppressWarnings({ "unchecked", "rawtypes" })
        ArgumentCaptor<Entity<SalaExternaRequest>> cuerpo = (ArgumentCaptor) ArgumentCaptor.forClass(Entity.class);
        verify(pedido).post(cuerpo.capture());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, cuerpo.getValue().getMediaType());
        assertEquals(new SalaExternaRequest("turno-7", "2027-03-16T10:00"), cuerpo.getValue().getEntity());
        verify(ok).close();
    }

    @Test
    void sinFechaElPedidoViajaSinScheduledAt() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        Response ok = respuestaHttp(200, respuesta("r1", "h", "g"));
        when(pedido.post(any())).thenReturn(ok);
        ProveedorDeVideoRestClient adaptador = conCliente(pedido);

        adaptador.crearSala(7L, null);

        @SuppressWarnings({ "unchecked", "rawtypes" })
        ArgumentCaptor<Entity<SalaExternaRequest>> cuerpo = (ArgumentCaptor) ArgumentCaptor.forClass(Entity.class);
        verify(pedido).post(cuerpo.capture());
        assertNull(cuerpo.getValue().getEntity().scheduledAt());
    }

    @Test
    void unCuerpoVacioEsUnaFallaDelProveedor() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        Response ok = respuestaHttp(200, null);
        when(pedido.post(any())).thenReturn(ok);
        ProveedorDeVideoRestClient adaptador = conCliente(pedido);

        assertThrows(ProveedorDeVideoNoDisponibleException.class, () -> adaptador.crearSala(7L, FECHA));
    }

    @Test
    void unTimeoutEsUnProveedorNoDisponibleConLaCausa() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        ProcessingException timeout = new ProcessingException(new SocketTimeoutException("Read timed out"));
        when(pedido.post(any())).thenThrow(timeout);
        ProveedorDeVideoRestClient adaptador = conCliente(pedido);

        ProveedorDeVideoNoDisponibleException e = assertThrows(ProveedorDeVideoNoDisponibleException.class,
                () -> adaptador.crearSala(7L, FECHA));

        assertSame(timeout, e.getCause());
    }

    @Test
    void unRechazoDelProveedorEsUn409YNoAbreElCircuito() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        when(pedido.post(any())).thenAnswer(invocacion -> respuestaHttp(409, null));
        ProveedorDeVideoRestClient adaptador = conCliente(pedido);

        for (int i = 0; i < 5; i++) {
            assertThrows(ConflictoDeNegocioException.class, () -> adaptador.crearSala(7L, FECHA));
        }
        verify(pedido, times(5)).post(any());
    }

    @Test
    void conElProveedorCaidoElCircuitoSeAbreYFallaSinLlamarlo() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        when(pedido.post(any())).thenAnswer(invocacion -> respuestaHttp(503, null));
        ProveedorDeVideoRestClient adaptador = conCliente(pedido);

        for (int i = 0; i < 3; i++) {
            assertThrows(ProveedorDeVideoNoDisponibleException.class, () -> adaptador.crearSala(7L, FECHA));
        }
        // Circuito abierto: falla al instante, con la misma excepcion (503) y sin llamar.
        ProveedorDeVideoNoDisponibleException rapido = assertThrows(ProveedorDeVideoNoDisponibleException.class,
                () -> adaptador.crearSala(7L, FECHA));
        assertEquals("El proveedor de video no está disponible por el momento. Intentá de nuevo en unos segundos.",
                rapido.getMessage());
        verify(pedido, times(3)).post(any());
    }

    @Test
    void elClienteSeArmaUnaVezConTimeoutsCortosYSeCierraAlFinal() {
        // La sala se pide con el paciente esperando y el turno bloqueado: un
        // proveedor que no contesta tiene que ser un 503 rapido.
        ClientBuilder constructor = mock(ClientBuilder.class);
        Client cliente = mock(Client.class);
        when(constructor.connectTimeout(anyLong(), any())).thenReturn(constructor);
        when(constructor.readTimeout(anyLong(), any())).thenReturn(constructor);
        when(constructor.build()).thenReturn(cliente);
        ProveedorDeVideoRestClient adaptador = new ProveedorDeVideoRestClient();

        try (MockedStatic<ClientBuilder> estatico = mockStatic(ClientBuilder.class)) {
            estatico.when(ClientBuilder::newBuilder).thenReturn(constructor);
            adaptador.iniciar();
        }
        adaptador.cerrar();

        verify(constructor).connectTimeout(3, TimeUnit.SECONDS);
        verify(constructor).readTimeout(5, TimeUnit.SECONDS);
        verify(cliente).close();
    }

    // ---- eliminarSala (DEF-10) ----------------------------------------------

    @Test
    void eliminarSalaHaceDeleteSobreLaSalaYCierraLaRespuesta() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        Response sinContenido = respuestaHttp(204, null);
        when(pedido.delete()).thenReturn(sinContenido);
        WebTarget base = mock(WebTarget.class);
        ProveedorDeVideoRestClient adaptador = conClienteParaEliminar(base, pedido);

        adaptador.eliminarSala("MediConecta-r1");

        verify(base).path("MediConecta-r1");
        verify(pedido).delete();
        verify(sinContenido).close();
    }

    @Test
    void unaSalaQueElProveedorYaNoTieneCuentaComoEliminada() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        when(pedido.delete()).thenAnswer(invocacion -> respuestaHttp(404, null));
        ProveedorDeVideoRestClient adaptador = conClienteParaEliminar(mock(WebTarget.class), pedido);

        adaptador.eliminarSala("MediConecta-r1");

        verify(pedido).delete();
    }

    @Test
    void siElProveedorNoEliminaLaSalaEsProveedorNoDisponible() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        when(pedido.delete()).thenAnswer(invocacion -> respuestaHttp(503, null));
        ProveedorDeVideoRestClient adaptador = conClienteParaEliminar(mock(WebTarget.class), pedido);

        assertThrows(ProveedorDeVideoNoDisponibleException.class, () -> adaptador.eliminarSala("MediConecta-r1"));
    }

    @Test
    void unTimeoutAlEliminarEsProveedorNoDisponibleConLaCausa() throws Exception {
        Invocation.Builder pedido = mock(Invocation.Builder.class);
        ProcessingException timeout = new ProcessingException(new SocketTimeoutException("Read timed out"));
        when(pedido.delete()).thenThrow(timeout);
        ProveedorDeVideoRestClient adaptador = conClienteParaEliminar(mock(WebTarget.class), pedido);

        ProveedorDeVideoNoDisponibleException e = assertThrows(ProveedorDeVideoNoDisponibleException.class,
                () -> adaptador.eliminarSala("MediConecta-r1"));

        assertSame(timeout, e.getCause());
    }

    private static ProveedorDeVideoRestClient conClienteParaEliminar(WebTarget base, Invocation.Builder pedido)
            throws Exception {
        Client cliente = mock(Client.class);
        WebTarget sala = mock(WebTarget.class);
        when(cliente.target(anyString())).thenReturn(base);
        when(base.path(anyString())).thenReturn(sala);
        when(sala.request()).thenReturn(pedido);
        ProveedorDeVideoRestClient adaptador = new ProveedorDeVideoRestClient();
        inyectarCliente(adaptador, cliente);
        return adaptador;
    }

    private static Response respuestaHttp(int status, SalaExternaResponse cuerpo) {
        Response respuesta = mock(Response.class);
        when(respuesta.getStatus()).thenReturn(status);
        when(respuesta.getStatusInfo()).thenReturn(Response.Status.fromStatusCode(status));
        if (status == 200) {
            when(respuesta.readEntity(SalaExternaResponse.class)).thenReturn(cuerpo);
        }
        return respuesta;
    }

    /** El Client se arma en @PostConstruct; aca se reemplaza por un doble. */
    private static ProveedorDeVideoRestClient conCliente(Invocation.Builder pedido) throws Exception {
        Client cliente = mock(Client.class);
        WebTarget destino = mock(WebTarget.class);
        when(cliente.target(anyString())).thenReturn(destino);
        when(destino.request(MediaType.APPLICATION_JSON)).thenReturn(pedido);
        ProveedorDeVideoRestClient adaptador = new ProveedorDeVideoRestClient();
        inyectarCliente(adaptador, cliente);
        return adaptador;
    }

    private static void inyectarCliente(ProveedorDeVideoRestClient adaptador, Client cliente) throws Exception {
        Field campo = ProveedorDeVideoRestClient.class.getDeclaredField("cliente");
        campo.setAccessible(true);
        campo.set(adaptador, cliente);
    }
}
