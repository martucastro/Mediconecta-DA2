package ar.edu.uade.da2.mediconecta.usuarios.datos;

/**
 * Especialidad de un profesional (SCRUM-144). Es una lista cerrada a proposito:
 * la sugerencia de la IA tiene que caer en uno de estos valores para poder
 * filtrar el listado de profesionales (ADR 0011). Se guarda como texto
 * (EnumType.STRING) y viaja en el JSON con el nombre de la constante.
 */
public enum Especialidad {
    CLINICA_MEDICA("Clínica médica"),
    CARDIOLOGIA("Cardiología"),
    DERMATOLOGIA("Dermatología"),
    GASTROENTEROLOGIA("Gastroenterología"),
    GINECOLOGIA("Ginecología"),
    NEUROLOGIA("Neurología"),
    OFTALMOLOGIA("Oftalmología"),
    OTORRINOLARINGOLOGIA("Otorrinolaringología"),
    PEDIATRIA("Pediatría"),
    PSIQUIATRIA("Psiquiatría"),
    TRAUMATOLOGIA("Traumatología");

    private final String etiqueta;

    Especialidad(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    /** Nombre para mostrar, en español. */
    public String etiqueta() {
        return etiqueta;
    }
}
