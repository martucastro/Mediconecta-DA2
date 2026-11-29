package ar.edu.uade.da2.mediconecta.pagos.negocio;

import java.math.BigDecimal;

/**
 * Cuerpo de la petición que espera la pasarela externa. Es el contrato del
 * sistema ajeno (nombres en inglés a propósito): el Adapter traduce nuestro
 * dominio a esta forma, no al revés.
 *
 * Vive en pagos.negocio, no en externos.pasarela: esa clase modela el mismo
 * contrato del lado de la simulación del partner, un sistema aparte que se
 * alcanza por HTTP. Que las dos JVM convivan en el mismo proceso de prueba es
 * un detalle del entorno; el Adapter no tiene que importar el tipo interno de
 * la simulación para hablarle en su idioma.
 */
public record PagoExternoRequest(BigDecimal amount, String currency, String cardToken) {
}
