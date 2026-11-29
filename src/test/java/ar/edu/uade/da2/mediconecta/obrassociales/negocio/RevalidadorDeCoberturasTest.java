package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoTestSupport;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import jakarta.ejb.Schedule;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;

/** SCRUM-146: el proceso en segundo plano que completa las coberturas pendientes. */
@ExtendWith(MockitoExtension.class)
class RevalidadorDeCoberturasTest {

    @Mock
    private ServicioDeTurnosLocal servicioDeTurnos;
    @Mock
    private ServicioDeObrasSocialesLocal obrasSociales;

    @InjectMocks
    private RevalidadorDeCoberturas revalidador;

    @Test
    void conElLegadoDeVueltaRevalidaCadaTurnoPendiente() {
        when(servicioDeTurnos.listarConCoberturaPendiente()).thenReturn(List.of(
                turno(1L, 10L, ModalidadTurno.PRESENCIAL), turno(2L, 11L, ModalidadTurno.TELEMEDICINA)));

        revalidador.revalidarPendientes();

        verify(obrasSociales).revalidarCobertura(1L, 10L, Prestacion.CONSULTA);
        verify(obrasSociales).revalidarCobertura(2L, 11L, Prestacion.TELECONSULTA);
    }

    @Test
    void conElLegadoTodaviaCaidoCortaLaPasadaEnElPrimerFallo() {
        when(servicioDeTurnos.listarConCoberturaPendiente()).thenReturn(List.of(
                turno(1L, 10L, ModalidadTurno.PRESENCIAL), turno(2L, 11L, ModalidadTurno.PRESENCIAL)));
        when(obrasSociales.revalidarCobertura(1L, 10L, Prestacion.CONSULTA))
                .thenThrow(new ObraSocialNoDisponibleException("sigue caido"));

        revalidador.revalidarPendientes();

        verify(obrasSociales, never()).revalidarCobertura(2L, 11L, Prestacion.CONSULTA);
    }

    @Test
    void unTurnoQueFallaPorOtroMotivoNoImpideRevalidarLosDemas() {
        when(servicioDeTurnos.listarConCoberturaPendiente()).thenReturn(List.of(
                turno(1L, 10L, ModalidadTurno.PRESENCIAL), turno(2L, 11L, ModalidadTurno.PRESENCIAL)));
        when(obrasSociales.revalidarCobertura(1L, 10L, Prestacion.CONSULTA))
                .thenThrow(new IllegalStateException("dato roto"));

        revalidador.revalidarPendientes();

        verify(obrasSociales).revalidarCobertura(2L, 11L, Prestacion.CONSULTA);
    }

    @Test
    void sinPendientesNoLlamaALaObraSocial() {
        when(servicioDeTurnos.listarConCoberturaPendiente()).thenReturn(List.of());

        revalidador.revalidarPendientes();

        verify(obrasSociales, never()).revalidarCobertura(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void estaProgramadoCadaDiezSegundosYNoLlamaAlLegadoDentroDeUnaTransaccion() throws Exception {
        var metodo = RevalidadorDeCoberturas.class.getMethod("revalidarPendientes");

        Schedule programacion = metodo.getAnnotation(Schedule.class);
        assertNotNull(programacion);
        assertEquals("*/10", programacion.second());
        assertEquals(false, programacion.persistent());
        assertEquals(TransactionAttributeType.NOT_SUPPORTED,
                metodo.getAnnotation(TransactionAttribute.class).value());
    }

    private static Turno turno(Long id, Long pacienteId, ModalidadTurno modalidad) {
        Usuario paciente = new Usuario("Paciente", "p" + pacienteId + "@mediconecta.com", "PACIENTE", "hash");
        paciente.setId(pacienteId);
        Turno turno = new Turno(null, LocalDateTime.now().plusDays(1), modalidad, null);
        turno.setId(id);
        turno.setPaciente(paciente);
        TurnoTestSupport.forzarEstado(turno, EstadoTurno.EN_HOLD);
        turno.setCoberturaPendiente(true);
        return turno;
    }
}
