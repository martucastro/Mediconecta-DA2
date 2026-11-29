package ar.edu.uade.da2.mediconecta.telemedicina.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;
import jakarta.persistence.PersistenceException;

class SesionVideoDAOIntegracionTest extends BaseDeDatosDePrueba {

    private static final LocalDateTime AYER = LocalDateTime.now().minusDays(1);

    private SesionVideoDAO dao;

    @BeforeEach
    void crearDao() {
        dao = nuevoDao(SesionVideoDAO.class);
    }

    @Test
    void guardarPersisteUnaSalaCreada() {
        SesionVideo sesion = new SesionVideo(70L, 7L, 3L, "sala-70", "https://v/host", "https://v/guest");
        dao.guardar(sesion);
        confirmar();

        SesionVideo leida = leer(sesion.getId());
        assertEquals(70L, leida.getTurnoId());
        assertEquals(7L, leida.getPacienteId());
        assertEquals(3L, leida.getProfesionalId());
        assertEquals("sala-70", leida.getSalaId());
        assertEquals("https://v/host", leida.getEnlaceProfesional());
        assertEquals("https://v/guest", leida.getEnlacePaciente());
        assertEquals(EstadoSesionVideo.CREADA, leida.getEstado());
        assertTrue(leida.getCreadaEn().isAfter(AYER));
        assertEquals("CREADA", estadoEnLaBase(sesion.getId()));
    }

    @Test
    void unaSesionPendienteGuardaLaSalaYLosEnlacesNulos() {
        SesionVideo sesion = SesionVideo.pendiente(71L, 7L, 3L);
        dao.guardar(sesion);
        confirmar();

        SesionVideo leida = leer(sesion.getId());
        assertNull(leida.getSalaId());
        assertNull(leida.getEnlaceProfesional());
        assertNull(leida.getEnlacePaciente());
        assertEquals("PENDIENTE", estadoEnLaBase(sesion.getId()));
    }

    @Test
    void noAdmiteDosSesionesParaElMismoTurno() {
        dao.guardar(SesionVideo.pendiente(72L, 7L, 3L));

        assertThrows(PersistenceException.class, () -> {
            dao.guardar(SesionVideo.pendiente(72L, 8L, 3L));
            em.flush();
        });
    }

    @Test
    void actualizarGuardaLaSalaRenovadaParaOtroPaciente() {
        SesionVideo sesion = new SesionVideo(73L, 7L, 3L, "sala-a", "host-a", "guest-a");
        dao.guardar(sesion);
        confirmar();
        sesion.asignarSala(8L, "sala-b", "host-b", "guest-b");

        SesionVideo devuelta = dao.actualizar(sesion);
        confirmar();

        assertEquals("sala-b", devuelta.getSalaId());
        SesionVideo leida = leer(sesion.getId());
        assertEquals(8L, leida.getPacienteId());
        assertEquals("sala-b", leida.getSalaId());
        assertEquals("host-b", leida.getEnlaceProfesional());
        assertEquals("guest-b", leida.getEnlacePaciente());
    }

    @Test
    void listarPendientesDevuelveSoloLasPendientesPorOrdenDeId() {
        SesionVideo primera = SesionVideo.pendiente(74L, 7L, 3L);
        dao.guardar(primera);
        dao.guardar(new SesionVideo(75L, 7L, 3L, "s", "h", "g"));
        SesionVideo cancelada = SesionVideo.pendiente(76L, 7L, 3L);
        cancelada.setEstado(EstadoSesionVideo.CANCELADA);
        dao.guardar(cancelada);
        SesionVideo segunda = SesionVideo.pendiente(77L, 8L, 3L);
        dao.guardar(segunda);
        confirmar();

        assertEquals(List.of(primera.getId(), segunda.getId()),
                dao.listarPendientes().stream().map(SesionVideo::getId).toList());
    }

    @Test
    void completarSiPendienteCompletaLaSalaDelMismoPaciente() {
        SesionVideo sesion = pendienteDeAyer(78L, 7L);

        assertTrue(dao.completarSiPendiente(78L, 7L, "sala-78", "host-78", "guest-78"));
        confirmar();

        SesionVideo leida = leer(sesion.getId());
        assertEquals(EstadoSesionVideo.CREADA, leida.getEstado());
        assertEquals("sala-78", leida.getSalaId());
        assertEquals("host-78", leida.getEnlaceProfesional());
        assertEquals("guest-78", leida.getEnlacePaciente());
        assertTrue(leida.getCreadaEn().isAfter(AYER.plusHours(1)));
    }

    @Test
    void completarSiPendienteNoPisaLaSesionDeOtroPaciente() {
        SesionVideo sesion = pendienteDeAyer(79L, 7L);

        assertFalse(dao.completarSiPendiente(79L, 8L, "sala-79", "host", "guest"));
        confirmar();

        SesionVideo leida = leer(sesion.getId());
        assertEquals(EstadoSesionVideo.PENDIENTE, leida.getEstado());
        assertNull(leida.getSalaId());
    }

    @Test
    void completarSiPendienteNoTocaUnaSesionCancelada() {
        SesionVideo sesion = pendienteDeAyer(80L, 7L);
        assertTrue(dao.cancelarSiPendiente(80L));

        assertFalse(dao.completarSiPendiente(80L, 7L, "sala-80", "host", "guest"));
        confirmar();

        assertEquals("CANCELADA", estadoEnLaBase(sesion.getId()));
        assertNull(leer(sesion.getId()).getSalaId());
    }

    @Test
    void cancelarSiPendienteNoCancelaUnaSalaYaCreada() {
        SesionVideo sesion = new SesionVideo(81L, 7L, 3L, "sala-81", "h", "g");
        dao.guardar(sesion);
        confirmar();

        assertFalse(dao.cancelarSiPendiente(81L));
        assertFalse(dao.cancelarSiPendiente(999L));
        confirmar();

        assertEquals("CREADA", estadoEnLaBase(sesion.getId()));
    }

    @Test
    void buscarPorTurnoDevuelveLaSesionONull() {
        SesionVideo sesion = SesionVideo.pendiente(82L, 7L, 3L);
        dao.guardar(sesion);
        confirmar();

        assertEquals(sesion.getId(), dao.buscarPorTurno(82L).getId());
        assertNull(dao.buscarPorTurno(83L));
    }

    private SesionVideo pendienteDeAyer(Long turnoId, Long pacienteId) {
        SesionVideo sesion = SesionVideo.pendiente(turnoId, pacienteId, 3L);
        sesion.setCreadaEn(AYER);
        dao.guardar(sesion);
        confirmar();
        return sesion;
    }

    private static SesionVideo leer(Long id) {
        return enOtraSesion(otra -> otra.find(SesionVideo.class, id));
    }

    private static Object estadoEnLaBase(Long id) {
        return valorEnLaBase("SELECT estado FROM sesiones_video WHERE id = ?1", id);
    }
}
