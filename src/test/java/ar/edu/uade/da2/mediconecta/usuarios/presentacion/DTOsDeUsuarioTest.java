package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

/**
 * UsuarioDTO y SesionDTO copian del Usuario solo lo publicable: nunca el hash
 * de la contraseña ni la especialidad. Los nombres de los componentes son las
 * claves del JSON, asi que tambien se fijan aca.
 */
class DTOsDeUsuarioTest {

    private static Usuario usuario() {
        Usuario usuario = new Usuario();
        usuario.setId(9L);
        usuario.setNombre("Ana Pérez");
        usuario.setEmail("ana@test.com");
        usuario.setRol("PROFESIONAL");
        usuario.setContrasenaHash("hash-secreto");
        usuario.setEspecialidad(Especialidad.CARDIOLOGIA);
        return usuario;
    }

    @Test
    void usuarioDtoCopiaIdNombreEmailYRol() {
        assertEquals(new UsuarioDTO(9L, "Ana Pérez", "ana@test.com", "PROFESIONAL"), new UsuarioDTO(usuario()));
    }

    @Test
    void sesionDtoAgregaElTokenYSuVencimiento() {
        SesionDTO sesion = new SesionDTO(usuario(), "un.jwt", 1_700_000_000L);

        assertEquals(new SesionDTO(9L, "Ana Pérez", "ana@test.com", "PROFESIONAL", "un.jwt", 1_700_000_000L), sesion);
    }

    @Test
    void lasClavesDelJsonSonLasDeSiempreYNuncaIncluyenElHash() {
        assertEquals(List.of("id", "nombre", "email", "rol"), componentes(UsuarioDTO.class));
        assertEquals(List.of("id", "nombre", "email", "rol", "token", "expiraEn"), componentes(SesionDTO.class));
        assertFalse(new UsuarioDTO(usuario()).toString().contains("hash-secreto"));
    }

    @Test
    void elUsuarioConservaLoQueSeLeAsigna() {
        Usuario usuario = usuario();

        assertEquals("hash-secreto", usuario.getContrasenaHash());
        assertEquals(Especialidad.CARDIOLOGIA, usuario.getEspecialidad());
    }

    private static List<String> componentes(Class<? extends Record> tipo) {
        return Arrays.stream(tipo.getRecordComponents()).map(c -> c.getName()).toList();
    }
}
