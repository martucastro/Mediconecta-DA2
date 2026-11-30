package ar.edu.uade.da2.mediconecta.telemedicina.negocio;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.SesionVideo;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.SesionVideoDAO;
import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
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
 * Crea en segundo plano las salas de video que quedaron pendientes porque el
 * proveedor no respondio al confirmar el turno (SCRUM-146).
 *
 * Cada 15 segundos recorre las sesiones PENDIENTE y le pide la sala al
 * proveedor. Si responde, la sesion pasa a CREADA con sus enlaces y el paciente
 * y el profesional los ven en GET /telemedicina/turno/{id}. Si el proveedor
 * sigue caido corta la pasada en el primer fallo (el circuit breaker ya hace
 * fallar rapido) y reintenta en la proxima.
 *
 * Una sesion cuyo turno ya no corresponde (cancelado, hold vencido, otro
 * paciente) se cancela en vez de reintentarse. La escritura es un UPDATE
 * condicional (SesionVideoDAO.completarSiPendiente): si entre la consulta y la
 * escritura la sesion se cancelo, no la pisa.
 *
 * Sin transaccion propia (NOT_SUPPORTED): la llamada HTTP puede tardar hasta el
 * timeout y no tiene por que retener ninguna fila. Corre sin usuario
 * autenticado, por eso lee el turno por obtenerTurnoDelSistema.
 */
@Singleton
@Lock(LockType.READ)
@PermitAll
public class ReintentoDeSalas {

    private static final Logger LOGGER = Logger.getLogger(ReintentoDeSalas.class.getName());

    private final SesionVideoDAO sesionDAO;

    private final ProveedorDeVideoAdapter proveedor;

    private final ServicioDeTurnosLocal servicioDeTurnos;

    @Inject
    public ReintentoDeSalas(SesionVideoDAO sesionDAO, ProveedorDeVideoAdapter proveedor,
                            ServicioDeTurnosLocal servicioDeTurnos) {
        this.sesionDAO = sesionDAO;
        this.proveedor = proveedor;
        this.servicioDeTurnos = servicioDeTurnos;
    }

    // La vista sin interfaz del EJB es un proxy que extiende esta clase; no corre timers.
    protected ReintentoDeSalas() {
        this(null, null, null);
    }

    @Schedule(hour = "*", minute = "*", second = "*/15", persistent = false)
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public void reintentarPendientes() {
        List<SesionVideo> pendientes = sesionDAO.listarPendientes();
        for (SesionVideo sesion : pendientes) {
            Turno turno = servicioDeTurnos.obtenerTurnoDelSistema(sesion.getTurnoId());
            if (!corresponde(turno, sesion)) {
                sesionDAO.cancelarSiPendiente(sesion.getTurnoId());
                LOGGER.info("La sala pendiente del turno " + sesion.getTurnoId()
                        + " ya no corresponde: se cancela.");
                continue;
            }
            try {
                SalaDeVideo sala = proveedor.crearSala(turno.getId(), turno.getFechaHora());
                boolean guardada;
                try {
                    guardada = sesionDAO.completarSiPendiente(turno.getId(), sesion.getPacienteId(),
                            sala.salaId(), sala.enlaceProfesional(), sala.enlacePaciente());
                } catch (RuntimeException e) {
                    // DEF-10: sin la fila, nadie tiene el enlace de esa sala.
                    eliminarSinFallar(sala, turno.getId());
                    throw e;
                }
                if (guardada) {
                    LOGGER.info("Sala de video " + sala.salaId() + " creada para el turno " + turno.getId()
                            + " (estaba pendiente).");
                } else {
                    LOGGER.warning("La sala " + sala.salaId() + " del turno " + turno.getId()
                            + " se creo pero la sesion ya no estaba pendiente: se borra del proveedor.");
                    eliminarSinFallar(sala, turno.getId());
                }
            } catch (ProveedorDeVideoNoDisponibleException e) {
                LOGGER.fine("El proveedor de video sigue sin responder: quedan " + pendientes.size()
                        + " sala(s) pendiente(s).");
                return;
            } catch (ConflictoDeNegocioException e) {
                LOGGER.warning("El proveedor de video rechazo la sala del turno " + turno.getId() + ": "
                        + e.getMessage());
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "No se pudo crear la sala del turno " + turno.getId(), e);
            }
        }
    }

    private void eliminarSinFallar(SalaDeVideo sala, Long turnoId) {
        try {
            proveedor.eliminarSala(sala.salaId());
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "No se pudo borrar la sala huerfana " + sala.salaId() + " del turno "
                    + turnoId + ": conciliar a mano con el proveedor.", e);
        }
    }

    // Misma regla que ServicioDeTelemedicina.esVigente: el turno sigue tomado por
    // el paciente para el que se pidio la sala.
    private static boolean corresponde(Turno turno, SesionVideo sesion) {
        return turno != null && turno.getPaciente() != null
                && turno.getPaciente().getId().equals(sesion.getPacienteId())
                && (turno.getEstado() == EstadoTurno.CONFIRMADO || turno.getEstado() == EstadoTurno.EN_HOLD);
    }
}
