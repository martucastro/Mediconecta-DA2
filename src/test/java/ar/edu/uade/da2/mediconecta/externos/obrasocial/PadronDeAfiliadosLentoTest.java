package ar.edu.uade.da2.mediconecta.externos.obrasocial;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * El afiliado lento demora la respuesta; si el hilo se interrumpe durante la
 * espera, contesta enseguida y conserva la marca de interrupcion para quien
 * lo llamo.
 */
class PadronDeAfiliadosLentoTest {

    @Test
    void unHiloInterrumpidoNoEsperaYConservaLaInterrupcion() throws Exception {
        RespuestaCobertura respuesta = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            Thread.currentThread().interrupt();
            try {
                RespuestaCobertura obtenida = PadronDeAfiliados.evaluar("30777888",
                        PadronDeAfiliados.AFILIADO_LENTO, "CONSULTA");
                assertTrue(Thread.currentThread().isInterrupted());
                return obtenida;
            } finally {
                Thread.interrupted();
            }
        });

        assertEquals(100, respuesta.getPorcentajeCobertura());
    }
}
