package ar.edu.uade.da2.mediconecta.turnos.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.JsonEstricto;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import jakarta.json.bind.Jsonb;

/**
 * El JSON de TurnoDTO es el contrato con el frontend (turnoEnHold.ts). Los
 * textos esperados son los que producia la clase con getters antes de pasarla
 * a record: mismos nombres, orden alfabetico de JSON-B y sin los null. Se
 * serializa con el mismo Jsonb que usa JAX-RS (JsonEstricto).
 */
class TurnoDTOJsonTest {

    private final Jsonb jsonb = new JsonEstricto().getContext(TurnoDTO.class);

    @Test
    void unTurnoCompletoSeSerializaIgualQueAntes() {
        Usuario profesional = new Usuario("Dra. Ana Gómez", "ana@mediconecta.com", "PROFESIONAL", "hash");
        profesional.setId(2L);
        Usuario paciente = new Usuario("Juan Pérez", "juan@mediconecta.com", "PACIENTE", "hash");
        paciente.setId(1L);
        Turno turno = new Turno(profesional, LocalDateTime.of(2026, 12, 1, 10, 30),
                ModalidadTurno.PRESENCIAL, "Consultorio 3");
        turno.setId(15L);
        turno.setPaciente(paciente);
        turno.reservar();
        turno.setInicioHold(LocalDateTime.of(2026, 11, 29, 9, 0, 5));
        turno.setCoberturaAutorizada(true);
        turno.setCoberturaPorcentaje(new BigDecimal("70.00"));
        turno.setCopago(new BigDecimal("3500.00"));
        turno.setNumeroAutorizacion("AUT-123");
        turno.setCoberturaPendiente(true);

        assertEquals("{\"coberturaAutorizada\":true,\"coberturaPendiente\":true,"
                + "\"coberturaPorcentaje\":70.00,\"consultorio\":\"Consultorio 3\",\"copago\":3500.00,"
                + "\"estado\":\"EN_HOLD\",\"fechaHora\":\"2026-12-01T10:30:00\",\"id\":15,"
                + "\"inicioHold\":\"2026-11-29T09:00:05\",\"modalidad\":\"PRESENCIAL\","
                + "\"numeroAutorizacion\":\"AUT-123\",\"pacienteId\":1,\"pacienteNombre\":\"Juan Pérez\","
                + "\"profesionalId\":2,\"profesionalNombre\":\"Dra. Ana Gómez\"}",
                jsonb.toJson(new TurnoDTO(turno)));
    }

    @Test
    void unaFranjaLibreOmiteLosNull() {
        Usuario profesional = new Usuario("Dr. Luis Paz", "luis@mediconecta.com", "PROFESIONAL", "hash");
        profesional.setId(4L);
        Turno turno = new Turno(profesional, LocalDateTime.of(2026, 12, 2, 8, 0),
                ModalidadTurno.TELEMEDICINA, null);
        turno.setId(16L);

        assertEquals("{\"coberturaPendiente\":false,\"estado\":\"DISPONIBLE\","
                + "\"fechaHora\":\"2026-12-02T08:00:00\",\"id\":16,\"modalidad\":\"TELEMEDICINA\","
                + "\"profesionalId\":4,\"profesionalNombre\":\"Dr. Luis Paz\"}",
                jsonb.toJson(new TurnoDTO(turno)));
    }

    @Test
    void unTurnoVacioSoloLlevaLaCoberturaPendiente() {
        Turno turno = new Turno();
        turno.setModalidad(null);

        assertEquals("{\"coberturaPendiente\":false}", jsonb.toJson(new TurnoDTO(turno)));
    }

    @Test
    void laVersionDelEtagViajaComoPropiedadVersion() {
        TurnoDTO dto = new TurnoDTO(null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, 3L, false);

        assertEquals("{\"coberturaPendiente\":false,\"version\":3}", jsonb.toJson(dto));
    }
}
