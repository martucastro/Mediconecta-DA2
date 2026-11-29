package ar.edu.uade.da2.mediconecta.ia.presentacion;

import ar.edu.uade.da2.mediconecta.ia.negocio.SugerenciaDeEspecialidad;
import ar.edu.uade.da2.mediconecta.ia.negocio.SugerenciaDeEspecialidad.Fuente;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;

/**
 * Respuesta de POST /api/ia/especialidad:
 * {"especialidad": "...", "urgente": true|false, "explicacion": "...", "fuente": "IA"|"RESPALDO"}.
 */
public class SugerenciaDTO {

    private final Especialidad especialidad;
    private final boolean urgente;
    private final String explicacion;
    private final Fuente fuente;

    public SugerenciaDTO(SugerenciaDeEspecialidad sugerencia) {
        this.especialidad = sugerencia.especialidad();
        this.urgente = sugerencia.urgente();
        this.explicacion = sugerencia.explicacion();
        this.fuente = sugerencia.fuente();
    }

    public Especialidad getEspecialidad() {
        return especialidad;
    }

    public boolean isUrgente() {
        return urgente;
    }

    public String getExplicacion() {
        return explicacion;
    }

    public Fuente getFuente() {
        return fuente;
    }
}
