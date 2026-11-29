package ar.edu.uade.da2.mediconecta.notificaciones.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Field;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.JsonEstricto;
import ar.edu.uade.da2.mediconecta.notificaciones.datos.Notificacion;
import jakarta.json.bind.Jsonb;

/**
 * El JSON de NotificacionDTO es el que producia la clase con getters antes de
 * pasarla a record: mismos nombres, orden alfabetico de JSON-B, sin los null y
 * sin pacienteId. Se serializa con el mismo Jsonb que usa JAX-RS.
 */
class NotificacionDTOJsonTest {

    private final Jsonb jsonb = new JsonEstricto().getContext(NotificacionDTO.class);

    @Test
    void unaNotificacionSeSerializaIgualQueAntes() throws Exception {
        Notificacion notificacion = new Notificacion(7L, 3L, "LOG",
                "Tu turno #7 quedo confirmado para el 20/10/2026 a las 10:00.");
        asignar(notificacion, "id", 41L);
        asignar(notificacion, "fechaEnvio", LocalDateTime.of(2026, 10, 19, 18, 45, 12));

        assertEquals("{\"canal\":\"LOG\",\"fechaEnvio\":\"2026-10-19T18:45:12\",\"id\":41,"
                + "\"mensaje\":\"Tu turno #7 quedo confirmado para el 20/10/2026 a las 10:00.\",\"turnoId\":7}",
                jsonb.toJson(new NotificacionDTO(notificacion)));
    }

    @Test
    void unaNotificacionSinDatosQuedaVacia() {
        assertEquals("{}", jsonb.toJson(new NotificacionDTO(new Notificacion())));
    }

    // Notificacion no tiene setters: el id lo pone JPA y la fecha el constructor.
    static void asignar(Notificacion notificacion, String campo, Object valor) throws Exception {
        Field field = Notificacion.class.getDeclaredField(campo);
        field.setAccessible(true);
        field.set(notificacion, valor);
    }
}
