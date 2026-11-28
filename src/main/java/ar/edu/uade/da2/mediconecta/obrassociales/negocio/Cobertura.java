package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import java.math.BigDecimal;

/**
 * Resultado de preguntarle a la obra social por una prestación, en los términos
 * de MediConecta. Es lo único que sale del componente: ningún tipo del contrato
 * SOAP llega a quien lo invoca.
 *
 * numeroAutorizacion es nulo en una consulta, y también cuando la prestación no
 * quedó autorizada.
 *
 * pendienteDeValidacion es true solo en el fallback de una obra social que no
 * respondio (SCRUM-146): ni autorizada ni rechazada, sin resolver todavia.
 */
public record Cobertura(
        boolean autorizada,
        int porcentaje,
        BigDecimal copago,
        String numeroAutorizacion,
        String mensaje,
        boolean pendienteDeValidacion) {

    /** Una cobertura ya resuelta: lo que respondio el legado, o la de un particular. */
    public Cobertura(boolean autorizada, int porcentaje, BigDecimal copago, String numeroAutorizacion,
            String mensaje) {
        this(autorizada, porcentaje, copago, numeroAutorizacion, mensaje, false);
    }

    /**
     * Fallback cuando la obra social no responde: nada autorizado y copago
     * provisorio igual al arancel (lo maximo que podria pagar el paciente). Un
     * proceso en segundo plano la revalida cuando el legado vuelve.
     */
    public static Cobertura pendiente(BigDecimal arancel) {
        return new Cobertura(false, 0, arancel, null,
                "La obra social no respondio: la cobertura queda pendiente de validacion y el "
                        + "copago es provisorio (igual al arancel).",
                true);
    }
}
