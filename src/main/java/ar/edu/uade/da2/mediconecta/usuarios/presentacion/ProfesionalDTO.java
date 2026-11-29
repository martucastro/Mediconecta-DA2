package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

import jakarta.json.bind.annotation.JsonbNillable;

/**
 * Vista publica de un profesional: id, nombre y especialidad. A proposito no
 * tiene email ni rol, porque el endpoint que lo devuelve no exige
 * autenticacion.
 *
 * @JsonbNillable: la especialidad es opcional y el contrato la publica como
 * null (SCRUM-144); sin la anotacion JSON-B omitiria el campo.
 */
@JsonbNillable
public class ProfesionalDTO {

    private Long id;
    private String nombre;
    private Especialidad especialidad;

    public ProfesionalDTO() {
    }

    public ProfesionalDTO(Usuario usuario) {
        this.id = usuario.getId();
        this.nombre = usuario.getNombre();
        this.especialidad = usuario.getEspecialidad();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public Especialidad getEspecialidad() {
        return especialidad;
    }

    public void setEspecialidad(Especialidad especialidad) {
        this.especialidad = especialidad;
    }
}
