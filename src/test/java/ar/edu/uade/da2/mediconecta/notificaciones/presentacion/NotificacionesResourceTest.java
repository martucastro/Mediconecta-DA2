package ar.edu.uade.da2.mediconecta.notificaciones.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.notificaciones.datos.Notificacion;
import ar.edu.uade.da2.mediconecta.notificaciones.negocio.ServicioDeNotificacionesLocal;

class NotificacionesResourceTest {

    private final ServicioDeNotificacionesLocal servicio = mock(ServicioDeNotificacionesLocal.class);
    private final NotificacionesResource recurso = new NotificacionesResource(servicio);

    @Test
    void misNotificacionesLasDevuelveComoDTOsEnElMismoOrden() throws Exception {
        Notificacion primera = new Notificacion(7L, 3L, "LOG", "Tu turno #7 quedo confirmado.");
        NotificacionDTOJsonTest.asignar(primera, "id", 1L);
        NotificacionDTOJsonTest.asignar(primera, "fechaEnvio", LocalDateTime.of(2026, 10, 19, 18, 45));
        Notificacion segunda = new Notificacion(8L, 3L, "LOG", "Tu turno #8 quedo confirmado.");
        when(servicio.listarMias()).thenReturn(List.of(primera, segunda));

        List<NotificacionDTO> salida = recurso.misNotificaciones();

        assertEquals(2, salida.size());
        assertEquals(new NotificacionDTO(1L, 7L, "LOG", "Tu turno #7 quedo confirmado.",
                LocalDateTime.of(2026, 10, 19, 18, 45)), salida.get(0));
        assertEquals(8L, salida.get(1).turnoId());
        assertEquals(segunda.getFechaEnvio(), salida.get(1).fechaEnvio());
    }

    @Test
    void elConstructorDelProxyNoAtiendePedidos() {
        NotificacionesResource delProxy = new NotificacionesResource();

        assertThrows(NullPointerException.class, delProxy::misNotificaciones);
    }

    @Test
    void sinNotificacionesDevuelveUnaListaVacia() {
        when(servicio.listarMias()).thenReturn(List.of());

        assertEquals(List.of(), recurso.misNotificaciones());
    }
}
