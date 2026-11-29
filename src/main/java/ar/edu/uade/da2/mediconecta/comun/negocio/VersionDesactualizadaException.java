package ar.edu.uade.da2.mediconecta.comun.negocio;

import jakarta.ejb.ApplicationException;

/**
 * El cliente pidio cambiar un recurso con If-Match y la version que mando ya
 * no es la vigente: otro pedido lo cambio desde que lo leyo (SCRUM-141). Se
 * traduce a HTTP 412 Precondition Failed.
 *
 * rollback = true por el mismo motivo que ConflictoDeNegocioException: es un
 * problema del pedido, no del servidor, y no tiene que quedar nada a medias.
 */
@ApplicationException(rollback = true)
public class VersionDesactualizadaException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public VersionDesactualizadaException(String mensaje) {
        super(mensaje);
    }
}
