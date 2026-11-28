package ar.edu.uade.da2.mediconecta.notificaciones.datos;

import java.util.List;

import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Stateless
public class NotificacionDAO {

    @PersistenceContext(unitName = "mediconectaPU")
    private EntityManager em;

    /**
     * Guarda en una transaccion propia. Si dos entregas del mismo mensaje
     * llegan a la vez, la segunda choca con el UNIQUE de turnoId: el insert
     * falla y se revierte SOLO esta transaccion, no la del mensaje, asi que
     * ServicioDeNotificaciones puede atrapar el choque y descartar el
     * duplicado sin que el contenedor reintente el mensaje. (En PostgreSQL una
     * transaccion con un insert fallido queda inutilizable: por eso no se
     * puede atrapar el error dentro de la misma transaccion.)
     *
     * REQUIRES_NEW solo actua porque la llamada cruza el proxy de este bean.
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public void guardar(Notificacion notificacion) {
        em.persist(notificacion);
    }

    public boolean existePorTurno(Long turnoId) {
        Long cantidad = em.createQuery(
                "SELECT COUNT(n) FROM Notificacion n WHERE n.turnoId = :turnoId", Long.class)
                .setParameter("turnoId", turnoId)
                .getSingleResult();
        return cantidad > 0;
    }

    public List<Notificacion> buscarPorPaciente(Long pacienteId) {
        return em.createQuery(
                "SELECT n FROM Notificacion n WHERE n.pacienteId = :pacienteId ORDER BY n.fechaEnvio DESC",
                Notificacion.class)
                .setParameter("pacienteId", pacienteId)
                .getResultList();
    }
}
