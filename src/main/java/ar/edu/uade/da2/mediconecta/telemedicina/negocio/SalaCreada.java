package ar.edu.uade.da2.mediconecta.telemedicina.negocio;

/**
 * Evento: el proveedor de video creo una sala dentro de una transaccion que
 * todavia no se confirmo. Lo dispara ServicioDeTelemedicina.crearSesion y lo
 * observa CompensacionDeSala, solo si esa transaccion termina en rollback
 * (DEF-10).
 *
 * Lleva ids y no la entidad SesionVideo: el observador corre despues del
 * rollback, cuando esa fila ya no existe.
 */
public record SalaCreada(Long turnoId, String salaId) {
}
