package ar.edu.uade.da2.mediconecta.pagos.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import ar.edu.uade.da2.mediconecta.pagos.datos.EstadoPago;
import ar.edu.uade.da2.mediconecta.pagos.datos.Pago;

class PagoDTOTest {

    @Test
    void copiaCadaCampoDelPago() {
        LocalDateTime fecha = LocalDateTime.of(2026, 11, 29, 10, 30);
        Pago pago = new Pago();
        pago.setTurnoId(7L);
        pago.setMonto(new BigDecimal("6000.00"));
        pago.setMoneda("ARS");
        pago.setId(3L);
        pago.setEstado(EstadoPago.APROBADO);
        pago.setIdTransaccionExterna("tx_abc");
        pago.setFecha(fecha);

        PagoDTO dto = PagoDTO.de(pago);

        assertEquals(3L, dto.id());
        assertEquals(7L, dto.turnoId());
        assertEquals(new BigDecimal("6000.00"), dto.monto());
        assertEquals("ARS", dto.moneda());
        assertEquals(EstadoPago.APROBADO, dto.estado());
        assertEquals("tx_abc", dto.idTransaccionExterna());
        assertEquals(fecha, dto.fecha());
    }

    @Test
    void unPagoVacioDaUnaVistaConTodoNull() {
        assertEquals(new PagoDTO(null, null, null, null, null, null, null), PagoDTO.de(new Pago()));
    }

    @Test
    void unPagoNuevoQuedaPendienteYSinTransaccion() {
        PagoDTO dto = PagoDTO.de(new Pago(1L, BigDecimal.TEN, "USD"));

        assertEquals(EstadoPago.PENDIENTE, dto.estado());
        assertNull(dto.idTransaccionExterna());
        assertNull(dto.id());
    }

    @ParameterizedTest
    @EnumSource(EstadoPago.class)
    void conservaCadaEstado(EstadoPago estado) {
        Pago pago = new Pago();
        pago.setEstado(estado);

        assertEquals(estado, PagoDTO.de(pago).estado());
    }
}
