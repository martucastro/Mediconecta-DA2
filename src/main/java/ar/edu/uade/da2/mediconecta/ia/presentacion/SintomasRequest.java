package ar.edu.uade.da2.mediconecta.ia.presentacion;

/** Cuerpo de POST /api/ia/especialidad: {"sintomas": "..."}. */
public class SintomasRequest {

    private String sintomas;

    public String getSintomas() {
        return sintomas;
    }

    public void setSintomas(String sintomas) {
        this.sintomas = sintomas;
    }
}
