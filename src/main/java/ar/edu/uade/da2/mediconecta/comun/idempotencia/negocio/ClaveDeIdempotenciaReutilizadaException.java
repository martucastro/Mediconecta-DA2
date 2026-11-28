package ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio;

import jakarta.ejb.ApplicationException;

/**
 * Llego una Idempotency-Key que el mismo usuario ya habia usado con otro
 * pedido (otra operacion u otros datos). No se puede devolver la respuesta
 * guardada, porque era de otra cosa, ni ejecutar el pedido nuevo, porque la
 * clave ya identifica a otro. Se traduce a HTTP 422 (SCRUM-141).
 */
@ApplicationException(rollback = true)
public class ClaveDeIdempotenciaReutilizadaException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ClaveDeIdempotenciaReutilizadaException(String mensaje) {
        super(mensaje);
    }
}
