package ar.edu.uade.da2.mediconecta.externos.pasarela;

/**
 * Respuesta de la pasarela externa. status vale "approved", "rejected" o
 * "refunded"; transactionId viene sólo cuando el pago se aprobó.
 */
public record PagoExternoResponse(String status, String transactionId) {

    public static final String APPROVED = "approved";
    public static final String REJECTED = "rejected";
    public static final String REFUNDED = "refunded";
}
