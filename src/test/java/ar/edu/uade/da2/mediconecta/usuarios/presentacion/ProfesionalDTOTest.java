package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

import jakarta.json.bind.annotation.JsonbNillable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

/**
 * ProfesionalDTO es lo que sale por un endpoint publico (sin autenticacion):
 * si alguien le agrega un campo, estas pruebas fallan antes de que ese dato
 * (por ejemplo el email) quede expuesto sin que nadie lo note.
 */
class ProfesionalDTOTest {

    @Test
    void soloTieneLosCamposIdNombreYEspecialidad() {
        Set<String> campos = new TreeSet<>();
        for (Field campo : ProfesionalDTO.class.getDeclaredFields()) {
            // Los campos estaticos o sinteticos los agregan las herramientas de cobertura y JSON-B no los publica.
            if (!campo.isSynthetic() && !Modifier.isStatic(campo.getModifiers())) {
                campos.add(campo.getName());
            }
        }
        assertEquals(Set.of("id", "nombre", "especialidad"), campos);
    }

    @Test
    void soloExponeLosGettersDeIdNombreYEspecialidad() {
        Set<String> getters = new TreeSet<>();
        for (Method metodo : ProfesionalDTO.class.getDeclaredMethods()) {
            if (metodo.getName().startsWith("get")) {
                getters.add(metodo.getName());
            }
        }
        assertEquals(Set.of("getId", "getNombre", "getEspecialidad"), getters);
    }

    @Test
    void copiaIdYNombreDelUsuario() {
        Usuario usuario = new Usuario("Diego Martinez", "diego@mediconecta.com", "PROFESIONAL", "hash");
        usuario.setId(5L);

        ProfesionalDTO dto = new ProfesionalDTO(usuario);

        assertEquals(5L, dto.getId());
        assertEquals("Diego Martinez", dto.getNombre());
        assertNull(dto.getEspecialidad());
    }

    @Test
    void copiaLaEspecialidadDelUsuario() {
        Usuario usuario = new Usuario("Diego Martinez", "diego@mediconecta.com", "PROFESIONAL", "hash");
        usuario.setEspecialidad(Especialidad.NEUROLOGIA);

        assertEquals(Especialidad.NEUROLOGIA, new ProfesionalDTO(usuario).getEspecialidad());
    }

    @Test
    void laEspecialidadNulaSaleComoNullEnElJson() {
        // Contrato: "especialidad": "<enum>" | null. JSON-B omite los null salvo @JsonbNillable.
        assertNotNull(ProfesionalDTO.class.getAnnotation(JsonbNillable.class));
    }
}
