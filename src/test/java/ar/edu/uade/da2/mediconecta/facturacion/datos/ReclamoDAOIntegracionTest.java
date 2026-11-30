package ar.edu.uade.da2.mediconecta.facturacion.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;
import jakarta.persistence.PersistenceException;

/**
 * registrarIntentoFallido es REQUIRES_NEW: fuera de WildFly la anotacion no
 * abre otra transaccion, asi que corre en la de la prueba. Se verifica el
 * UPDATE condicional contra PostgreSQL, no la independencia de la transaccion.
 */
class ReclamoDAOIntegracionTest extends BaseDeDatosDePrueba {

    private static final LocalDateTime CREACION = LocalDateTime.of(2025, 12, 1, 10, 0);

    private ReclamoDAO dao;

    @BeforeEach
    void crearDao() {
        dao = nuevoDao(ReclamoDAO.class);
    }

    @Test
    void guardarPersisteElReclamoPendienteConLasColumnasOpcionalesNulas() {
        Reclamo reclamo = new Reclamo(30L, 5L, "AUT-1", new BigDecimal("40.00"));
        dao.guardar(reclamo);
        confirmar();

        Reclamo leido = enOtraSesion(otra -> otra.find(Reclamo.class, reclamo.getId()));
        assertEquals(30L, leido.getTurnoId());
        assertEquals(5L, leido.getPacienteId());
        assertEquals("AUT-1", leido.getNumeroAutorizacion());
        assertEquals(new BigDecimal("40.00"), leido.getCoberturaPorcentaje());
        assertEquals(EstadoReclamo.PENDIENTE, leido.getEstado());
        assertEquals(0, leido.getIntentos());
        assertNull(leido.getMonto());
        assertNull(leido.getUltimoError());
        assertNull(leido.getNumeroPresentacion());
        assertEquals(leido.getCreadoEn(), leido.getActualizadoEn());
        assertEquals("PENDIENTE", estadoEnLaBase(reclamo.getId()));
    }

    @Test
    void buscarDevuelveNullSiNoExiste() {
        assertNull(dao.buscar(999L));
    }

    @Test
    void buscarPorTurnoDevuelveElReclamoONull() {
        Reclamo reclamo = reclamo(31L);
        confirmar();

        assertEquals(reclamo.getId(), dao.buscarPorTurno(31L).getId());
        assertNull(dao.buscarPorTurno(32L));
    }

    @Test
    void noAdmiteDosReclamosParaElMismoTurno() {
        reclamo(33L);
        Reclamo duplicado = new Reclamo(33L, 6L, "AUT-2", BigDecimal.TEN);

        assertThrows(PersistenceException.class, () -> {
            dao.guardar(duplicado);
            em.flush();
        });
    }

    @Test
    void listarTodosOrdenaPorFechaDeCreacion() {
        Reclamo nuevo = reclamo(34L);
        nuevo.setCreadoEn(CREACION.plusDays(1));
        Reclamo viejo = reclamo(35L);
        viejo.setCreadoEn(CREACION);
        confirmar();

        assertEquals(List.of(viejo.getId(), nuevo.getId()),
                dao.listarTodos().stream().map(Reclamo::getId).toList());
    }

    @Test
    void registrarIntentoFallidoConReintentosSumaElIntentoYSigaPendiente() {
        Reclamo reclamo = reclamoCreadoAyer(36L);

        dao.registrarIntentoFallido(reclamo.getId(), "Timeout del canal", false);
        confirmar();

        Reclamo leido = dao.buscar(reclamo.getId());
        assertEquals(1, leido.getIntentos());
        assertEquals("Timeout del canal", leido.getUltimoError());
        assertEquals(EstadoReclamo.PENDIENTE, leido.getEstado());
        assertTrue(leido.getActualizadoEn().isAfter(CREACION));
    }

    @Test
    void registrarIntentoFallidoAgotadoLoPasaARevisionManual() {
        Reclamo reclamo = reclamoCreadoAyer(37L);
        reclamo.setIntentos(2);
        confirmar();

        dao.registrarIntentoFallido(reclamo.getId(), null, true);
        confirmar();

        Reclamo leido = dao.buscar(reclamo.getId());
        assertEquals(3, leido.getIntentos());
        assertNull(leido.getUltimoError());
        assertEquals("EN_REVISION_MANUAL", estadoEnLaBase(reclamo.getId()));
    }

