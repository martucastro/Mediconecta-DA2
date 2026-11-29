package ar.edu.uade.da2.mediconecta.ia.negocio;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Field;

import org.junit.jupiter.api.Test;

import com.anthropic.client.AnthropicClient;

/** El ciclo de vida del cliente del SDK, sin salir a la red. */
class ProveedorDeIAClaudeClienteTest {

    private final ProveedorDeIAClaude proveedor = new ProveedorDeIAClaude();

    @Test
    void elClienteSeConstruyeUnaSolaVez() {
        AnthropicClient primero = proveedor.cliente();

        assertNotNull(primero);
        assertSame(primero, proveedor.cliente());
        proveedor.cerrar();
    }

    @Test
    void cerrarSinClienteNoHaceNada() {
        assertDoesNotThrow(proveedor::cerrar);
    }

    @Test
    void cerrarCierraElClienteConstruido() throws Exception {
        AnthropicClient cliente = mock(AnthropicClient.class);
        Field campo = ProveedorDeIAClaude.class.getDeclaredField("cliente");
        campo.setAccessible(true);
        campo.set(proveedor, cliente);

        proveedor.cerrar();

        verify(cliente).close();
    }

    @Test
    void unModeloEnBlancoUsaElPorDefecto() {
        System.setProperty(ProveedorDeIAClaude.PROPIEDAD_MODELO, "  ");
        try {
            assertEquals(ProveedorDeIAClaude.MODELO_POR_DEFECTO, ProveedorDeIAClaude.modelo());
        } finally {
            System.clearProperty(ProveedorDeIAClaude.PROPIEDAD_MODELO);
        }
    }
}
