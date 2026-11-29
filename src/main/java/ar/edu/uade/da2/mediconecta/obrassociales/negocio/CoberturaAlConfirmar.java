package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import java.util.logging.Logger;

import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.PuntosDeExtension;
import ar.edu.uade.da2.mediconecta.turnos.negocio.TurnoEnConfirmacion;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.transaction.Transactional.TxType;

/**
 * Antes de cobrar, un turno reservado con la cobertura pendiente de validacion
 * (SCRUM-146) intenta validarla una vez mas.
 *
 * Observa TurnoEnConfirmacion con prioridad REVALIDACION_COBERTURA, antes del
 * cobro: el copago provisorio (igual al arancel) no se cobra, porque despues
 * habria que devolverle la diferencia al paciente. Es el mismo criterio que la
 * pasarela: no se cobra a ciegas.
 *
 * - Legado de vuelta: el turno recibe su copago real y la confirmacion sigue.
 * - Legado todavia caido: 503 con Retry-After, el turno sigue EN_HOLD y el
 *   paciente reintenta mientras dure la reserva. Casi siempre la revalidacion
 *   en segundo plano llega antes que el reintento.
 *
 * Un turno con la cobertura ya validada sale en la primera linea.
 */
@ApplicationScoped
public class CoberturaAlConfirmar {

    private static final Logger LOGGER = Logger.getLogger(CoberturaAlConfirmar.class.getName());

    private final ServicioDeObrasSocialesLocal obrasSociales;

    @Inject
    public CoberturaAlConfirmar(ServicioDeObrasSocialesLocal obrasSociales) {
        this.obrasSociales = obrasSociales;
    }

    // El proxy del alcance de aplicacion necesita un constructor sin argumentos. Es
    // publico porque las pruebas de turnos lo usan e inyectan por reflexion.
    public CoberturaAlConfirmar() {
        this(null);
    }

    @Transactional(TxType.MANDATORY)
    public void alConfirmar(
            @Observes @Priority(PuntosDeExtension.REVALIDACION_COBERTURA) TurnoEnConfirmacion evento) {
        Turno turno = evento.getTurno();
        if (!turno.isCoberturaPendiente()) {
            return;
        }
        try {
            obrasSociales.revalidarCobertura(turno.getId(), turno.getPaciente().getId(),
                    CoberturaEnLaReserva.prestacionDe(turno));
        } catch (ObraSocialNoDisponibleException e) {
            LOGGER.warning(() -> "El turno " + turno.getId() + " no se confirma: la cobertura sigue "
                    + "pendiente de validacion y la obra social no responde.");
            throw new ObraSocialNoDisponibleException("La obra social no responde y la cobertura de tu "
                    + "turno todavia no se pudo validar: no se te cobra un copago provisorio. Tu turno "
                    + "sigue reservado; volve a confirmar en unos segundos.", e);
        }
        if (turno.isCoberturaPendiente()) {
            throw new ObraSocialNoDisponibleException("La cobertura del turno " + turno.getId()
                    + " sigue pendiente de validacion: volve a confirmar en unos segundos.");
        }
    }
}
