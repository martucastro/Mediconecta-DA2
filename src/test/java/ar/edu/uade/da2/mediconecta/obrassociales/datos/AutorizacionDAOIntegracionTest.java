package ar.edu.uade.da2.mediconecta.obrassociales.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;

class AutorizacionDAOIntegracionTest extends BaseDeDatosDePrueba {

    private static final LocalDateTime FECHA = LocalDateTime.of(2026, 12, 1, 9, 0);

    private AutorizacionDAO dao;

    @BeforeEach
    void crearDao() {
        dao = nuevoDao(AutorizacionDAO.class);
    }

    @Test
    void guardarPersisteLaAutorizacion() {
        AutorizacionDePrestacion autorizacion = new AutorizacionDePrestacion(
                7L, "420101", "AUT-900", FECHA, 70, new BigDecimal("3600.00"));
        dao.guardar(autorizacion);
        confirmar();

        AutorizacionDePrestacion leida = enOtraSesion(
                otra -> otra.find(AutorizacionDePrestacion.class, autorizacion.getId()));
        assertEquals(7L, leida.getPacienteId());
        assertEquals("420101", leida.getCodigoPrestacion());
        assertEquals("AUT-900", leida.getNumeroAutorizacion());
        assertEquals(FECHA, leida.getFechaAutorizacion());
        assertEquals(70, leida.getPorcentajeCobertura());
        assertEquals(new BigDecimal("3600.00"), leida.getCopago());
    }

    @Test
    void elCopagoEsOpcional() {
        AutorizacionDePrestacion autorizacion = new AutorizacionDePrestacion(
                7L, "420101", "AUT-901", FECHA, 100, null);
        dao.guardar(autorizacion);
        confirmar();

        assertNull(valorEnLaBase("SELECT copago FROM autorizaciones_prestacion WHERE id = ?1",
                autorizacion.getId()));
    }

    @Test
    void listarPorPacienteFiltraYOrdenaPorFechaDeAutorizacion() {
        dao.guardar(new AutorizacionDePrestacion(7L, "420101", "AUT-2", FECHA.plusDays(1), 70, null));
        dao.guardar(new AutorizacionDePrestacion(7L, "420101", "AUT-1", FECHA, 70, null));
        dao.guardar(new AutorizacionDePrestacion(8L, "420101", "AUT-X", FECHA.minusDays(1), 70, null));
        confirmar();

        assertEquals(List.of("AUT-1", "AUT-2"), dao.listarPorPaciente(7L).stream()
                .map(AutorizacionDePrestacion::getNumeroAutorizacion).toList());
        assertEquals(List.of(), dao.listarPorPaciente(9L));
    }
}
