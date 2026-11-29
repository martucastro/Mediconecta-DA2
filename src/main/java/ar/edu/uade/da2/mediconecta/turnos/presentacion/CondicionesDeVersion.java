package ar.edu.uade.da2.mediconecta.turnos.presentacion;

import java.util.HashSet;
import java.util.Set;

/**
 * ETag e If-Match / If-None-Match de un turno (SCRUM-141), segun RFC 9110.
 *
 * El ETag de un turno es su @Version entre comillas ("3"): cambia con cada
 * cambio del turno y es fuerte, asi que sirve para las dos condiciones.
 *
 * - If-None-Match (lecturas) usa comparacion debil: W/"3" tambien coincide con
 *   "3". Si coincide, la respuesta es 304 sin cuerpo.
 * - If-Match (confirmar, cancelar) usa comparacion fuerte: una etiqueta debil
 *   nunca coincide. Si ninguna coincide, 412. "*" coincide con cualquier
 *   version del recurso, que es lo mismo que no pedir precondicion.
 *
 * Una etiqueta que no es una version (texto, comillas mal puestas) se ignora:
 * nunca coincide con nada.
 */
final class CondicionesDeVersion {

    private static final String DEBIL = "W/";

    private CondicionesDeVersion() {
    }

    static String etag(Long version) {
        return "\"" + version + "\"";
    }

    /** true si el If-None-Match coincide con la version: el cliente ya la tiene (304). */
    static boolean coincideIfNoneMatch(String encabezado, Long version) {
        if (encabezado == null || version == null) {
            return false;
        }
        for (String etiqueta : encabezado.split(",")) {
            String limpia = etiqueta.trim();
            if (limpia.equals("*")) {
                return true;
            }
            if (limpia.startsWith(DEBIL)) {
                limpia = limpia.substring(DEBIL.length());
            }
            if (version.equals(versionDe(limpia))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Las versiones que acepta el If-Match, o null si no hay precondicion (no
     * vino el encabezado, o vino "*"). Un conjunto vacio significa que ninguna
     * etiqueta puede coincidir: el servicio responde 412.
     */
    static Set<Long> versionesDeIfMatch(String encabezado) {
        if (encabezado == null) {
            return null;
        }
        Set<Long> versiones = new HashSet<>();
        for (String etiqueta : encabezado.split(",")) {
            String limpia = etiqueta.trim();
            if (limpia.equals("*")) {
                return null;
            }
            Long version = versionDe(limpia);
            if (version != null) {
                versiones.add(version);
            }
        }
        return versiones;
    }

    // "3" -> 3. Sin comillas, debil o no numerica -> null.
    private static Long versionDe(String etiqueta) {
        if (etiqueta.length() < 3 || !etiqueta.startsWith("\"") || !etiqueta.endsWith("\"")) {
            return null;
        }
        try {
            return Long.valueOf(etiqueta.substring(1, etiqueta.length() - 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
