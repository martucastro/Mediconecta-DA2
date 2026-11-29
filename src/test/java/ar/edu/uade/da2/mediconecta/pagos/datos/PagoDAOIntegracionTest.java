package ar.edu.uade.da2.mediconecta.pagos.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;
import jakarta.persistence.FlushModeType;

/**
 * Los metodos REQUIRES_NEW se prueban dentro de la transaccion de la prueba:
 * fuera de WildFly no hay interceptor de EJB, asi que la anotacion no abre una
 * transaccion propia. Lo que se verifica aca es la escritura en la base, no la
 * independencia de la transaccion (eso lo garantiza el contenedor).
 */
class PagoDAOIntegracionTest extends BaseDeDatosDePrueba {

    private static final LocalDateTime FECHA = LocalDateTime.of(2026, 12, 7, 9, 30);

    private PagoDAO dao;

    @BeforeEach
    void crearDao() {
        dao = nuevoDao(PagoDAO.class);
    }

    @Test
    void guardarPersisteElPagoPendienteConElEstadoComoTexto() {
        LocalDateTime antes = LocalDateTime.now().minusSeconds(1);
        Pago pago = new Pago(10L, new BigDecimal("15000.50"), "ARS");
        dao.guardar(pago);
        confirmar();

        Pago leido = enOtraSesion(otra -> otra.find(Pago.class, pago.getId()));
        assertEquals(10L, leido.getTurnoId());
        assertEquals(new BigDecimal("15000.50"), leido.getMonto());
        assertEquals("ARS", leido.getMoneda());
        assertEquals(EstadoPago.PENDIENTE, leido.getEstado());
        assertNull(leido.getIdTransaccionExterna());
        assertTrue(leido.getFecha().isAfter(antes));
        assertEquals("PENDIENTE", valorEnLaBase("SELECT estado FROM pagos WHERE id = ?1", pago.getId()));
    }

    @Test
    void guardarEnNuevaTransaccionDevuelveElMismoPagoYaConId() {
        Pago pago = new Pago(11L, new BigDecimal("500.00"), "USD");

        Pago devuelto = dao.guardarEnNuevaTransaccion(pago);
        confirmar();

        assertSame(pago, devuelto);
        Pago leido = enOtraSesion(otra -> otra.find(Pago.class, devuelto.getId()));
        assertEquals("USD", leido.getMoneda());
        assertEquals(new BigDecimal("500.00"), leido.getMonto());
    }

    @Test
    void actualizarEnNuevaTransaccionGuardaElRechazo() {
        Pago pago = pagoGuardado(12L, "100.00");
        confirmar();
        pago.setEstado(EstadoPago.RECHAZADO);

        Pago devuelto = dao.actualizarEnNuevaTransaccion(pago);
        confirmar();

        assertEquals(EstadoPago.RECHAZADO, devuelto.getEstado());
        assertEquals("RECHAZADO", valorEnLaBase("SELECT estado FROM pagos WHERE id = ?1", pago.getId()));
    }

    @Test
    void registrarCompensacionGuardaElReembolsoConSuIdDeTransaccion() {
        Pago pago = pagoGuardado(13L, "2500.00");
        pago.setEstado(EstadoPago.APROBADO);
        pago.setIdTransaccionExterna("TX-OLD");
        confirmar();

        dao.registrarCompensacion(pago.getId(), EstadoPago.REEMBOLSADO, "TX-123");
        confirmar();

        Pago leido = enOtraSesion(otra -> otra.find(Pago.class, pago.getId()));
        assertEquals(EstadoPago.REEMBOLSADO, leido.getEstado());
        assertEquals("TX-123", leido.getIdTransaccionExterna());
    }

    @Test
    void registrarCompensacionPendienteSinIdDeTransaccion() {
        Pago pago = pagoGuardado(14L, "2500.00");
        pago.setIdTransaccionExterna("TX-OLD");
        confirmar();

        dao.registrarCompensacion(pago.getId(), EstadoPago.COMPENSACION_PENDIENTE, null);
        confirmar();

        assertEquals("COMPENSACION_PENDIENTE",
                valorEnLaBase("SELECT estado FROM pagos WHERE id = ?1", pago.getId()));
        assertNull(valorEnLaBase("SELECT idTransaccionExterna FROM pagos WHERE id = ?1", pago.getId()));
    }

    @Test
    void sincronizarMandaALaBaseLosCambiosPendientes() {
        Pago pago = pagoGuardado(15L, "300.00");
        // Con COMMIT las consultas no vacian el contexto: solo sincronizar lo hace.
        em.setFlushMode(FlushModeType.COMMIT);
        pago.setEstado(EstadoPago.APROBADO);
        assertEquals("PENDIENTE", estadoEnEstaTransaccion(pago.getId()));

        dao.sincronizar();

        assertEquals("APROBADO", estadoEnEstaTransaccion(pago.getId()));
    }

    @Test
    void actualizarMergeaElPagoDesacoplado() {
        Pago pago = pagoGuardado(16L, "300.00");
        confirmar();
        pago.setEstado(EstadoPago.INCIERTO);
        pago.setIdTransaccionExterna("TX-9");

        Pago devuelto = dao.actualizar(pago);
        confirmar();

        assertEquals(EstadoPago.INCIERTO, devuelto.getEstado());
        Pago leido = enOtraSesion(otra -> otra.find(Pago.class, pago.getId()));
        assertEquals(EstadoPago.INCIERTO, leido.getEstado());
        assertEquals("TX-9", leido.getIdTransaccionExterna());
    }

    @Test
    void buscarPorIdDevuelveElPagoONullSiNoExiste() {
        Pago pago = pagoGuardado(17L, "42.00");
        confirmar();

        assertEquals(new BigDecimal("42.00"), dao.buscarPorId(pago.getId()).getMonto());
        assertNull(dao.buscarPorId(999L));
    }

    @Test
    void listarPorTurnoFiltraYOrdenaPorFecha() {
        Pago segundo = pagoGuardado(20L, "200.00");
        segundo.setFecha(FECHA.plusMinutes(5));
        Pago primero = pagoGuardado(20L, "100.00");
        primero.setFecha(FECHA);
        pagoGuardado(21L, "999.00").setFecha(FECHA.minusDays(1));
        confirmar();

        assertEquals(List.of(primero.getId(), segundo.getId()),
                dao.listarPorTurno(20L).stream().map(Pago::getId).toList());
        assertEquals(List.of(), dao.listarPorTurno(22L));
    }

    private Pago pagoGuardado(Long turnoId, String monto) {
        Pago pago = new Pago(turnoId, new BigDecimal(monto), "ARS");
        dao.guardar(pago);
        return pago;
    }

    private Object estadoEnEstaTransaccion(Long id) {
        return em.createNativeQuery("SELECT estado FROM pagos WHERE id = ?1")
                .setParameter(1, id)
                .getSingleResult();
    }
}
