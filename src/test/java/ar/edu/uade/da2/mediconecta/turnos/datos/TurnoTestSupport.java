package ar.edu.uade.da2.mediconecta.turnos.datos;

public final class TurnoTestSupport {

    private TurnoTestSupport() {
    }

    public static void forzarEstado(Turno turno, EstadoTurno estado) {
        turno.pasarA(estado);
    }
}
