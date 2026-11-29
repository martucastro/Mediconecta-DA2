package ar.edu.uade.da2.mediconecta.ia.negocio;

import ar.edu.uade.da2.mediconecta.ia.negocio.SugerenciaDeEspecialidad.Fuente;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Guardrail de salida del gateway de IA (ADR 0011): la respuesta del modelo se
 * valida SIEMPRE, aunque la API haya aplicado el esquema JSON. Lo que no
 * cumpla exactamente el contrato es "sin respuesta" y ServicioDeIA cae al
 * respaldo; nunca se devuelve ni se corrige a medias.
 *
 * Contrato: un objeto con exactamente especialidad (texto, una constante de
 * Especialidad), urgente (booleano) y explicacion (texto no vacio, hasta
 * MAXIMO_EXPLICACION caracteres despues de recortar espacios).
 *
 * Usa el Jackson que trae el SDK de Claude (WEB-INF/lib).
 */
final class GuardrailDeSalida {

    static final int MAXIMO_EXPLICACION = 300;

    private static final Set<String> CAMPOS = Set.of("especialidad", "urgente", "explicacion");
    private static final Set<String> ESPECIALIDADES =
            Set.copyOf(Arrays.stream(Especialidad.values()).map(Especialidad::name).toList());
    private static final ObjectMapper JSON = new ObjectMapper();

    private GuardrailDeSalida() {
    }

    static Optional<SugerenciaDeEspecialidad> validar(String respuesta) {
        if (respuesta == null) {
            return Optional.empty();
        }
        JsonNode raiz;
        try {
            raiz = JSON.readTree(respuesta);
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
        if (raiz == null || !raiz.isObject() || !CAMPOS.equals(nombres(raiz))) {
            return Optional.empty();
        }
        JsonNode especialidad = raiz.get("especialidad");
        JsonNode urgente = raiz.get("urgente");
        JsonNode explicacion = raiz.get("explicacion");
        if (!especialidad.isTextual() || !ESPECIALIDADES.contains(especialidad.asText())
                || !urgente.isBoolean() || !explicacion.isTextual()) {
            return Optional.empty();
        }
        String texto = explicacion.asText().strip();
        if (texto.isEmpty() || texto.length() > MAXIMO_EXPLICACION) {
            return Optional.empty();
        }
        return Optional.of(new SugerenciaDeEspecialidad(Especialidad.valueOf(especialidad.asText()),
                urgente.asBoolean(), texto, Fuente.IA));
    }

    private static Set<String> nombres(JsonNode objeto) {
        java.util.Set<String> nombres = new java.util.HashSet<>();
        objeto.fieldNames().forEachRemaining(nombres::add);
        return nombres;
    }
}
