package ar.edu.uade.da2.mediconecta.ia.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.uade.da2.mediconecta.ia.negocio.SugerenciaDeEspecialidad.Fuente;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** El respaldo determinista: misma entrada, misma salida, sin red. */
class ClasificadorPorPalabrasClaveTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Tengo palpitaciones desde ayer           | CARDIOLOGIA",
        "Me salió un sarpullido en el brazo       | DERMATOLOGIA",
        "Tengo diarrea y dolor de panza           | GASTROENTEROLOGIA",
        "Se me atrasó la menstruación             | GINECOLOGIA",
        "Tengo migraña muy seguido                | NEUROLOGIA",
        "Veo borroso con el ojo derecho           | OFTALMOLOGIA",
        "Me duele el oído y la garganta           | OTORRINOLARINGOLOGIA",
        "Mi hijo tiene fiebre y le duele el oído  | PEDIATRIA",
        "Tengo mucha ansiedad y no duermo         | PSIQUIATRIA",
        "Me hice un esguince de tobillo           | TRAUMATOLOGIA",
        "Me siento cansado                        | CLINICA_MEDICA",
        "TENGO PALPITACIONES                      | CARDIOLOGIA"
    })
    void sugiereLaEspecialidadPorPalabrasClave(String sintomas, Especialidad esperada) {
        SugerenciaDeEspecialidad sugerencia = ClasificadorPorPalabrasClave.clasificar(sintomas);

        assertEquals(esperada, sugerencia.especialidad());
        assertEquals(Fuente.RESPALDO, sugerencia.fuente());
        assertTrue(sugerencia.explicacion().length() <= 300);
        assertTrue(sugerencia.explicacion().contains(esperada.etiqueta()));
    }

    @Test
    void unaPalabraDentroDeOtraNoCuenta() {
        // "ojo" no tiene que encontrarse dentro de "rojo".
        assertEquals(Especialidad.CLINICA_MEDICA, ClasificadorPorPalabrasClave.clasificar("tengo la cara roja, rojo").especialidad());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Tengo dolor de pecho",
        "siento un dolor en el pecho",
        "me falta el aire, falta de aire",
        "tuve una pérdida de conocimiento",
        "me desmayé en el trabajo",
        "tengo dificultad para respirar"
    })
    void marcaUrgenteLasSenalesDeAlarma(String sintomas) {
        SugerenciaDeEspecialidad sugerencia = ClasificadorPorPalabrasClave.clasificar(sintomas);

        assertTrue(sugerencia.urgente(), sintomas);
        assertTrue(ClasificadorPorPalabrasClave.esUrgente(sintomas));
        assertTrue(sugerencia.explicacion().contains("107"));
        assertTrue(sugerencia.explicacion().length() <= 300);
    }

    @Test
    void sinSenalesDeAlarmaNoEsUrgente() {
        assertFalse(ClasificadorPorPalabrasClave.clasificar("me pica la piel").urgente());
        assertFalse(ClasificadorPorPalabrasClave.esUrgente("me duele la rodilla"));
    }

    @Test
    void elDolorDePechoVaACardiologia() {
        assertEquals(Especialidad.CARDIOLOGIA, ClasificadorPorPalabrasClave.clasificar("dolor de pecho").especialidad());
    }
}
