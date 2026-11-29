package ar.edu.uade.da2.mediconecta.turnos.datos;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

@Stateless
public class TurnoDAO {

    @PersistenceContext(unitName = "mediconectaPU")
    private EntityManager em;

    public void guardar(Turno turno) {
        em.persist(turno);
    }

    public Turno actualizar(Turno turno) {
        return em.merge(turno);
    }

    /**
     * Manda a la base los cambios pendientes del contexto de persistencia.
     *
     * JPA incrementa la @Version recien al hacer flush, que por defecto pasa en
     * el commit. Quien devuelve el turno en la misma llamada (y arma su ETag con
     * esa version) tiene que forzarlo antes: si no, el ETag sale con la version
     * anterior y el If-Match siguiente del cliente falla con 412 siempre.
     */
    public void sincronizar() {
        em.flush();
    }

    public Turno buscarPorId(Long id) {
        return em.find(Turno.class, id);
    }

    /**
     * Busca el turno tomando un lock de escritura sobre la fila.
     *
     * Sin esto, dos pacientes que reservan el mismo turno en el mismo instante
     * leen ambos estado DISPONIBLE, ambos pasan la validacion y el segundo merge
     * pisa al primero: los dos creen tener el hold. El lock pesimista serializa
     * a los que compiten por la misma fila, asi que el segundo lee el estado ya
     * actualizado y su validacion falla como corresponde.
     *
     * Despues del lock se relee la fila (refresh). Si el turno ya estaba en el
     * contexto de persistencia (el barrido de ExpiradorDeHolds lo cargo con su
     * consulta), em.find toma el lock pero devuelve esa copia vieja: el barrido
     * veia EN_HOLD un turno que otro pedido acababa de confirmar y lo devolvia a
     * DISPONIBLE. Con @Version (SCRUM-141) esa copia vieja ya no pisaria al otro
     * pedido, pero fallaria con OptimisticLockException; el refresh evita llegar
     * a ese error y deja trabajar sobre la version vigente. Ningun llamador
     * tiene cambios sin guardar sobre el turno al pedir el lock, asi que el
     * refresh no pisa nada.
     *
     * Se usa solo en reservar, confirmar, cancelar y liberar holds. Las
     * consultas de lectura siguen usando buscarPorId sin lock, porque no
     * deciden nada.
     */
    public Turno buscarParaActualizar(Long id) {
        Turno turno = em.find(Turno.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (turno != null) {
            em.refresh(turno);
        }
        return turno;
    }

    public List<Turno> listarDisponiblesPorProfesional(Long profesionalId) {
        return em.createQuery(
                "SELECT t FROM Turno t WHERE t.profesional.id = :profesionalId "
                        + "AND t.estado = :estado",
                Turno.class)
                .setParameter("profesionalId", profesionalId)
                .setParameter("estado", EstadoTurno.DISPONIBLE)
                .getResultList();
    }

    /**
     * Turnos retenidos cuyo hold ya vencio.
     *
     * Lo usa el barrido de ExpiradorDeHolds para recuperar los holds que
     * quedaron huerfanos: el temporizador del contenedor no es persistente, asi
     * que un reinicio del servidor se lleva la tarea programada aunque la fila
     * sobreviva.
     */
    public List<Turno> listarHoldsVencidos(LocalDateTime limite) {
        return em.createQuery(
                "SELECT t FROM Turno t WHERE t.estado = :estado "
                        + "AND t.inicioHold < :limite",
                Turno.class)
                .setParameter("estado", EstadoTurno.EN_HOLD)
                .setParameter("limite", limite)
                .getResultList();
    }

    /**
     * Holds cuya cobertura quedo pendiente de validacion porque la obra social
     * no respondio al reservar (SCRUM-146). Los lee el proceso que los revalida.
     */
    public List<Turno> listarConCoberturaPendiente() {
        return em.createQuery(
                "SELECT t FROM Turno t WHERE t.coberturaPendiente = true AND t.estado = :estado",
                Turno.class)
                .setParameter("estado", EstadoTurno.EN_HOLD)
                .getResultList();
    }

    /**
     * Turnos EN_HOLD, CONFIRMADO o CANCELADO de un paciente: lo que necesita
     * ver en su home o agenda. Los DISPONIBLE no son "suyos". Los CANCELADO
     * son los confirmados que cancelo: conservan al paciente para que siga
     * viendo el turno y su reembolso.
     */
    public List<Turno> listarPorPaciente(Long pacienteId) {
        return em.createQuery(
                "SELECT t FROM Turno t WHERE t.paciente.id = :pacienteId "
                        + "AND t.estado IN :estados ORDER BY t.fechaHora",
                Turno.class)
                .setParameter("pacienteId", pacienteId)
                .setParameter("estados",
                        List.of(EstadoTurno.EN_HOLD, EstadoTurno.CONFIRMADO, EstadoTurno.CANCELADO))
                .getResultList();
    }

    /**
     * Todos los turnos de un profesional, en cualquier estado, opcionalmente
     * acotados a un dia puntual para armar la agenda del dia.
     *
     * A diferencia de listarPorPaciente, aca no se filtra por estado: el
     * profesional necesita ver tambien los DISPONIBLE y CANCELADO de su propia
     * agenda, no solo los que tienen un paciente asociado.
     */
    public List<Turno> listarPorProfesional(Long profesionalId, LocalDate fecha) {
        String jpql = "SELECT t FROM Turno t WHERE t.profesional.id = :profesionalId";
        if (fecha != null) {
            jpql += " AND t.fechaHora >= :inicioDia AND t.fechaHora < :finDia";
        }
        jpql += " ORDER BY t.fechaHora";

        TypedQuery<Turno> query = em.createQuery(jpql, Turno.class)
                .setParameter("profesionalId", profesionalId);
        if (fecha != null) {
            query.setParameter("inicioDia", fecha.atStartOfDay());
            query.setParameter("finDia", fecha.plusDays(1).atStartOfDay());
        }
        return query.getResultList();
    }
}
