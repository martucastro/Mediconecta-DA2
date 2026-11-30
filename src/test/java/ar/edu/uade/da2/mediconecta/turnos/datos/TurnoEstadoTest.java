package ar.edu.uade.da2.mediconecta.turnos.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

class TurnoEstadoTest {

    private static Turno turnoEn(EstadoTurno objetivo) {
        Turno turno = new Turno(null, LocalDateTime.now().plusDays(1));
        switch (objetivo) {
            case DISPONIBLE:
                break;
            case EN_HOLD:
                turno.reservar();
                break;
            case CONFIRMADO:
                turno.reservar();
                turno.confirmar();
                break;
            case CANCELADO:
                turno.reservar();
                turno.confirmar();
                turno.cancelar();
                break;
        }
        assertEquals(objetivo, turno.getEstado());
        return turno;
    }

    private static void esInvalida(EstadoTurno desde, Consumer<Turno> accion) {
        Turno turno = turnoEn(desde);
        assertThrows(ConflictoDeNegocioException.class, () -> accion.accept(turno));
    }

    @Test
    void disponibleSeReservaYQuedaEnHold() {
        Turno turno = turnoEn(EstadoTurno.DISPONIBLE);
        turno.reservar();
        assertEquals(EstadoTurno.EN_HOLD, turno.getEstado());
        assertNotNull(turno.getInicioHold());
    }

    @Test
    void elInicioDelHoldTieneLaPrecisionDeLaColumna() {
        // El temporizador lo compara con el que relee de la base (timestamp(6)):
        // con nanosegundos, la base lo redondea y el hold no se liberaba (DEF-11).
        Turno turno = turnoEn(EstadoTurno.DISPONIBLE);
        turno.reservar();
        assertEquals(0, turno.getInicioHold().getNano() % 1_000);
    }

    @Test
    void enHoldSeConfirmaYQuedaConfirmado() {
        Turno turno = turnoEn(EstadoTurno.EN_HOLD);
        turno.confirmar();
        assertEquals(EstadoTurno.CONFIRMADO, turno.getEstado());
    }

    @Test
    void enHoldSeCancelaVuelveADisponibleYSueltaAlPaciente() {
        Turno turno = turnoEn(EstadoTurno.EN_HOLD);
        turno.setPaciente(new Usuario());
        turno.cancelar();
        assertEquals(EstadoTurno.DISPONIBLE, turno.getEstado());
        assertNull(turno.getInicioHold());
        assertNull(turno.getPaciente());
    }

    @Test
    void enHoldSeExpiraVuelveADisponibleYLibera() {
        Turno turno = turnoEn(EstadoTurno.EN_HOLD);
        turno.setPaciente(new Usuario());
        turno.expirar();
        assertEquals(EstadoTurno.DISPONIBLE, turno.getEstado());
        assertNull(turno.getInicioHold());
        assertNull(turno.getPaciente());
    }

    @Test
    void confirmadoSeCancelaQuedaCanceladoYConservaAlPaciente() {
        Turno turno = turnoEn(EstadoTurno.EN_HOLD);
        Usuario paciente = new Usuario();
        turno.setPaciente(paciente);
        turno.confirmar();
        LocalDateTime inicioHold = turno.getInicioHold();

        turno.cancelar();

        assertEquals(EstadoTurno.CANCELADO, turno.getEstado());
        assertEquals(paciente, turno.getPaciente());
        assertEquals(inicioHold, turno.getInicioHold());
    }

    @Test
    void transicionesInvalidasDesdeDisponible() {
        esInvalida(EstadoTurno.DISPONIBLE, Turno::confirmar);
        esInvalida(EstadoTurno.DISPONIBLE, Turno::cancelar);
        esInvalida(EstadoTurno.DISPONIBLE, Turno::expirar);
        esInvalida(EstadoTurno.DISPONIBLE, Turno::verificarConfirmable);
    }

    @Test
    void transicionesInvalidasDesdeEnHold() {
        esInvalida(EstadoTurno.EN_HOLD, Turno::reservar);
        esInvalida(EstadoTurno.EN_HOLD, Turno::verificarReservable);
    }

    @Test
    void transicionesInvalidasDesdeConfirmado() {
        esInvalida(EstadoTurno.CONFIRMADO, Turno::reservar);
        esInvalida(EstadoTurno.CONFIRMADO, Turno::confirmar);
        esInvalida(EstadoTurno.CONFIRMADO, Turno::expirar);
        esInvalida(EstadoTurno.CONFIRMADO, Turno::verificarReservable);
        esInvalida(EstadoTurno.CONFIRMADO, Turno::verificarConfirmable);
    }

    @Test
    void transicionesInvalidasDesdeCancelado() {
        esInvalida(EstadoTurno.CANCELADO, Turno::reservar);
        esInvalida(EstadoTurno.CANCELADO, Turno::confirmar);
        esInvalida(EstadoTurno.CANCELADO, Turno::cancelar);
        esInvalida(EstadoTurno.CANCELADO, Turno::expirar);
    }

    @Test
    void verificarNoCambiaElEstado() {
        Turno disponible = turnoEn(EstadoTurno.DISPONIBLE);
        disponible.verificarReservable();
        assertEquals(EstadoTurno.DISPONIBLE, disponible.getEstado());
        assertNull(disponible.getInicioHold());

        Turno enHold = turnoEn(EstadoTurno.EN_HOLD);
        enHold.verificarConfirmable();
        assertEquals(EstadoTurno.EN_HOLD, enHold.getEstado());
    }

    @Test
    void elMensajeDelConflictoNombraElEstadoEnPalabras() {
        Turno turno = turnoEn(EstadoTurno.CONFIRMADO);
        ConflictoDeNegocioException e = assertThrows(ConflictoDeNegocioException.class, turno::reservar);
        assertTrue(e.getMessage().contains("confirmado"), e.getMessage());
    }
}
