package ar.edu.uade.da2.mediconecta.ia.negocio;

/**
 * El modelo no dio una respuesta usable: sin clave configurada, circuito
 * abierto, timeout, error de la API o rechazo. Nunca llega al cliente:
 * ServicioDeIA la atrapa y responde con el respaldo (ADR 0011). El mensaje es
 * solo la causa tecnica, para el log; nunca lleva los sintomas.
 */
public class IANoDisponibleException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public IANoDisponibleException(String causa) {
        super(causa);
    }

    public IANoDisponibleException(String causa, Throwable origen) {
        super(causa, origen);
    }
}
