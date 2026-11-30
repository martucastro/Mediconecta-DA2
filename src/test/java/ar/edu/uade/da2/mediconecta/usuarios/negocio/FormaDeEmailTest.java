package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.Random;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * java:S8786: la forma del email ya no se valida con
 * [^\s@]+@[^\s@]+\.[^\s@]+, que retrocede de forma super-lineal. Estas
 * pruebas usan esa expresion como oraculo: la validacion nueva tiene que
 * aceptar y rechazar exactamente lo mismo.
 */
class FormaDeEmailTest {

    // La regex anterior con backtracking se conserva a proposito como oraculo de la prueba; no corre en produccion.
    @SuppressWarnings("java:S8786")
    private static final Pattern EXPRESION_ANTERIOR = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");

    @ParameterizedTest
    @ValueSource(strings = {"ana@test.com", "a@b.c", "a.b@c.d.e", "a@b..c", "a@.b.c", "x@y.z.", "ñ@ü.ar",
            "a@b c.d", "", "@", "a@", "@b.c", "a@b", "a@.c", "a@b.", "a@@b.c", "a@b@c.d", "a b@c.d",
            "a@b c.d", "a@b.c ", "\ta@b.c", "a@b.c\n", "a@b.c\r", "a@b\u000Bc.d", "a@b\fc.d", ".@..", "a@...",
            "a@b.c@", "@@.."})
    void aceptaYRechazaLoMismoQueLaExpresionAnterior(String email) {
        assertEquals(EXPRESION_ANTERIOR.matcher(email).matches(), ServicioDeUsuarios.tieneFormaDeEmail(email),
                () -> "Distinto resultado para [" + email + "]");
    }

    @Test
    void coincideConLaExpresionAnteriorEnMilesDeTextosAlAzar() {
        char[] alfabeto = {'a', 'b', '@', '.', ' ', '\t', '\n', '\u000B', ' ', 'z'};
        Random azar = new Random(42);
        for (int i = 0; i < 20_000; i++) {
            StringBuilder texto = new StringBuilder();
            int largo = azar.nextInt(9);
            for (int j = 0; j < largo; j++) {
                texto.append(alfabeto[azar.nextInt(alfabeto.length)]);
            }
            String email = texto.toString();
            assertEquals(EXPRESION_ANTERIOR.matcher(email).matches(), ServicioDeUsuarios.tieneFormaDeEmail(email),
                    () -> "Distinto resultado para [" + email + "]");
        }
    }

    @Test
    void unaEntradaAdversariaLargaSeRechazaEnseguida() {
        // Un dominio largo con puntos que termina en un espacio: la expresion anterior
        // probaba cada punto como separador antes de fallar (tiempo cuadratico).
        String adversaria = "a@" + "b.".repeat(100_000) + " ";

        assertTimeoutPreemptively(Duration.ofMillis(500),
                () -> assertFalse(ServicioDeUsuarios.tieneFormaDeEmail(adversaria)));
    }
}
