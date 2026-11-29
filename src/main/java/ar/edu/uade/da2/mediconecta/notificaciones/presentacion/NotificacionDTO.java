package ar.edu.uade.da2.mediconecta.notificaciones.presentacion;

import ar.edu.uade.da2.mediconecta.notificaciones.datos.Notificacion;

import java.time.LocalDateTime;

/**
 * Vista de una notificacion hacia afuera. Deja afuera pacienteId: el paciente
 * ya es el caller autenticado.
 */
public record NotificacionDTO(Long id, Long turnoId, String canal, String mensaje, LocalDateTime fechaEnvio) {

    public NotificacionDTO(Notificacion notificacion) {
        this(notificacion.getId(), notificacion.getTurnoId(), notificacion.getCanal(),
                notificacion.getMensaje(), notificacion.getFechaEnvio());
    }
}
