package ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio;

/**
 * Lo que hace falta para repetir una respuesta tal cual: estado HTTP, cuerpo
 * JSON ya serializado y ETag (puede ser null). repetida indica que sale de una
 * clave ya usada y no de ejecutar la operacion.
 *
 * Es independiente de JAX-RS a proposito: la capa de presentacion la arma y la
 * traduce a un Response; el negocio solo la guarda y la devuelve.
 */
public record RespuestaGuardada(int estado, String cuerpo, String etag, boolean repetida) {

    public static RespuestaGuardada nueva(int estado, String cuerpo, String etag) {
        return new RespuestaGuardada(estado, cuerpo, etag, false);
    }
}
