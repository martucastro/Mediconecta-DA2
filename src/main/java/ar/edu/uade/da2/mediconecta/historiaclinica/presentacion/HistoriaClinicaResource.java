package ar.edu.uade.da2.mediconecta.historiaclinica.presentacion;

import ar.edu.uade.da2.mediconecta.ProblemDetails;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.EntradaClinica;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.HistoriaClinica;
import ar.edu.uade.da2.mediconecta.historiaclinica.negocio.NuevaEntradaDTO;
import ar.edu.uade.da2.mediconecta.historiaclinica.negocio.RegistrarConsultaDTO;
import ar.edu.uade.da2.mediconecta.historiaclinica.negocio.ServicioDeHistoriaClinicaLocal;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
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
 * Capa de presentación del componente: recibe la petición HTTP, delega en la
 * fachada y traduce el resultado. No contiene ninguna regla de negocio.
 *
 * La autorización por rol NO se declara acá sino sobre la fachada de negocio,
 * ServicioDeHistoriaClinica, donde cada operación lleva su @RolesAllowed. El
 * contenedor intercepta la invocación al EJB, así que la regla se aplica igual
 * y queda en un solo lugar aunque mañana se sume otro consumidor que no sea
 * este recurso REST.
 *
 * A nivel de transporte, web.xml además exige estar autenticado para todo
 * /api/historias/*.
 */
@Path("/historias")
@ApplicationScoped
public class HistoriaClinicaResource {

    private final ServicioDeHistoriaClinicaLocal servicio;

    @Context
    private UriInfo uriInfo;

    @Inject
    public HistoriaClinicaResource(ServicioDeHistoriaClinicaLocal servicio) {
        this.servicio = servicio;
    }

    // El proxy del alcance de aplicacion necesita un constructor sin argumentos; no atiende pedidos.
    protected HistoriaClinicaResource() {
        this(null);
    }

    @POST
    @Path("/paciente/{pacienteId}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response crear(@PathParam("pacienteId") Long pacienteId) {
        HistoriaClinica historia = servicio.crearHistoria(pacienteId);
        return Response.status(Response.Status.CREATED)
                .entity(new HistoriaClinicaDTO(historia))
                .build();
    }

    @GET
    @Path("/paciente/{pacienteId}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response obtener(@PathParam("pacienteId") Long pacienteId) {
        HistoriaClinica historia = servicio.obtenerHistoriaDePaciente(pacienteId);
        if (historia == null) {
            return ProblemDetails.respuesta(Response.Status.NOT_FOUND,
                    "El paciente no tiene una historia clínica abierta.",
                    ProblemDetails.instanciaDe(uriInfo));
        }
        return Response.ok(new HistoriaClinicaDTO(historia)).build();
    }

    @POST
    @Path("/paciente/{pacienteId}/entradas")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response agregarEntrada(@PathParam("pacienteId") Long pacienteId,
                                   NuevaEntradaDTO datos) {
        EntradaClinica entrada = servicio.agregarEntrada(pacienteId, datos);
        return Response.status(Response.Status.CREATED)
                .entity(EntradaClinicaDTO.desde(entrada))
                .build();
    }

    @POST
    @Path("/paciente/{pacienteId}/consultas")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response registrarConsulta(@PathParam("pacienteId") Long pacienteId,
                                      RegistrarConsultaDTO datos) {
        HistoriaClinica historia = servicio.registrarConsulta(pacienteId, datos);
        return Response.status(Response.Status.CREATED)
                .entity(new HistoriaClinicaDTO(historia))
                .build();
    }

    @GET
    @Path("/paciente/{pacienteId}/entradas")
    @Produces(MediaType.APPLICATION_JSON)
    public Response listarEntradas(@PathParam("pacienteId") Long pacienteId) {
        List<EntradaClinicaDTO> entradas = servicio.listarEntradas(pacienteId)
                .stream()
                .map(EntradaClinicaDTO::desde)
                .toList();
        return Response.ok(entradas).build();
    }
}
