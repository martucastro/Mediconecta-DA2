package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import jakarta.annotation.security.PermitAll;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;

/**
 * Revalida en segundo plano las coberturas que quedaron pendientes porque la
 * obra social no respondio al reservar (SCRUM-146).
 *
 * Cada 10 segundos busca los holds con la cobertura pendiente y le vuelve a
 * pedir la autorizacion al legado; si responde, el turno recibe su copago real.
 * Si el legado sigue caido corta la pasada en el primer fallo: el circuit
 * breaker ya hace fallar rapido, pero no hace falta insistir turno por turno.
 *
 * Solo ve holds (EN_HOLD): un turno pendiente no se puede confirmar sin
 * validar (CoberturaAlConfirmar), asi que no hay turnos confirmados con la
 * cobertura pendiente. Si el hold vence o se cancela, el turno suelta la marca
 * junto con el resto (Turno.liberar).
 *
 * Singleton con @Lock(READ) y sin transaccion propia (NOT_SUPPORTED): la
 * llamada SOAP puede tardar hasta el timeout y cada turno se revalida en la
 * transaccion de revalidarCobertura. El timer no es persistente: se reprograma
 * en cada arranque, igual que el barrido de ExpiradorDeHolds.
 */
@Singleton
@Lock(LockType.READ)
@PermitAll
public class RevalidadorDeCoberturas {

    private static final Logger LOGGER = Logger.getLogger(RevalidadorDeCoberturas.class.getName());

    private final ServicioDeTurnosLocal servicioDeTurnos;

    private final ServicioDeObrasSocialesLocal obrasSociales;

    @Inject
    public RevalidadorDeCoberturas(ServicioDeTurnosLocal servicioDeTurnos,
            ServicioDeObrasSocialesLocal obrasSociales) {
        this.servicioDeTurnos = servicioDeTurnos;
        this.obrasSociales = obrasSociales;
    }

    // La vista sin interfaz del EJB es un proxy que necesita un constructor sin argumentos.
    protected RevalidadorDeCoberturas() {
        this(null, null);
    }

    @Schedule(hour = "*", minute = "*", second = "*/10", persistent = false)
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public void revalidarPendientes() {
        List<Turno> pendientes = servicioDeTurnos.listarConCoberturaPendiente();
        for (Turno turno : pendientes) {
            try {
                obrasSociales.revalidarCobertura(turno.getId(), turno.getPaciente().getId(),
                        CoberturaEnLaReserva.prestacionDe(turno));
            } catch (ObraSocialNoDisponibleException e) {
                LOGGER.fine("La obra social sigue sin responder: quedan " + pendientes.size()
                        + " cobertura(s) pendiente(s).");
                return;
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "No se pudo revalidar la cobertura del turno " + turno.getId(), e);
            }
        }
    }
}
