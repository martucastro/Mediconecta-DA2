package ar.edu.uade.da2.mediconecta.usuarios.presentacion;

import ar.edu.uade.da2.mediconecta.ProblemDetails;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.TokenJwt;

import java.util.List;
import java.util.stream.Collectors;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

@Path("/usuarios")
@ApplicationScoped
public class UsuariosResource {

    private final ServicioDeUsuariosLocal servicio;

    private final TokenJwt tokenJwt;

    @Context
    private UriInfo uriInfo;

    @Inject
    public UsuariosResource(ServicioDeUsuariosLocal servicio, TokenJwt tokenJwt) {
        this.servicio = servicio;
        this.tokenJwt = tokenJwt;
    }

    // El proxy del alcance de aplicacion necesita un constructor sin argumentos; no atiende pedidos.
    protected UsuariosResource() {
        this(null, null);
    }

    @RolesAllowed("ADMINISTRADOR")
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public List<UsuarioDTO> listar() {
        return servicio.listarUsuarios()
                .stream()
                .map(UsuarioDTO::new)
                .collect(Collectors.toList());
    }

    @GET
    @Path("/profesionales")
    @Produces(MediaType.APPLICATION_JSON)
    public List<ProfesionalDTO> listarProfesionales(@QueryParam("especialidad") String especialidad) {
        return servicio.listarProfesionales(especialidad)
                .stream()
                .map(ProfesionalDTO::new)
                .collect(Collectors.toList());
    }

    @GET
    @Path("/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response obtener(@PathParam("id") Long id) {
        // Un id en blanco llega como null: sin esta guarda, el EJB lo rechaza con
        // "Identifier may not be null" y la API responde 500 en vez de 400.
        if (id == null) {
            throw new DatosInvalidosException("El id del usuario es obligatorio.");
        }
        Usuario usuario = servicio.consultarUsuario(id);
        if (usuario == null) {
            return ProblemDetails.respuesta(Response.Status.NOT_FOUND, "Usuario no encontrado.",
                    ProblemDetails.instanciaDe(uriInfo));
        }
        return Response.ok(new UsuarioDTO(usuario)).build();
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response registrar(RegistroUsuarioDTO datos) {
        if (datos == null) {
            throw new DatosInvalidosException("Faltan los datos del usuario");
        }
        Usuario nuevoUsuario = servicio.registrarUsuario(
                datos.getNombre(), datos.getEmail(), datos.getRol(), datos.getContrasena(),
                datos.getEspecialidad());
        return Response.status(Response.Status.CREATED)
                .entity(new UsuarioDTO(nuevoUsuario))
                .build();
    }

    @POST
    @Path("/login")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response login(LoginDTO credenciales) {
        if (credenciales == null) {
            throw new DatosInvalidosException("Faltan el email y la contraseña");
        }
        Usuario usuario = servicio.autenticar(credenciales.getEmail(), credenciales.getContrasena());
        if (usuario == null) {
            return ProblemDetails.respuesta(Response.Status.UNAUTHORIZED, "Email o contraseña incorrectos.",
                    ProblemDetails.instanciaDe(uriInfo));
        }
        String token = tokenJwt.emitir(usuario.getEmail(), usuario.getRol());
        return Response.ok(new SesionDTO(usuario, token, tokenJwt.expiraEn())).build();
    }
}