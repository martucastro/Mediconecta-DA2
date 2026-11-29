package ar.edu.uade.da2.mediconecta.externos.pasarela;

import java.math.BigDecimal;

/**
 * Cuerpo de la petición que espera la pasarela externa. Es el contrato del
 * sistema ajeno (nombres en inglés a propósito): el Adapter traduce nuestro
 * dominio a esta forma, no al revés.
 */
public record PagoExternoRequest(BigDecimal amount, String currency, String cardToken) {
}
