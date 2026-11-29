package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

/**
 * Respuesta del login (SCRUM-145): los mismos datos que UsuarioDTO, más el
 * JWT y su vencimiento (expiraEn, en epoch seconds: el mismo valor que el
 * claim "exp"). Es un DTO aparte y no un campo agregado a UsuarioDTO
 * porque UsuarioDTO también representa a otros usuarios en GET /usuarios y
 * GET /usuarios/{id}, donde nunca corresponde devolver un token ajeno.
 */
public record SesionDTO(Long id, String nombre, String email, String rol, String token, long expiraEn) {

    public SesionDTO(Usuario usuario, String token, long expiraEn) {
        this(usuario.getId(), usuario.getNombre(), usuario.getEmail(), usuario.getRol(), token, expiraEn);
    }
}
