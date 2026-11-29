package ar.edu.uade.da2.mediconecta.facturacion.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.facturacion.datos.EstadoReclamo;
import ar.edu.uade.da2.mediconecta.facturacion.datos.Reclamo;
import ar.edu.uade.da2.mediconecta.facturacion.negocio.ServicioDeFacturacionLocal;
import jakarta.ws.rs.core.Response;

@ExtendWith(MockitoExtension.class)
class ReclamosResourceTest {

    @Mock
    private ServicioDeFacturacionLocal servicio;

    @InjectMocks
    private ReclamosResource recurso;

    @Test
    void listarDevuelve200ConUnaVistaPorReclamo() {
        Reclamo pendiente = reclamo(1L, EstadoReclamo.PENDIENTE);
        Reclamo enviado = reclamo(2L, EstadoReclamo.ENVIADO);
        when(servicio.listarReclamos()).thenReturn(List.of(pendiente, enviado));

        Response respuesta = recurso.listar();

        assertEquals(200, respuesta.getStatus());
        assertEquals(List.of(ReclamoDTO.de(pendiente), ReclamoDTO.de(enviado)), respuesta.getEntity());
    }

    @Test
    void sinReclamosDevuelveUnaListaVacia() {
        when(servicio.listarReclamos()).thenReturn(List.of());

        Response respuesta = recurso.listar();

        assertEquals(200, respuesta.getStatus());
        assertEquals(List.of(), respuesta.getEntity());
    }

    private static Reclamo reclamo(Long id, EstadoReclamo estado) {
        Reclamo reclamo = new Reclamo(id * 10, 1L, "AUT-" + id, null);
        reclamo.setId(id);
        reclamo.setEstado(estado);
        return reclamo;
    }

    @Test
    void elConstructorDelProxyNoTieneDependencias() {
        ReclamosResource proxy = new ReclamosResource();

        assertThrows(NullPointerException.class, () -> proxy.listar());
    }
}
