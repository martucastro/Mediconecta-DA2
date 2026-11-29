package ar.edu.uade.da2.mediconecta.pagos.negocio;

import java.time.LocalDateTime;

import jakarta.ejb.ApplicationException;

/**
 * La pasarela no estaba disponible al confirmar un turno con copago (SCRUM-146):
 * no se cobro nada y el turno sigue reservado (EN_HOLD), asi que el paciente
 * puede reintentar la confirmacion mientras dure la reserva.
 *
 * Es el fallback de pagos: el copago no se cobra "a ciegas" ni se confirma un
 * turno impago, pero el paciente tampoco pierde su lugar de inmediato ni recibe
 * un error mudo. Hereda de PasarelaNoDisponibleException, asi que sigue siendo
 * un 502 (los clientes y el circuit breaker no cambian); el mapper le suma lo
 * que hace falta para ofrecer el reintento.
 *
 * No se usa para CobroInciertoException: ahi el cobro pudo haberse hecho y
 * ofrecer un reintento podria cobrar dos veces.
 *
 * Es @ApplicationException(rollback = true), como la pasarela caida: la
 * confirmacion se revierte (no se cobra a ciegas) y la excepcion llega intacta
 * al mapper, sin envolverse en EJBException.
 */
@ApplicationException(rollback = true)
public class TurnoReservadoSinCobroException extends PasarelaNoDisponibleException {

    private static final long serialVersionUID = 1L;

    private final Long turnoId;
    private final LocalDateTime reservaVenceEn;

    /**
     * @param reservaVenceEn cuando vence la reserva (puede ser null si no se
     *                       conoce): hasta ahi se puede reintentar.
     */
    public TurnoReservadoSinCobroException(Long turnoId, LocalDateTime reservaVenceEn, Throwable causa) {
        super("La pasarela de pago no está disponible. No se cobró nada y tu turno " + turnoId
                + " sigue reservado: volvé a confirmar en unos segundos"
                + (reservaVenceEn != null ? ", antes de que venza la reserva." : "."), causa);
        this.turnoId = turnoId;
        this.reservaVenceEn = reservaVenceEn;
    }

    public Long getTurnoId() {
        return turnoId;
    }

    public LocalDateTime getReservaVenceEn() {
        return reservaVenceEn;
    }
}
