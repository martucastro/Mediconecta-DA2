package ar.edu.uade.da2.mediconecta.historiaclinica.presentacion;

import ar.edu.uade.da2.mediconecta.historiaclinica.datos.HistoriaClinica;

import java.time.LocalDateTime;
import java.util.List;

public record HistoriaClinicaDTO(Long id, Long pacienteId, LocalDateTime fechaCreacion,
                                 List<EntradaClinicaDTO> entradas) {

    public HistoriaClinicaDTO(HistoriaClinica historia) {
        this(historia.getId(), historia.getPacienteId(), historia.getFechaCreacion(),
                historia.getEntradas().stream().map(EntradaClinicaDTO::desde).toList());
    }
}
