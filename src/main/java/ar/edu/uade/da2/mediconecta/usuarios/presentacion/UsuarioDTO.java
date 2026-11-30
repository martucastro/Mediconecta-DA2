package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

/**
 * Vista de un usuario sin su hash de contraseña. Record: JSON-B lo serializa
 * igual que el DTO con getters de antes (mismas claves, en orden
 * lexicografico, y los null omitidos).
 */
public record UsuarioDTO(Long id, String nombre, String email, String rol) {

    public UsuarioDTO(Usuario usuario) {
        this(usuario.getId(), usuario.getNombre(), usuario.getEmail(), usuario.getRol());
    }
}
