package ar.edu.uade.da2.mediconecta.externos.video;

/**
 * Sala creada por el proveedor de video: su id y un enlace de acceso por
 * participante. hostUrl es el del anfitrion (el profesional) y guestUrl el del
 * invitado (el paciente).
 */
public record SalaExternaResponse(String roomId, String hostUrl, String guestUrl) {
}
