package ar.edu.uade.da2.mediconecta.externos.pasarela;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import jakarta.ws.rs.core.Response;

/**
 * Las reglas de la simulacion del partner: "caer..." es 503, "rechazar..." o
 * sin token es un rechazo, cualquier otro token se aprueba con un id nuevo, y
 * todo reembolso se confirma.
 */
class PasarelaExternaResourceTest {

    private final PasarelaExternaResource pasarela = new PasarelaExternaResource();

    @Test
    void unTokenQueEmpiezaConCaerSimulaLaPasarelaCaida() {
        Response respuesta = pasarela.cobrar(pedido("caer_demo"));

        assertEquals(503, respuesta.getStatus());
        assertNull(respuesta.getEntity());
    }

    @Test
    void unTokenQueEmpiezaConRechazarEsUnRechazo() {
        assertRechazo(pasarela.cobrar(pedido("rechazar_demo")));
    }

    @Test
    void sinPedidoOSinTokenEsUnRechazo() {
        assertRechazo(pasarela.cobrar(null));
        assertRechazo(pasarela.cobrar(pedido(null)));
    }

    @Test
    void cualquierOtroTokenSeApruebaConUnIdDeTransaccionNuevo() {
        Response primera = pasarela.cobrar(pedido("tok_visa_demo"));
        Response segunda = pasarela.cobrar(pedido("tok_visa_demo"));

        assertEquals(200, primera.getStatus());
        PagoExternoResponse aprobado = (PagoExternoResponse) primera.getEntity();
        assertEquals(PagoExternoResponse.APPROVED, aprobado.status());
        assertTrue(aprobado.transactionId().startsWith("tx_"), aprobado.transactionId());
        assertNotEquals(aprobado.transactionId(), ((PagoExternoResponse) segunda.getEntity()).transactionId());
    }

    @Test
    void elPrefijoTieneQueEstarAlPrincipio() {
        PagoExternoResponse respuesta = (PagoExternoResponse) pasarela.cobrar(pedido("tok_rechazar_caer")).getEntity();

        assertEquals(PagoExternoResponse.APPROVED, respuesta.status());
    }

    @Test
    void todoReembolsoSeConfirmaConElMismoId() {
        Response respuesta = pasarela.reembolsar("tx_123");

        assertEquals(200, respuesta.getStatus());
        assertEquals(new PagoExternoResponse(PagoExternoResponse.REFUNDED, "tx_123"), respuesta.getEntity());
    }

    private static PagoExternoRequest pedido(String token) {
        return new PagoExternoRequest(new BigDecimal("6000.00"), "ARS", token);
    }

    private static void assertRechazo(Response respuesta) {
        assertEquals(200, respuesta.getStatus());
        assertEquals(new PagoExternoResponse(PagoExternoResponse.REJECTED, null), respuesta.getEntity());
    }
}
