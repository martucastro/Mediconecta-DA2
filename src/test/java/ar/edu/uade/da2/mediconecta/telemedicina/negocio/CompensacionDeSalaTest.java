package ar.edu.uade.da2.mediconecta.telemedicina.negocio;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.transaction.Transactional;

/**
 * Compensacion de la sala huerfana (DEF-10): el proveedor creo la sala, pero la
 * transaccion que la pidio no llego a confirmarse. El rollback borra la fila
 * SesionVideo y no la sala, asi que la elimina CompensacionDeSala.
 */
@ExtendWith(MockitoExtension.class)
class CompensacionDeSalaTest {

    private static final SalaCreada SALA = new SalaCreada(7L, "MediConecta-sala-7");

    @Mock
    private ProveedorDeVideoAdapter proveedor;

    @InjectMocks
    private CompensacionDeSala compensacion;

    @Test
    void siLaTransaccionRevierteDespuesDeCrearLaSalaLaSalaSeElimina() {
        compensacion.alFallarLaTransaccion(SALA);

        verify(proveedor).eliminarSala("MediConecta-sala-7");
    }

    @Test
    void siElProveedorNoEliminaLaSalaQuedaUnWarningParaConciliarYNoLanza() {
        doThrow(new ProveedorDeVideoNoDisponibleException("caido")).when(proveedor)
                .eliminarSala("MediConecta-sala-7");
        Logger logger = Logger.getLogger(CompensacionDeSala.class.getName());
        List<LogRecord> registros = new ArrayList<>();
        Handler captura = new Handler() {
            @Override
            public void publish(LogRecord registro) {
                registros.add(registro);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(captura);
        try {
            assertDoesNotThrow(() -> compensacion.alFallarLaTransaccion(SALA));
        } finally {
            logger.removeHandler(captura);
        }

        LogRecord aviso = registros.stream().filter(r -> r.getLevel() == Level.WARNING).findFirst().orElseThrow();
        // Con el turno y la sala, para conciliar a mano.
        assertTrue(aviso.getMessage().contains("turno 7"));
        assertTrue(aviso.getMessage().contains("MediConecta-sala-7"));
        assertTrue(aviso.getMessage().contains("Conciliar a mano"));
    }

    @Test
    void soloCorreCuandoLaTransaccionFallaYFueraDeElla() throws Exception {
        Method metodo = CompensacionDeSala.class.getMethod("alFallarLaTransaccion", SalaCreada.class);

        // AFTER_FAILURE: con la confirmacion exitosa el contenedor no lo invoca,
        // asi que el camino feliz no elimina ninguna sala.
        assertEquals(TransactionPhase.AFTER_FAILURE,
                metodo.getParameters()[0].getAnnotation(Observes.class).during());
        assertNull(metodo.getAnnotation(Transactional.class));
    }

    @Test
    void sinDependenciasLaCompensacionIgualNoLanza() {
        // Nadie atrapa lo que lance despues del rollback: todo termina en el log.
        CompensacionDeSala proxy = new CompensacionDeSala();

        assertDoesNotThrow(() -> proxy.alFallarLaTransaccion(new SalaCreada(1L, "MediConecta-1")));
    }
}
