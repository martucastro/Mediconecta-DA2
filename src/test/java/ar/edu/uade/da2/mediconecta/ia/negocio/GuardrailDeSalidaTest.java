package ar.edu.uade.da2.mediconecta.ia.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.uade.da2.mediconecta.ia.negocio.SugerenciaDeEspecialidad.Fuente;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Lo que devuelve el modelo se valida siempre, aunque la API haya aplicado el
 * esquema: cualquier cosa fuera del contrato es "sin respuesta".
 */
class GuardrailDeSalidaTest {

    @Test
    void aceptaUnaRespuestaQueCumpleElContrato() {
        SugerenciaDeEspecialidad sugerencia = GuardrailDeSalida.validar(
                "{\"especialidad\":\"PEDIATRIA\",\"urgente\":true,\"explicacion\":\"  Consultá con pediatría.  \"}")
                .orElseThrow();

        assertEquals(Especialidad.PEDIATRIA, sugerencia.especialidad());
        assertTrue(sugerencia.urgente());
        assertEquals("Consultá con pediatría.", sugerencia.explicacion());
        assertEquals(Fuente.IA, sugerencia.fuente());
    }

    @Test
    void aceptaUnaExplicacionDeExactamenteTrescientosCaracteres() {
        String justa = "a".repeat(300);
        assertEquals(justa, GuardrailDeSalida.validar(
                "{\"especialidad\":\"PEDIATRIA\",\"urgente\":false,\"explicacion\":\"" + justa + "\"}")
                .orElseThrow().explicacion());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "no es json",
        "[]",
        "null",
        "{\"especialidad\":\"ADMIN\",\"urgente\":false,\"explicacion\":\"x\"}",
        "{\"especialidad\":\"pediatria\",\"urgente\":false,\"explicacion\":\"x\"}",
        "{\"especialidad\":7,\"urgente\":false,\"explicacion\":\"x\"}",
        "{\"urgente\":false,\"explicacion\":\"x\"}",
        "{\"especialidad\":\"PEDIATRIA\",\"urgente\":\"false\",\"explicacion\":\"x\"}",
        "{\"especialidad\":\"PEDIATRIA\",\"explicacion\":\"x\"}",
        "{\"especialidad\":\"PEDIATRIA\",\"urgente\":false,\"explicacion\":\"   \"}",
        "{\"especialidad\":\"PEDIATRIA\",\"urgente\":false,\"explicacion\":5}",
        "{\"especialidad\":\"PEDIATRIA\",\"urgente\":false}",
        "{\"especialidad\":\"PEDIATRIA\",\"urgente\":false,\"explicacion\":\"x\",\"rol\":\"ADMIN\"}"
    })
    void rechazaTodoLoQueSaleDelContrato(String respuesta) {
        assertTrue(GuardrailDeSalida.validar(respuesta).isEmpty(), respuesta);
    }

    @Test
    void rechazaUnaRespuestaNula() {
        assertTrue(GuardrailDeSalida.validar(null).isEmpty());
    }
}
