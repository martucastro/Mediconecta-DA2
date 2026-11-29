package ar.edu.uade.da2.mediconecta;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.transaction.NotSupportedException;
import jakarta.transaction.SystemException;
import jakarta.transaction.UserTransaction;

/** El arranque completo de ReparacionDeEsquema y sus fallas sin transaccion abierta. */
@ExtendWith(MockitoExtension.class)
class ReparacionDeEsquemaArranqueTest {

    @Mock
    private EntityManager em;
    @Mock
    private UserTransaction transaccion;

    @InjectMocks
    private ReparacionDeEsquema reparacion;

    @Test
    void alDesplegarCorreLasTresReparacionesCadaUnaEnSuTransaccion() throws Exception {
        Query vacia = mock(Query.class);
        when(vacia.getResultList()).thenReturn(List.of());
        when(em.createNativeQuery(contains("pg_constraint"))).thenReturn(vacia);
        Query lista = mock(Query.class);
        when(lista.getSingleResult()).thenReturn(1);
        when(em.createNativeQuery(contains("SELECT CASE"))).thenReturn(lista);
        Query alter = mock(Query.class);
        when(em.createNativeQuery(startsWith("ALTER TABLE IF EXISTS sesiones_video"))).thenReturn(alter);

        reparacion.repararEsquema();

        InOrder orden = inOrder(em, transaccion);
        orden.verify(em, times(3)).createNativeQuery(contains("pg_constraint"));
        orden.verify(em).createNativeQuery(contains("SELECT CASE"));
        orden.verify(em, times(3)).createNativeQuery(startsWith("ALTER TABLE IF EXISTS sesiones_video"));
        verify(transaccion, times(3)).begin();
        verify(transaccion, times(3)).commit();
    }

    @Test
    void siNiSiquieraSePuedeAbrirLaTransaccionElDespliegueSigue() throws Exception {
        doThrow(new NotSupportedException("transaccion anidada")).when(transaccion).begin();
        doThrow(new IllegalStateException("sin transaccion")).when(transaccion).rollback();

        reparacion.repararEsquema();

        verify(transaccion, times(3)).rollback();
        verify(transaccion, never()).commit();
        verify(em, never()).createNativeQuery(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void unCheckQueNoEsDeEstadoNoSeQuita() throws Exception {
        Query checks = mock(Query.class);
        when(checks.getResultList()).thenReturn(
                List.<Object>of((Object) new Object[] {"pagos_monto_check", "CHECK ((monto >= (0)::numeric))"}));
        when(em.createNativeQuery(contains("to_regclass('pagos')"))).thenReturn(checks);
        Query vacia = mock(Query.class);
        when(vacia.getResultList()).thenReturn(List.of());
        when(em.createNativeQuery(contains("to_regclass('reclamos')"))).thenReturn(vacia);
        when(em.createNativeQuery(contains("to_regclass('sesiones_video')"))).thenReturn(vacia);

        reparacion.quitarRestriccionesDesactualizadas();

        verify(em, never()).createNativeQuery(startsWith("ALTER"));
        verify(transaccion).commit();
    }

    @Test
    void unRollbackQueFallaTrasUnCommitFallidoNoSePropaga() throws Exception {
        Query lista = mock(Query.class);
        when(lista.getSingleResult()).thenReturn(1);
        when(em.createNativeQuery(contains("SELECT CASE"))).thenReturn(lista);
        doThrow(new SystemException("commit")).when(transaccion).commit();
        doThrow(new SystemException("rollback")).when(transaccion).rollback();

        reparacion.asegurarUnicoPorTurnoEnNotificaciones();

        verify(transaccion).rollback();
    }
}
