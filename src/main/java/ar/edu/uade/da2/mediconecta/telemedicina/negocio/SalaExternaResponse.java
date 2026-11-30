package ar.edu.uade.da2.mediconecta.telemedicina.negocio;

/**
 * Respuesta del proveedor de video: id de sala, enlace del anfitrion (hostUrl,
 * el profesional) y del invitado (guestUrl, el paciente). Mismo shape JSON que
 * externos.video.SalaExternaResponse, sin importarla.
 */
public record SalaExternaResponse(String roomId, String hostUrl, String guestUrl) {
}
