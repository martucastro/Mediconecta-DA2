package ar.edu.uade.da2.mediconecta.telemedicina.presentacion;

import ar.edu.uade.da2.mediconecta.ProblemDetails;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.EstadoSesionVideo;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.EnlaceDeSesion;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.ServicioDeTelemedicinaLocal;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.SesionCreada;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * Sala de video de un turno. Las dos operaciones devuelven solo el enlace de
 * quien pregunta; un usuario ajeno al turno recibe 403 (lo decide
 * ServicioDeTelemedicina, el mapper global lo traduce).
 */
@Path("/telemedicina/turno/{turnoId}")
@RequestScoped
public class TelemedicinaResource {

    private final ServicioDeTelemedicinaLocal servicio;

    @Context
    private UriInfo uriInfo;

    @Inject
    public TelemedicinaResource(ServicioDeTelemedicinaLocal servicio) {
        this.servicio = servicio;
    }

    // El proxy del alcance de request necesita un constructor sin argumentos; no atiende pedidos.
    protected TelemedicinaResource() {
        this(null);
    }

    /**
     * Crea la sala del turno (o devuelve la que ya tiene) y responde con el
     * enlace de quien la pidio: 201 si la creo esta llamada, 200 si ya existia.
     * Permite crearla sin pasar por la confirmacion del turno; el enganche con
     * confirmarTurno es el paso 2/2.
     */
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    public Response crearSesion(@PathParam("turnoId") Long turnoId) {
        SesionCreada resultado = servicio.crearSesion(turnoId);
        // 202: la sala todavia no existe, se esta creando (el proveedor no respondio).
        Response.Status estado = resultado.enlace().estado() == EstadoSesionVideo.PENDIENTE
                ? Response.Status.ACCEPTED
                : resultado.nueva() ? Response.Status.CREATED : Response.Status.OK;
        return Response.status(estado).entity(new EnlaceSesionDTO(resultado.enlace())).build();
    }

    /**
     * El enlace de quien pregunta. 404 si el turno todavia no tiene sala.
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Response obtenerEnlace(@PathParam("turnoId") Long turnoId) {
        EnlaceDeSesion enlace = servicio.obtenerEnlace(turnoId);
        if (enlace == null) {
            return ProblemDetails.respuesta(Response.Status.NOT_FOUND,
                    "El turno " + turnoId + " no tiene sala de video.",
                    ProblemDetails.instanciaDe(uriInfo));
        }
        return Response.ok(new EnlaceSesionDTO(enlace)).build();
    }
}
