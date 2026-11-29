package ar.edu.uade.da2.mediconecta.telemedicina.datos;

import java.util.List;

import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Stateless
public class SesionVideoDAO {

    @PersistenceContext(unitName = "mediconectaPU")
    private EntityManager em;

    public void guardar(SesionVideo sesion) {
        em.persist(sesion);
    }

    public SesionVideo actualizar(SesionVideo sesion) {
        return em.merge(sesion);
    }

    /** Las sesiones que esperan a que el proveedor de video vuelva (SCRUM-146). */
    public List<SesionVideo> listarPendientes() {
        return em.createQuery("SELECT s FROM SesionVideo s WHERE s.estado = :estado ORDER BY s.id",
                SesionVideo.class)
                .setParameter("estado", EstadoSesionVideo.PENDIENTE)
                .getResultList();
    }

    /**
     * Completa la sala de una sesion que sigue PENDIENTE para ese paciente.
     * Es un UPDATE condicional y atomico: si entre la consulta y la escritura la
     * sesion se cancelo o cambio de paciente, no pisa nada y devuelve false.
     */
    public boolean completarSiPendiente(Long turnoId, Long pacienteId, String salaId,
            String enlaceProfesional, String enlacePaciente) {
        return em.createQuery("UPDATE SesionVideo s SET s.salaId = :salaId, "
                + "s.enlaceProfesional = :host, s.enlacePaciente = :guest, s.estado = :creada, "
                + "s.creadaEn = :ahora WHERE s.turnoId = :turnoId AND s.pacienteId = :pacienteId "
                + "AND s.estado = :pendiente")
                .setParameter("salaId", salaId)
                .setParameter("host", enlaceProfesional)
                .setParameter("guest", enlacePaciente)
                .setParameter("creada", EstadoSesionVideo.CREADA)
                .setParameter("ahora", java.time.LocalDateTime.now())
                .setParameter("turnoId", turnoId)
                .setParameter("pacienteId", pacienteId)
                .setParameter("pendiente", EstadoSesionVideo.PENDIENTE)
                .executeUpdate() > 0;
    }

    /** Cancela una sesion PENDIENTE cuyo turno ya no la necesita. */
    public boolean cancelarSiPendiente(Long turnoId) {
        return em.createQuery("UPDATE SesionVideo s SET s.estado = :cancelada "
                + "WHERE s.turnoId = :turnoId AND s.estado = :pendiente")
                .setParameter("cancelada", EstadoSesionVideo.CANCELADA)
                .setParameter("turnoId", turnoId)
                .setParameter("pendiente", EstadoSesionVideo.PENDIENTE)
                .executeUpdate() > 0;
    }

    public SesionVideo buscarPorTurno(Long turnoId) {
        List<SesionVideo> resultado = em.createQuery(
                "SELECT s FROM SesionVideo s WHERE s.turnoId = :turnoId", SesionVideo.class)
                .setParameter("turnoId", turnoId)
                .getResultList();
        return resultado.isEmpty() ? null : resultado.get(0);
    }
}
