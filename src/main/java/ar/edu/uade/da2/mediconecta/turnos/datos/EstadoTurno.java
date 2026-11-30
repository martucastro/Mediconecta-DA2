package ar.edu.uade.da2.mediconecta.turnos.datos;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;

public enum EstadoTurno {

    DISPONIBLE {
        @Override
        void verificarReservable(Turno turno) {
        }
    },

    EN_HOLD {
        @Override
        void verificarConfirmable(Turno turno) {
        }

        @Override
        void cancelar(Turno turno) {
            turno.pasarA(DISPONIBLE);
            turno.liberar();
        }

        @Override
        void expirar(Turno turno) {
            turno.pasarA(DISPONIBLE);
            turno.liberar();
        }
    },

    CONFIRMADO {
        @Override
        void cancelar(Turno turno) {
            turno.pasarA(CANCELADO);
        }
    },

    CANCELADO {
    };

    void verificarReservable(Turno turno) {
        throw transicionInvalida("reservar");
    }

    final void reservar(Turno turno) {
        verificarReservable(turno);
        turno.pasarA(EN_HOLD);
        // En microsegundos, lo que guarda la columna: el temporizador compara
        // este valor con el que relee de la base (DEF-11).
        turno.setInicioHold(LocalDateTime.now().truncatedTo(ChronoUnit.MICROS));
    }

    void verificarConfirmable(Turno turno) {
        throw transicionInvalida("confirmar");
    }

    final void confirmar(Turno turno) {
        verificarConfirmable(turno);
        turno.pasarA(CONFIRMADO);
    }

    void cancelar(Turno turno) {
        throw transicionInvalida("cancelar");
    }

    void expirar(Turno turno) {
        throw transicionInvalida("expirar");
    }

    private ConflictoDeNegocioException transicionInvalida(String accion) {
        return new ConflictoDeNegocioException(
                "No se puede " + accion + " un turno que está " + enPalabras());
    }

    public String enPalabras() {
        return switch (this) {
            case DISPONIBLE -> "disponible";
            case EN_HOLD -> "reservado";
            case CONFIRMADO -> "confirmado";
            case CANCELADO -> "cancelado";
        };
    }
}
