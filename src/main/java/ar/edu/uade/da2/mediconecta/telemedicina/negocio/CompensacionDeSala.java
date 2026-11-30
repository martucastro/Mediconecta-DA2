package ar.edu.uade.da2.mediconecta.telemedicina.negocio;

import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;

/**
 * Compensa la sala huerfana (DEF-10): el proveedor creo la sala, pero la
 * transaccion que la pidio no llego a confirmarse (fallo el cobro, el envio al
 * topico TurnoConfirmado o el propio commit). El rollback de JTA borra la fila
 * SesionVideo, no una llamada HTTP ya hecha: sin esto la sala quedaba colgada
 * en el proveedor.
 *
 * Mismo patron que CompensacionDeCobro: observa SalaCreada con
 * TransactionPhase.AFTER_FAILURE, asi que el contenedor lo invoca recien cuando
 * la transaccion termino en rollback, y nunca si se confirmo.
 *
 * No hay fila donde dejar el resultado (el rollback la borro): si el proveedor
 * no elimina la sala queda un WARNING con el turno y la sala para conciliar a
 * mano. Nunca lanza: no hay nadie arriba que pueda atrapar la excepcion.
 */
@ApplicationScoped
public class CompensacionDeSala {

    private static final Logger LOGGER = Logger.getLogger(CompensacionDeSala.class.getName());

    private final ProveedorDeVideoAdapter proveedor;

    @Inject
    public CompensacionDeSala(ProveedorDeVideoAdapter proveedor) {
        this.proveedor = proveedor;
    }

    // El proxy del alcance de aplicacion necesita un constructor sin argumentos; no atiende eventos.
    protected CompensacionDeSala() {
        this(null);
    }

    public void alFallarLaTransaccion(
            @Observes(during = TransactionPhase.AFTER_FAILURE) SalaCreada sala) {
        try {
            proveedor.eliminarSala(sala.salaId());
            LOGGER.info(() -> "Compensacion de la sala huerfana: se elimino la sala " + sala.salaId()
                    + " del turno " + sala.turnoId() + ".");
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Compensacion de la sala huerfana: no se pudo eliminar la sala "
                    + sala.salaId() + " del turno " + sala.turnoId()
                    + " en el proveedor de video. Conciliar a mano.", e);
        }
    }
}
