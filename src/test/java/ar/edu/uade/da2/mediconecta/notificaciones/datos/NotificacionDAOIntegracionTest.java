package ar.edu.uade.da2.mediconecta.notificaciones.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;
import jakarta.persistence.PersistenceException;

/**
 * guardar es REQUIRES_NEW: fuera de WildFly la anotacion no abre otra
 * transaccion, asi que corre en la de la prueba. Lo que importa aca es el
 * UNIQUE de turnoId en PostgreSQL, que es la garantia real de idempotencia.
 */
class NotificacionDAOIntegracionTest extends BaseDeDatosDePrueba {

    private NotificacionDAO dao;

    @BeforeEach
    void crearDao() {
        dao = nuevoDao(NotificacionDAO.class);
    }

    @Test
    void guardarPersisteElRegistroDelRecordatorio() {
        LocalDateTime antes = LocalDateTime.now().minusSeconds(1);
        Notificacion notificacion = new Notificacion(50L, 7L, "LOG", "Tu turno es mañana a las 9");
        dao.guardar(notificacion);
        confirmar();

        Notificacion leida = enOtraSesion(otra -> otra.find(Notificacion.class, notificacion.getId()));
        assertEquals(50L, leida.getTurnoId());
        assertEquals(7L, leida.getPacienteId());
        assertEquals("LOG", leida.getCanal());
        assertEquals("Tu turno es mañana a las 9", leida.getMensaje());
        assertTrue(leida.getFechaEnvio().isAfter(antes));
    }

    @Test
    void noAdmiteDosNotificacionesParaElMismoTurno() {
        dao.guardar(new Notificacion(51L, 7L, "LOG", "primera"));

        assertThrows(PersistenceException.class, () -> {
            dao.guardar(new Notificacion(51L, 7L, "LOG", "duplicada"));
            em.flush();
        });
    }

    @Test
    void existePorTurnoSoloParaTurnosNotificados() {
        dao.guardar(new Notificacion(52L, 7L, "LOG", "m"));
        confirmar();

        assertTrue(dao.existePorTurno(52L));
        assertFalse(dao.existePorTurno(53L));
    }

    @Test
    void buscarPorPacienteDevuelveLasSuyasDeLaMasNuevaALaMasVieja() {
        Notificacion vieja = guardada(60L, 7L, LocalDateTime.of(2026, 12, 1, 9, 0));
        Notificacion nueva = guardada(61L, 7L, LocalDateTime.of(2026, 12, 3, 9, 0));
        Notificacion media = guardada(62L, 7L, LocalDateTime.of(2026, 12, 2, 9, 0));
        guardada(63L, 8L, LocalDateTime.of(2026, 12, 4, 9, 0));

        assertEquals(List.of(nueva.getId(), media.getId(), vieja.getId()),
                dao.buscarPorPaciente(7L).stream().map(Notificacion::getId).toList());
        assertEquals(List.of(), dao.buscarPorPaciente(9L));
    }

    /** Notificacion no tiene setter de fecha: se fija con SQL para ordenar sin depender del reloj. */
    private Notificacion guardada(Long turnoId, Long pacienteId, LocalDateTime fechaEnvio) {
        Notificacion notificacion = new Notificacion(turnoId, pacienteId, "LOG", "m");
        dao.guardar(notificacion);
        confirmar();
        em.createNativeQuery("UPDATE notificaciones SET fechaEnvio = ?1 WHERE id = ?2")
                .setParameter(1, fechaEnvio)
                .setParameter(2, notificacion.getId())
                .executeUpdate();
        confirmar();
        return notificacion;
    }
}
