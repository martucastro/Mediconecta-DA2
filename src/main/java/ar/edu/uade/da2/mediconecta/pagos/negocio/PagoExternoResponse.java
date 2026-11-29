package ar.edu.uade.da2.mediconecta.pagos.negocio;

/**
 * Respuesta de la pasarela externa. status vale "approved", "rejected" o
 * "refunded"; transactionId viene sólo cuando el pago se aprobó.
 *
 * Vive en pagos.negocio por el mismo motivo que PagoExternoRequest: es la
 * vista del Adapter sobre el contrato del partner, no el tipo interno de la
 * simulación en externos.pasarela.
 */
public record PagoExternoResponse(String status, String transactionId) {

    public static final String APPROVED = "approved";
    public static final String REJECTED = "rejected";
    public static final String REFUNDED = "refunded";
}
