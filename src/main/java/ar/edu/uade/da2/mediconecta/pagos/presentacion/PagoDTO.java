package ar.edu.uade.da2.mediconecta.pagos.presentacion;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import ar.edu.uade.da2.mediconecta.pagos.datos.EstadoPago;
import ar.edu.uade.da2.mediconecta.pagos.datos.Pago;

/**
 * Vista de salida de un pago. No expone la entidad JPA directamente al cliente.
 * Record: JSON-B la serializa igual que la clase con getters que reemplaza
 * (mismos nombres, orden alfabetico, sin los null).
 */
public record PagoDTO(Long id, Long turnoId, BigDecimal monto, String moneda, EstadoPago estado,
        String idTransaccionExterna, LocalDateTime fecha) {

    public static PagoDTO de(Pago pago) {
        return new PagoDTO(pago.getId(), pago.getTurnoId(), pago.getMonto(), pago.getMoneda(),
                pago.getEstado(), pago.getIdTransaccionExterna(), pago.getFecha());
    }
}
