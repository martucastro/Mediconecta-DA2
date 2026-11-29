package ar.edu.uade.da2.mediconecta.pagos.negocio;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.pagos.datos.EstadoPago;
import ar.edu.uade.da2.mediconecta.pagos.datos.Pago;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ExpiradorDeHolds;
import ar.edu.uade.da2.mediconecta.turnos.negocio.PuntosDeExtension;
import ar.edu.uade.da2.mediconecta.turnos.negocio.TurnoEnConfirmacion;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.transaction.Transactional.TxType;

/**
 * Cobra el copago cuando se confirma un turno (SCRUM-93).
 *
 * Observa TurnoEnConfirmacion con prioridad COBRO_COPAGO, el primer paso de la
 * confirmacion, antes de la sala (SALA_DE_VIDEO). Asi ServicioDeTurnos no
 * conoce a este componente. Mismo estilo que SalaAlConfirmar.
 *
 * Corre DENTRO de la transaccion de confirmarTurno (@Transactional MANDATORY) y
 * en la llamada del propio paciente que confirma, que es quien reservo el
 * turno: ServicioDePagos valida que el turno sea suyo con esa identidad.
 *
 * Que se cobra: turno.getCopago(), el monto que paga el paciente segun la
 * cobertura (SCRUM-91). Un turno sin copago (cobertura total, copago 0, o aun
 * sin cotizar, copago null) se confirma sin cobrar y sin pedir medio de pago.
 *
 * Que pasa si la pasarela falla a mitad del flujo (ver docs/arquitectura.md):
 *   - Pasarela caida -> ServicioDePagos lanza PasarelaNoDisponibleException
 *     (rollback=true): la confirmacion entera se revierte, el turno sigue
 *     EN_HOLD y nada se cobro. Fallback (SCRUM-146): se la traduce a
 *     TurnoReservadoSinCobroException, que sigue siendo un 502 pero le dice al
 *     paciente que su turno esta reservado, hasta cuando, y que reintente.
 *   - Pasarela rechaza el cobro -> ServicioDePagos NO lanza, devuelve el Pago
 *     en RECHAZADO (ya guardado en REQUIRES_NEW, sobrevive al rollback); aca
 *     se lo traduce a ConflictoDeNegocioException (409) para no confirmar un
 *     turno impago, y la transaccion se revierte.
 *   - Cobro aprobado pero un paso posterior (la sala, el topico) o el commit
 *     falla -> JTA revierte la fila Pago, pero el cobro externo ya salio
 *     (cobro huerfano). ServicioDePagos dispara CobroAprobado y
 *     CompensacionDeCobro, que lo observa AFTER_FAILURE, lo reembolsa despues
 *     del rollback: el rastro PENDIENTE queda REEMBOLSADO, o
 *     COMPENSACION_PENDIENTE para el administrador si el reembolso tambien
 *     falla. Un reintento del paciente cobra de nuevo y paga una sola vez.
 */
@ApplicationScoped
public class CobroAlConfirmar {

    // El copago se cotiza en pesos (SCRUM-91). La pasarela pide la moneda ISO.
    static final String MONEDA_COPAGO = "ARS";

    private final ServicioDePagosLocal servicioDePagos;

    @Inject
    public CobroAlConfirmar(ServicioDePagosLocal servicioDePagos) {
        this.servicioDePagos = servicioDePagos;
    }

    // El proxy del alcance de aplicacion necesita un constructor sin argumentos; no atiende eventos.
    // shortcut: publico porque FallbacksConSistemaExternoCaidoTest (turnos) lo instancia; protected cuando use el otro.
    public CobroAlConfirmar() {
        this(null);
    }

    @Transactional(TxType.MANDATORY)
    public void alConfirmar(
            @Observes @Priority(PuntosDeExtension.COBRO_COPAGO) TurnoEnConfirmacion evento) {
        Turno turno = evento.getTurno();
        BigDecimal copago = turno.getCopago();
        if (copago == null || copago.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        String token = evento.getTokenMedioDePago();
        if (token == null || token.isBlank()) {
            throw new DatosInvalidosException("El turno " + turno.getId() + " tiene un copago de "
                    + copago + " y la confirmacion no incluyo un medio de pago.");
        }

        CobroDTO cobro = new CobroDTO();
        cobro.setTurnoId(turno.getId());
        cobro.setMonto(copago);
        cobro.setMoneda(MONEDA_COPAGO);
        cobro.setTokenMedioDePago(token);

        Pago pago;
        try {
            pago = servicioDePagos.cobrar(cobro);
        } catch (CobroInciertoException e) {
            // El pedido salio y no hubo respuesta: puede haberse cobrado. No se
            // ofrece reintentar (podria cobrar dos veces); queda INCIERTO.
            throw e;
        } catch (PasarelaNoDisponibleException e) {
            // Fallback (SCRUM-146): no se cobra a ciegas. La excepcion ya marco la
            // transaccion para rollback, asi que el turno sigue EN_HOLD; se la
            // cambia por una que le dice al paciente que su turno esta reservado
            // y que puede reintentar.
            throw new TurnoReservadoSinCobroException(turno.getId(), vencimientoDeLaReserva(turno), e);
        }
        if (pago.getEstado() != EstadoPago.APROBADO) {
            throw new ConflictoDeNegocioException("El copago del turno " + turno.getId()
                    + " fue rechazado por la pasarela (estado " + pago.getEstado() + ").");
        }
    }

    private static LocalDateTime vencimientoDeLaReserva(Turno turno) {
        return turno.getInicioHold() == null ? null
                : turno.getInicioHold().plus(ExpiradorDeHolds.DURACION_HOLD_MS, ChronoUnit.MILLIS);
    }
}
