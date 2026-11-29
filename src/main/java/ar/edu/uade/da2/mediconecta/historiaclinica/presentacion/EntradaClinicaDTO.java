package ar.edu.uade.da2.mediconecta.historiaclinica.presentacion;

import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Antecedente;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Diagnostico;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.EntradaClinica;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Receta;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.TipoEntrada;

import java.time.LocalDateTime;

/**
 * Vista de salida de una entrada clínica. Aplana las tres subclases en una
 * única forma: los campos que no corresponden al tipo quedan nulos y JSON-B
 * no los serializa.
 */
public record EntradaClinicaDTO(
        Long id,
        TipoEntrada tipo,
        Long profesionalId,
        LocalDateTime fecha,
        String tipoAntecedente,
        String detalle,
        String codigoCIE10,
        String descripcion,
        String medicamento,
        String dosis,
        Integer diasTratamiento) {

    public static EntradaClinicaDTO desde(EntradaClinica entrada) {
        if (entrada instanceof Antecedente antecedente) {
            return new EntradaClinicaDTO(entrada.getId(), entrada.getTipo(), entrada.getProfesionalId(),
                    entrada.getFecha(), antecedente.getTipoAntecedente(), antecedente.getDetalle(),
                    null, null, null, null, null);
        }
        if (entrada instanceof Diagnostico diagnostico) {
            return new EntradaClinicaDTO(entrada.getId(), entrada.getTipo(), entrada.getProfesionalId(),
                    entrada.getFecha(), null, null, diagnostico.getCodigoCIE10(), diagnostico.getDescripcion(),
                    null, null, null);
        }
        if (entrada instanceof Receta receta) {
            return new EntradaClinicaDTO(entrada.getId(), entrada.getTipo(), entrada.getProfesionalId(),
                    entrada.getFecha(), null, null, null, null,
                    receta.getMedicamento(), receta.getDosis(), receta.getDiasTratamiento());
        }
        return new EntradaClinicaDTO(entrada.getId(), entrada.getTipo(), entrada.getProfesionalId(),
                entrada.getFecha(), null, null, null, null, null, null, null);
    }
}
