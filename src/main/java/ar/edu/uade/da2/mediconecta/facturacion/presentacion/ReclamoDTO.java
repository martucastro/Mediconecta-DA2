package ar.edu.uade.da2.mediconecta.facturacion.presentacion;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import ar.edu.uade.da2.mediconecta.facturacion.datos.EstadoReclamo;
import ar.edu.uade.da2.mediconecta.facturacion.datos.Reclamo;

/**
 * Vista de salida de un reclamo. No expone la entidad JPA directamente al
 * cliente. Record: JSON-B la serializa igual que la clase con getters que
 * reemplaza (mismos nombres, orden alfabetico, sin los null).
 */
public record ReclamoDTO(Long id, Long turnoId, Long pacienteId, String numeroAutorizacion,
        BigDecimal coberturaPorcentaje, BigDecimal monto, EstadoReclamo estado, Integer intentos,
        String ultimoError, String numeroPresentacion, LocalDateTime creadoEn, LocalDateTime actualizadoEn) {

    public static ReclamoDTO de(Reclamo reclamo) {
        return new ReclamoDTO(reclamo.getId(), reclamo.getTurnoId(), reclamo.getPacienteId(),
                reclamo.getNumeroAutorizacion(), reclamo.getCoberturaPorcentaje(), reclamo.getMonto(),
                reclamo.getEstado(), reclamo.getIntentos(), reclamo.getUltimoError(),
                reclamo.getNumeroPresentacion(), reclamo.getCreadoEn(), reclamo.getActualizadoEn());
    }
}
