package ar.edu.uade.da2.mediconecta.telemedicina.presentacion;

import ar.edu.uade.da2.mediconecta.telemedicina.negocio.EnlaceDeSesion;

/**
 * Vista de la sala de video hacia quien pregunta: su enlace y su rol en la
 * sala. No expone el enlace del otro participante ni el id de la sala del lado
 * del proveedor.
 */
public record EnlaceSesionDTO(Long turnoId, String rol, String enlace, String estado) {

    public EnlaceSesionDTO(EnlaceDeSesion enlace) {
        this(enlace.turnoId(), enlace.rol(), enlace.enlace(),
                enlace.estado() != null ? enlace.estado().name() : null);
    }
}
