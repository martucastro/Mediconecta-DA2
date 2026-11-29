package ar.edu.uade.da2.mediconecta.ia.negocio;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;

/**
 * Lo que devuelve el gateway de IA: una especialidad de la lista cerrada, si
 * hay signos de alarma, una explicacion breve en texto plano y quien la
 * produjo (el modelo o el respaldo por palabras clave).
 */
public record SugerenciaDeEspecialidad(Especialidad especialidad, boolean urgente, String explicacion,
        Fuente fuente) {

    public enum Fuente { IA, RESPALDO }

    /** La misma sugerencia, marcada como urgente. */
    public SugerenciaDeEspecialidad conUrgencia() {
        return new SugerenciaDeEspecialidad(especialidad, true, explicacion, fuente);
    }
}
