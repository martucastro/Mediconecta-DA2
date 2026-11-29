package ar.edu.uade.da2.mediconecta.ia.negocio;

import ar.edu.uade.da2.mediconecta.ia.negocio.SugerenciaDeEspecialidad.Fuente;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Respaldo determinista del gateway de IA (ADR 0011): reglas de palabras clave
 * a especialidad. Se usa cuando el modelo no esta configurado, no contesta a
 * tiempo, se niega o devuelve algo invalido. No hace red ni guarda nada.
 *
 * Gana la primera regla que coincide, en el orden de REGLAS (pediatria
 * primero: "mi hijo tiene dolor de oido" es para pediatria). Sin coincidencias,
 * CLINICA_MEDICA. Las palabras se comparan enteras, sin tildes ni mayusculas.
 *
 * shortcut: un puñado de palabras por especialidad, sin sinonimos ni errores
 * de tipeo; si el respaldo se usa mucho, ampliar la tabla con casos reales.
 */
public final class ClasificadorPorPalabrasClave {

    private static final Map<Especialidad, Pattern> REGLAS = new LinkedHashMap<>();

    static {
        regla(Especialidad.PEDIATRIA, "mi hijo", "mi hija", "bebe", "nene", "nena", "nino", "nina");
        regla(Especialidad.CARDIOLOGIA, "dolor de pecho", "dolor en el pecho", "palpitaciones", "taquicardia",
                "arritmia", "presion alta", "hipertension");
        regla(Especialidad.PSIQUIATRIA, "ansiedad", "depresion", "angustia", "ataque de panico", "ataques de panico",
                "insomnio", "tristeza");
        regla(Especialidad.NEUROLOGIA, "dolor de cabeza", "migrana", "migranas", "mareo", "mareos", "vertigo",
                "convulsion", "convulsiones", "hormigueo", "entumecimiento");
        regla(Especialidad.OFTALMOLOGIA, "ojo", "ojos", "vision", "vista", "borroso", "conjuntivitis");
        regla(Especialidad.OTORRINOLARINGOLOGIA, "oido", "oidos", "garganta", "nariz", "sinusitis", "amigdalas",
                "ronquera", "zumbido");
        regla(Especialidad.DERMATOLOGIA, "piel", "granos", "acne", "sarpullido", "picazon", "mancha", "manchas",
                "lunar", "erupcion", "eccema");
        regla(Especialidad.GASTROENTEROLOGIA, "dolor de panza", "dolor abdominal", "estomago", "diarrea", "vomito",
                "vomitos", "nauseas", "acidez", "reflujo", "constipacion");
        regla(Especialidad.GINECOLOGIA, "menstruacion", "embarazo", "embarazada", "flujo vaginal", "ovario",
                "ovarios", "utero");
        regla(Especialidad.TRAUMATOLOGIA, "fractura", "esguince", "torcedura", "dolor de rodilla", "dolor de espalda",
                "lumbar", "hueso", "huesos", "articulacion", "tobillo");
    }

    // Signos de alarma: la sugerencia sale urgente, venga del modelo o del respaldo.
    private static final Pattern ALARMA = patron(List.of("dolor de pecho", "dolor en el pecho", "falta de aire",
            "falta el aire", "no puedo respirar", "dificultad para respirar", "perdida de conocimiento",
            "perdi el conocimiento", "me desmaye", "desmayo", "convulsion", "convulsiones", "sangrado abundante",
            "paralisis", "ideas suicidas", "quiero morir"));

    private static final String AVISO_URGENTE =
            " Si es intenso o empeora, llamá al 107 o andá a la guardia más cercana.";

    private ClasificadorPorPalabrasClave() {
    }

    public static SugerenciaDeEspecialidad clasificar(String sintomas) {
        String texto = normalizar(sintomas);
        Especialidad especialidad = REGLAS.entrySet().stream()
                .filter(regla -> regla.getValue().matcher(texto).find())
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(Especialidad.CLINICA_MEDICA);
        boolean urgente = ALARMA.matcher(texto).find();
        String explicacion = "Por las palabras de tu descripción, te sugerimos " + especialidad.etiqueta()
                + ". Es una orientación, no un diagnóstico." + (urgente ? AVISO_URGENTE : "");
        return new SugerenciaDeEspecialidad(especialidad, urgente, explicacion, Fuente.RESPALDO);
    }

    /** Si el texto tiene algun signo de alarma. */
    public static boolean esUrgente(String sintomas) {
        return ALARMA.matcher(normalizar(sintomas)).find();
    }

    private static void regla(Especialidad especialidad, String... palabras) {
        REGLAS.put(especialidad, patron(List.of(palabras)));
    }

    private static Pattern patron(List<String> palabras) {
        return Pattern.compile("\\b(" + String.join("|", palabras) + ")\\b");
    }

    /** Minusculas y sin tildes: "Migraña" y "migrana" son lo mismo. */
    private static String normalizar(String texto) {
        return Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
    }
}
