package ar.edu.uade.da2.mediconecta.turnos.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

/** Reglas de RFC 9110 para el ETag de un turno (SCRUM-141). */
class CondicionesDeVersionTest {

    @Test
    void elEtagEsLaVersionEntreComillas() {
        assertEquals("\"3\"", CondicionesDeVersion.etag(3L));
    }

    // ---- If-None-Match: comparacion debil ---------------------------------

    @Test
    void ifNoneMatchCoincideConLaMismaVersion() {
        assertTrue(CondicionesDeVersion.coincideIfNoneMatch("\"3\"", 3L));
        assertFalse(CondicionesDeVersion.coincideIfNoneMatch("\"2\"", 3L));
    }

    @Test
    void ifNoneMatchAceptaEtiquetasDebilesListasYAsterisco() {
        assertTrue(CondicionesDeVersion.coincideIfNoneMatch("W/\"3\"", 3L));
        assertTrue(CondicionesDeVersion.coincideIfNoneMatch("\"1\", \"3\"", 3L));
        assertTrue(CondicionesDeVersion.coincideIfNoneMatch("*", 3L));
    }

    @Test
    void ifNoneMatchAusenteOMalFormadoNoCoincide() {
        assertFalse(CondicionesDeVersion.coincideIfNoneMatch(null, 3L));
        assertFalse(CondicionesDeVersion.coincideIfNoneMatch("3", 3L));
        assertFalse(CondicionesDeVersion.coincideIfNoneMatch("\"tres\"", 3L));
    }

    // ---- If-Match: comparacion fuerte -------------------------------------

    @Test
    void ifMatchAusenteOAsteriscoEsSinPrecondicion() {
        assertNull(CondicionesDeVersion.versionesDeIfMatch(null));
        assertNull(CondicionesDeVersion.versionesDeIfMatch("*"));
    }

    @Test
    void ifMatchDevuelveLasVersionesDeLaLista() {
        assertEquals(Set.of(3L), CondicionesDeVersion.versionesDeIfMatch("\"3\""));
        assertEquals(Set.of(3L, 4L), CondicionesDeVersion.versionesDeIfMatch("\"3\", \"4\""));
    }

    @Test
    void ifMatchConEtiquetaDebilOMalFormadaNoAceptaNinguna() {
        // Conjunto vacio: el servicio responde 412.
        assertEquals(Set.of(), CondicionesDeVersion.versionesDeIfMatch("W/\"3\""));
        assertEquals(Set.of(), CondicionesDeVersion.versionesDeIfMatch("3"));
        assertEquals(Set.of(), CondicionesDeVersion.versionesDeIfMatch("\"\""));
    }
}
