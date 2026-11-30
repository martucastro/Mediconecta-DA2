package ar.edu.uade.da2.mediconecta.pagos.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.ProblemDetails;
import ar.edu.uade.da2.mediconecta.pagos.datos.EstadoPago;
import ar.edu.uade.da2.mediconecta.pagos.datos.Pago;
import ar.edu.uade.da2.mediconecta.pagos.negocio.ServicioDePagosLocal;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * SCRUM-132: un pago inexistente es 404 tanto en GET /pagos/{id} como en
 * PUT /pagos/{id}/reembolso (antes el PUT respondia 400). SCRUM-137: el
 * cuerpo es Problem Details.
 */
@ExtendWith(MockitoExtension.class)
class PagosResourceTest {

    @Mock
    private ServicioDePagosLocal servicio;

    @Mock
    private UriInfo uriInfo;

    private PagosResource recurso;

    @BeforeEach
    void crearRecurso() {
        recurso = new PagosResource(servicio, uriInfo);
    }

    @Test
    void reembolsarUnPagoInexistenteEs404ComoConsultarlo() {
        when(servicio.consultarPago(99L)).thenReturn(null);
        when(uriInfo.getPath()).thenReturn("pagos/99");

        Response consulta = recurso.consultar(99L);
        Response reembolso = recurso.reembolsar(99L);

        assertEquals(404, consulta.getStatus());
        assertEquals(404, reembolso.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, reembolso.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) reembolso.getEntity();
        assertEquals("Not Found", cuerpo.get("title"));
        assertEquals(404, cuerpo.get("status"));
        assertEquals("No existe un pago con id 99.", cuerpo.get("detail"));
        assertEquals("No existe un pago con id 99.", cuerpo.get("error"));
        assertEquals("/pagos/99", cuerpo.get("instance"));
        verify(servicio, never()).reembolsar(anyLong());
    }

    @Test
    void consultarUnPagoExistenteDevuelve200ConSuVista() {
        when(servicio.consultarPago(5L)).thenReturn(pago(5L, EstadoPago.APROBADO, "tx-5"));

        Response respuesta = recurso.consultar(5L);

        assertEquals(200, respuesta.getStatus());
        PagoDTO dto = (PagoDTO) respuesta.getEntity();
        assertEquals(5L, dto.id());
        assertEquals(EstadoPago.APROBADO, dto.estado());
        assertEquals("tx-5", dto.idTransaccionExterna());
    }

    @Test
    void listarPorTurnoPasaElQueryParamYMapeaCadaPago() {
        when(servicio.listarPorTurno(7L)).thenReturn(List.of(
                pago(1L, EstadoPago.RECHAZADO, null), pago(2L, EstadoPago.APROBADO, "tx-2")));

        Response respuesta = recurso.listarPorTurno(7L);

        assertEquals(200, respuesta.getStatus());
        @SuppressWarnings("unchecked")
        List<PagoDTO> salida = (List<PagoDTO>) respuesta.getEntity();
        assertEquals(List.of(1L, 2L), salida.stream().map(PagoDTO::id).toList());
        assertEquals(List.of(EstadoPago.RECHAZADO, EstadoPago.APROBADO),
                salida.stream().map(PagoDTO::estado).toList());
    }

    @Test
    void listarUnTurnoSinPagosDevuelveUnaListaVacia() {
        when(servicio.listarPorTurno(8L)).thenReturn(List.of());

        Response respuesta = recurso.listarPorTurno(8L);

        assertEquals(200, respuesta.getStatus());
        assertEquals(List.of(), respuesta.getEntity());
    }

    @Test
    void reembolsarUnPagoExistenteDevuelveElPagoReembolsado() {
        when(servicio.consultarPago(5L)).thenReturn(pago(5L, EstadoPago.APROBADO, "tx-5"));
        Pago reembolsado = pago(5L, EstadoPago.REEMBOLSADO, "tx-5");
        when(servicio.reembolsar(5L)).thenReturn(reembolsado);

        Response respuesta = recurso.reembolsar(5L);

        assertEquals(200, respuesta.getStatus());
        assertEquals(PagoDTO.de(reembolsado), respuesta.getEntity());
        assertSame(EstadoPago.REEMBOLSADO, ((PagoDTO) respuesta.getEntity()).estado());
    }

    @Test
    void conElConstructorDelContenedorUnPagoInexistenteEs404SinInstance() {
        // Sin pedido HTTP no hay UriInfo: el Problem Details sale sin "instance".
        when(servicio.consultarPago(99L)).thenReturn(null);

        Response respuesta = new PagosResource(servicio).consultar(99L);

        assertEquals(404, respuesta.getStatus());
        assertFalse(((Map<?, ?>) respuesta.getEntity()).containsKey("instance"));
    }

    @Test
    void elConstructorDelProxyNoTieneServicio() {
        PagosResource proxy = new PagosResource();

        assertThrows(NullPointerException.class, () -> proxy.consultar(1L));
    }

    private static Pago pago(Long id, EstadoPago estado, String idTransaccion) {
        Pago pago = new Pago(7L, new BigDecimal("6000.00"), "ARS");
        pago.setId(id);
        pago.setEstado(estado);
        pago.setIdTransaccionExterna(idTransaccion);
        return pago;
    }
}
