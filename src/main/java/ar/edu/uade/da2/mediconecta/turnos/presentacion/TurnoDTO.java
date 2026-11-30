package ar.edu.uade.da2.mediconecta.turnos.presentacion;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;

/**
 * Vista de un turno hacia afuera del sistema.
 *
 * Existe por el mismo motivo que UsuarioDTO y HistoriaClinicaDTO: la entidad
 * Turno referencia a Usuario, y Usuario expone getContrasenaHash(). Devolver la
 * entidad directamente hacia JAX-RS hacia que JSON-B serializara el hash de
 * contrasena del paciente y del profesional en cada respuesta.
 *
 * De la relacion solo se exponen el id y el nombre, que es lo unico que la
 * capa de presentacion necesita mostrar. Es un record: JSON-B lo serializa con
 * los mismos nombres de propiedad, en el mismo orden y sin los null.
 */
public record TurnoDTO(
        Long id,
        LocalDateTime fechaHora,
        String estado,
        Long profesionalId,
        String profesionalNombre,
        Long pacienteId,
        String pacienteNombre,
        LocalDateTime inicioHold,
        String modalidad,
        String consultorio,
        Boolean coberturaAutorizada,
        BigDecimal coberturaPorcentaje,
        BigDecimal copago,
        String numeroAutorizacion,
        // La misma version que va en el ETag (SCRUM-141): el frontend la usa para
        // armar el If-Match de confirmar y cancelar sin leer encabezados.
        Long version,
        boolean coberturaPendiente) {

    public TurnoDTO(Turno turno) {
        this(turno.getId(),
                turno.getFechaHora(),
                turno.getEstado() != null ? turno.getEstado().name() : null,
                idDe(turno.getProfesional()),
                nombreDe(turno.getProfesional()),
                idDe(turno.getPaciente()),
                nombreDe(turno.getPaciente()),
                turno.getInicioHold(),
                turno.getModalidad() != null ? turno.getModalidad().name() : null,
                turno.getConsultorio(),
                turno.getCoberturaAutorizada(),
                turno.getCoberturaPorcentaje(),
                turno.getCopago(),
                turno.getNumeroAutorizacion(),
                turno.getVersion(),
                turno.isCoberturaPendiente());
    }

    private static Long idDe(Usuario usuario) {
        return usuario != null ? usuario.getId() : null;
    }

    private static String nombreDe(Usuario usuario) {
        return usuario != null ? usuario.getNombre() : null;
    }
}
