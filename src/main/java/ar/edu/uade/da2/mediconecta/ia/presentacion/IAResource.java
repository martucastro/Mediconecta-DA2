package ar.edu.uade.da2.mediconecta.ia.presentacion;

import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.ia.negocio.ServicioDeIALocal;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * Sugerencia de especialidad por sintomas (SCRUM-144, ADR 0011). Solo el
 * PACIENTE (lo decide ServicioDeIA; web.xml exige estar autenticado). Los
 * errores salen como Problem Details por los mappers globales: 400
 * (DatosInvalidosMapper), 403 (AccesoDenegadoMapper) y 429
 * (DemasiadosIntentosMapper).
 */
@Path("/ia")
@RequestScoped
public class IAResource {

    private final ServicioDeIALocal servicio;

    @Inject
    public IAResource(ServicioDeIALocal servicio) {
        this.servicio = servicio;
    }

    // El proxy del alcance de request necesita un constructor sin argumentos; no atiende pedidos.
    protected IAResource() {
        this(null);
    }

    @POST
    @Path("/especialidad")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public SugerenciaDTO sugerirEspecialidad(SintomasRequest pedido) {
        if (pedido == null) {
            throw new DatosInvalidosException("Faltan los síntomas.");
        }
        return new SugerenciaDTO(servicio.sugerirEspecialidad(pedido.getSintomas()));
    }
}