    @Test
    void registrarIntentoFallidoRecortaElErrorAlLargoDeLaColumna() {
        Reclamo reclamo = reclamoCreadoAyer(38L);

        dao.registrarIntentoFallido(reclamo.getId(), "x".repeat(Reclamo.MAX_ULTIMO_ERROR + 50), false);
        confirmar();

        assertEquals("x".repeat(Reclamo.MAX_ULTIMO_ERROR), dao.buscar(reclamo.getId()).getUltimoError());
    }

    @Test
    void registrarIntentoFallidoNoTocaUnReclamoQueYaNoEstaPendiente() {
        Reclamo reclamo = reclamoCreadoAyer(39L);
        reclamo.setEstado(EstadoReclamo.ANULADO);
        confirmar();

        dao.registrarIntentoFallido(reclamo.getId(), "Timeout", true);
        confirmar();

        Reclamo leido = dao.buscar(reclamo.getId());
        assertEquals(EstadoReclamo.ANULADO, leido.getEstado());
        assertEquals(0, leido.getIntentos());
        assertNull(leido.getUltimoError());
        assertEquals(CREACION, leido.getActualizadoEn());
    }

    @Test
    void marcarEnviadoGuardaLaRespuestaDeLaObraSocialSoloUnaVez() {
        Reclamo reclamo = reclamoCreadoAyer(40L);

        assertTrue(dao.marcarEnviado(reclamo.getId(), new BigDecimal("8000.00"), "PRES-1"));
        assertFalse(dao.marcarEnviado(reclamo.getId(), new BigDecimal("1.00"), "PRES-2"));
        confirmar();

        Reclamo leido = dao.buscar(reclamo.getId());
        assertEquals(EstadoReclamo.ENVIADO, leido.getEstado());
        assertEquals(new BigDecimal("8000.00"), leido.getMonto());
        assertEquals("PRES-1", leido.getNumeroPresentacion());
        assertTrue(leido.getActualizadoEn().isAfter(CREACION));
    }

    @Test
    void marcarEnviadoDevuelveFalseSiElReclamoNoExiste() {
        assertFalse(dao.marcarEnviado(999L, BigDecimal.ONE, "PRES-1"));
    }

    @Test
    void cambiarEstadoPasaDeDesdeAHaciaConElMotivo() {
        Reclamo reclamo = reclamoCreadoAyer(41L);

        assertTrue(dao.cambiarEstado(reclamo.getId(), EstadoReclamo.PENDIENTE, EstadoReclamo.ANULADO,
                "Turno cancelado"));
        confirmar();

        Reclamo leido = dao.buscar(reclamo.getId());
        assertEquals(EstadoReclamo.ANULADO, leido.getEstado());
        assertEquals("Turno cancelado", leido.getUltimoError());
        assertTrue(leido.getActualizadoEn().isAfter(CREACION));
    }

    @Test
    void cambiarEstadoNoHaceNadaSiElReclamoNoEstaEnDesde() {
        Reclamo reclamo = reclamoCreadoAyer(42L);

        assertFalse(dao.cambiarEstado(reclamo.getId(), EstadoReclamo.EN_REVISION_MANUAL,
                EstadoReclamo.PENDIENTE, "Reintento manual"));
        confirmar();

        Reclamo leido = dao.buscar(reclamo.getId());
        assertEquals(EstadoReclamo.PENDIENTE, leido.getEstado());
        assertNull(leido.getUltimoError());
    }

    @Test
    void cambiarEstadoRecortaElMotivo() {
        Reclamo reclamo = reclamoCreadoAyer(43L);

        dao.cambiarEstado(reclamo.getId(), EstadoReclamo.PENDIENTE, EstadoReclamo.EN_REVISION_MANUAL,
                "m".repeat(Reclamo.MAX_ULTIMO_ERROR + 1));
        confirmar();

        assertEquals(Reclamo.MAX_ULTIMO_ERROR, dao.buscar(reclamo.getId()).getUltimoError().length());
    }

    private Reclamo reclamo(Long turnoId) {
        Reclamo reclamo = new Reclamo(turnoId, 5L, "AUT-" + turnoId, new BigDecimal("40.00"));
        dao.guardar(reclamo);
        return reclamo;
    }

    /** Un reclamo confirmado con fechas fijas: los UPDATE tienen que moverlas. */
    private Reclamo reclamoCreadoAyer(Long turnoId) {
        Reclamo reclamo = reclamo(turnoId);
        reclamo.setCreadoEn(CREACION);
        reclamo.setActualizadoEn(CREACION);
        confirmar();
        return dao.buscar(reclamo.getId());
    }

    private static Object estadoEnLaBase(Long id) {
        return valorEnLaBase("SELECT estado FROM reclamos WHERE id = ?1", id);
    }
}
