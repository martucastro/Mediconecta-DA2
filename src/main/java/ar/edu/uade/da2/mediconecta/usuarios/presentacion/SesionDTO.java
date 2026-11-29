package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

/**
 * Respuesta del login (SCRUM-145): los mismos datos que UsuarioDTO, más el
 * JWT y su vencimiento. Es un DTO aparte y no un campo agregado a UsuarioDTO
 * porque UsuarioDTO también representa a otros usuarios en GET /usuarios y
 * GET /usuarios/{id}, donde nunca corresponde devolver un token ajeno.
 */
public class SesionDTO {

    private Long id;
    private String nombre;
    private String email;
    private String rol;
    private String token;
    private long expiraEn;

    public SesionDTO() {
    }

    public SesionDTO(Usuario usuario, String token, long expiraEn) {
        this.id = usuario.getId();
        this.nombre = usuario.getNombre();
        this.email = usuario.getEmail();
        this.rol = usuario.getRol();
        this.token = token;
        this.expiraEn = expiraEn;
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

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getRol() {
        return rol;
    }

    public void setRol(String rol) {
        this.rol = rol;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    /** Vencimiento del token, en epoch seconds (mismo valor que el claim "exp"). */
    public long getExpiraEn() {
        return expiraEn;
    }

    public void setExpiraEn(long expiraEn) {
        this.expiraEn = expiraEn;
    }
}
