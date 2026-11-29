package ar.edu.uade.da2.mediconecta.externos.video;

/**
 * Pedido de creacion de sala que recibe el proveedor de video. Es el contrato
 * del tercero, con sus nombres en ingles.
 *
 * reference es un identificador opaco del cliente (MediConecta manda el id del
 * turno); el proveedor no lo interpreta. scheduledAt es la fecha y hora de la
 * consulta en ISO-8601, solo informativa.
 */
public record SalaExternaRequest(String reference, String scheduledAt) {
}
