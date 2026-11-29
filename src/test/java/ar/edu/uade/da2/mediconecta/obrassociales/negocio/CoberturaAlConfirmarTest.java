package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoTestSupport;
import ar.edu.uade.da2.mediconecta.turnos.negocio.PuntosDeExtension;
import ar.edu.uade.da2.mediconecta.turnos.negocio.TurnoEnConfirmacion;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import jakarta.annotation.Priority;
import jakarta.transaction.Transactional;

/** SCRUM-146: antes de cobrar, la cobertura pendiente se revalida; no se cobra un copago provisorio. */
@ExtendWith(MockitoExtension.class)
class CoberturaAlConfirmarTest {

    private static final Long PACIENTE_ID = 3L;
    private static final Long TURNO_ID = 9L;

    @Mock
    private ServicioDeObrasSocialesLocal obrasSociales;

    @InjectMocks
    private CoberturaAlConfirmar observador;

    @Test
    void unTurnoConLaCoberturaValidadaNoLlamaALaObraSocial() {
        observador.alConfirmar(new TurnoEnConfirmacion(turno(false, ModalidadTurno.PRESENCIAL)));

        verify(obrasSociales, never()).revalidarCobertura(any(), any(), any());
    }

    @Test
    void unTurnoPendienteSeRevalidaConLaPrestacionDeSuModalidad() {
        Turno turno = turno(true, ModalidadTurno.TELEMEDICINA);
        when(obrasSociales.revalidarCobertura(TURNO_ID, PACIENTE_ID, Prestacion.TELECONSULTA)).thenAnswer(i -> {
            turno.setCoberturaPendiente(false);
            return true;
        });

        observador.alConfirmar(new TurnoEnConfirmacion(turno));

        verify(obrasSociales).revalidarCobertura(TURNO_ID, PACIENTE_ID, Prestacion.TELECONSULTA);
    }

    @Test
    void conLaObraSocialCaidaLaConfirmacionNoSigueYElMensajeDiceQueElTurnoSigueReservado() {
        Turno turno = turno(true, ModalidadTurno.PRESENCIAL);
        when(obrasSociales.revalidarCobertura(TURNO_ID, PACIENTE_ID, Prestacion.CONSULTA))
                .thenThrow(new ObraSocialNoDisponibleException("sin respuesta"));

        ObraSocialNoDisponibleException e = assertThrows(ObraSocialNoDisponibleException.class,
                () -> observador.alConfirmar(new TurnoEnConfirmacion(turno)));

        assertTrue(e.getMessage().contains("sigue reservado"));
        assertTrue(e.getMessage().contains("copago provisorio"));
    }

    @Test
    void siLaRevalidacionNoDejoElTurnoValidadoNoSeConfirma() {
        // Defensivo: nunca se llega al cobro con el copago provisorio.
        Turno turno = turno(true, ModalidadTurno.PRESENCIAL);
        when(obrasSociales.revalidarCobertura(TURNO_ID, PACIENTE_ID, Prestacion.CONSULTA)).thenReturn(false);

        assertThrows(ObraSocialNoDisponibleException.class,
                () -> observador.alConfirmar(new TurnoEnConfirmacion(turno)));
    }

    @Test
    void vaAntesDelCobroYCorreEnLaTransaccionDeLaConfirmacion() throws Exception {
        Method alConfirmar = CoberturaAlConfirmar.class.getMethod("alConfirmar", TurnoEnConfirmacion.class);

        int prioridad = alConfirmar.getParameters()[0].getAnnotation(Priority.class).value();
        assertEquals(PuntosDeExtension.REVALIDACION_COBERTURA, prioridad);
        assertTrue(prioridad < PuntosDeExtension.COBRO_COPAGO);
        assertEquals(Transactional.TxType.MANDATORY, alConfirmar.getAnnotation(Transactional.class).value());
    }

    private static Turno turno(boolean pendiente, ModalidadTurno modalidad) {
        Usuario paciente = new Usuario("Paciente", "p@mediconecta.com", "PACIENTE", "hash");
        paciente.setId(PACIENTE_ID);
        Turno turno = new Turno(new Usuario("Prof", "d@mediconecta.com", "PROFESIONAL", "hash"),
                LocalDateTime.now().plusDays(2), modalidad, null);
        turno.setId(TURNO_ID);
        turno.setPaciente(paciente);
        TurnoTestSupport.forzarEstado(turno, EstadoTurno.EN_HOLD);
        turno.setCoberturaPendiente(pendiente);
        return turno;
    }
}
