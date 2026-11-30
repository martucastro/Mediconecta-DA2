package ar.edu.uade.da2.mediconecta.facturacion.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import ar.edu.uade.da2.mediconecta.facturacion.datos.EstadoReclamo;
import ar.edu.uade.da2.mediconecta.facturacion.datos.Reclamo;

class ReclamoDTOTest {

    @Test
    void copiaCadaCampoDelReclamo() {
        LocalDateTime creado = LocalDateTime.of(2026, 11, 1, 9, 0);
        LocalDateTime actualizado = LocalDateTime.of(2026, 11, 2, 18, 45);
        Reclamo reclamo = new Reclamo();
        reclamo.setTurnoId(4L);
        reclamo.setPacienteId(1L);
        reclamo.setNumeroAutorizacion("AUT-4");
        reclamo.setCoberturaPorcentaje(new BigDecimal("70.00"));
        reclamo.setId(40L);
        reclamo.setMonto(new BigDecimal("4200.00"));
        reclamo.setEstado(EstadoReclamo.ENVIADO);
        reclamo.setIntentos(2);
        reclamo.setUltimoError("timeout");
        reclamo.setNumeroPresentacion("PRES-9");
        reclamo.setCreadoEn(creado);
        reclamo.setActualizadoEn(actualizado);

        ReclamoDTO dto = ReclamoDTO.de(reclamo);

        assertEquals(40L, dto.id());
        assertEquals(4L, dto.turnoId());
        assertEquals(1L, dto.pacienteId());
        assertEquals("AUT-4", dto.numeroAutorizacion());
        assertEquals(new BigDecimal("70.00"), dto.coberturaPorcentaje());
        assertEquals(new BigDecimal("4200.00"), dto.monto());
        assertEquals(EstadoReclamo.ENVIADO, dto.estado());
        assertEquals(2, dto.intentos());
        assertEquals("timeout", dto.ultimoError());
        assertEquals("PRES-9", dto.numeroPresentacion());
        assertEquals(creado, dto.creadoEn());
        assertEquals(actualizado, dto.actualizadoEn());
    }

    @Test
    void unReclamoVacioDaUnaVistaConTodoNull() {
        assertEquals(new ReclamoDTO(null, null, null, null, null, null, null, null, null, null, null, null),
                ReclamoDTO.de(new Reclamo()));
    }

    @Test
    void unReclamoNuevoQuedaPendienteSinIntentosNiMonto() {
        ReclamoDTO dto = ReclamoDTO.de(new Reclamo(4L, 1L, "AUT-4", null));

        assertEquals(EstadoReclamo.PENDIENTE, dto.estado());
        assertEquals(0, dto.intentos());
        assertNull(dto.monto());
        assertNull(dto.coberturaPorcentaje());
        assertEquals(dto.creadoEn(), dto.actualizadoEn());
    }

    @ParameterizedTest
    @EnumSource(EstadoReclamo.class)
    void conservaCadaEstado(EstadoReclamo estado) {
        Reclamo reclamo = new Reclamo();
        reclamo.setEstado(estado);

        assertEquals(estado, ReclamoDTO.de(reclamo).estado());
    }
}
