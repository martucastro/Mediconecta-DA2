package ar.edu.uade.da2.mediconecta.turnos.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

class TurnoDTOTest {

    @Test
    void exponeModalidadConsultorioYCobertura() {
        Turno turno = new Turno(new Usuario("Dra. X", "p@m.com", "PROFESIONAL", "hash"),
                LocalDateTime.now().plusDays(1), ModalidadTurno.PRESENCIAL, "Consultorio 3");
        turno.setCoberturaAutorizada(true);
        turno.setCoberturaPorcentaje(new BigDecimal("70.00"));
        turno.setCopago(new BigDecimal("3500.00"));
        turno.setNumeroAutorizacion("AUT-123");

        TurnoDTO dto = new TurnoDTO(turno);

        assertEquals("PRESENCIAL", dto.modalidad());
        assertEquals("Consultorio 3", dto.consultorio());
        assertTrue(dto.coberturaAutorizada());
        assertEquals(new BigDecimal("70.00"), dto.coberturaPorcentaje());
        assertEquals(new BigDecimal("3500.00"), dto.copago());
        assertEquals("AUT-123", dto.numeroAutorizacion());
    }

    @Test
    void laCoberturaSinCompletarViajaVacia() {
        TurnoDTO dto = new TurnoDTO(new Turno(null, LocalDateTime.now().plusDays(1),
                ModalidadTurno.TELEMEDICINA, null));

        assertEquals("TELEMEDICINA", dto.modalidad());
        assertNull(dto.consultorio());
        assertNull(dto.coberturaAutorizada());
        assertNull(dto.copago());
    }

    @Test
    void laCoberturaPendienteViajaEnElDTO() {
        Turno turno = new Turno(null, LocalDateTime.now().plusDays(1), ModalidadTurno.PRESENCIAL, null);
        turno.setCoberturaPendiente(true);

        TurnoDTO dto = new TurnoDTO(turno);

        assertTrue(dto.coberturaPendiente());
        // El record es inmutable: una vez resuelta la cobertura, el DTO nuevo la lleva en false.
        turno.setCoberturaPendiente(false);
        assertEquals(false, new TurnoDTO(turno).coberturaPendiente());
        assertEquals(false, new TurnoDTO(new Turno()).coberturaPendiente());
    }

    @Test
    void copiaCadaCampoDelTurno() {
        Usuario profesional = usuario(2L, "Dra. Ana Gómez");
        Usuario paciente = usuario(1L, "Juan Pérez");
        LocalDateTime fechaHora = LocalDateTime.of(2026, 12, 1, 10, 30);
        LocalDateTime inicioHold = LocalDateTime.of(2026, 11, 29, 9, 0);
        Turno turno = new Turno();
        turno.setId(15L);
        turno.setProfesional(profesional);
        turno.setFechaHora(fechaHora);
        turno.setModalidad(ModalidadTurno.TELEMEDICINA);
        turno.setConsultorio("Sala virtual");
        turno.setPaciente(paciente);
        turno.setInicioHold(inicioHold);
        turno.setCoberturaAutorizada(false);
        turno.setCoberturaPorcentaje(BigDecimal.ZERO);
        turno.setCopago(new BigDecimal("12000.00"));
        turno.setNumeroAutorizacion("AUT-9");

        TurnoDTO dto = new TurnoDTO(turno);

        assertEquals(new TurnoDTO(15L, fechaHora, null, 2L, "Dra. Ana Gómez", 1L, "Juan Pérez",
                inicioHold, "TELEMEDICINA", "Sala virtual", false, BigDecimal.ZERO,
                new BigDecimal("12000.00"), "AUT-9", null, false), dto);
    }

    @Test
    void elEstadoViajaConElNombreDelEnumYLosUsuariosConIdYNombre() {
        Turno turno = new Turno(usuario(2L, "Dra. Ana Gómez"), LocalDateTime.now().plusDays(1));
        turno.setPaciente(usuario(1L, "Juan Pérez"));
        turno.reservar();

        TurnoDTO dto = new TurnoDTO(turno);

        assertEquals("EN_HOLD", dto.estado());
        assertEquals(2L, dto.profesionalId());
        assertEquals("Dra. Ana Gómez", dto.profesionalNombre());
        assertEquals(1L, dto.pacienteId());
        assertEquals("Juan Pérez", dto.pacienteNombre());
        assertEquals(turno.getInicioHold(), dto.inicioHold());
    }

    @Test
    void sinProfesionalNiPacienteNiModalidadLosCamposQuedanNull() {
        Turno turno = new Turno();
        turno.setModalidad(null);

        TurnoDTO dto = new TurnoDTO(turno);

        assertNull(dto.id());
        assertNull(dto.fechaHora());
        assertNull(dto.estado());
        assertNull(dto.profesionalId());
        assertNull(dto.profesionalNombre());
        assertNull(dto.pacienteId());
        assertNull(dto.pacienteNombre());
        assertNull(dto.inicioHold());
        assertNull(dto.modalidad());
        assertNull(dto.coberturaPorcentaje());
        assertNull(dto.numeroAutorizacion());
    }

    private static Usuario usuario(Long id, String nombre) {
        Usuario usuario = new Usuario(nombre, id + "@mediconecta.com", "PACIENTE", "hash");
        usuario.setId(id);
        return usuario;
    }
}
