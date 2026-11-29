package ar.edu.uade.da2.mediconecta.turnos.presentacion;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import ar.edu.uade.da2.mediconecta.JsonEstricto;
import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.RespuestaGuardada;
import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.ServicioDeIdempotencia;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.bind.Jsonb;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/turnos")
@RequestScoped
public class TurnosResource {

    // Decisión de diseño (no un descuido): sin scope explícito, CDI inyecta este
    // stateful bean como @Dependent, es decir que se crea una instancia nueva por
    // cada request HTTP y la conversación reservar -> confirmar/cancelar NO la
    // sostiene el bean en memoria. Es intencional: el hold es durable en la fila
    // de Turno (estado EN_HOLD + inicioHold en la DB), no conversacional en el
    // bean. Así el turno puede confirmarse desde otra pestaña, dispositivo, o
    // incluso tras un restart del servidor, algo que @SessionScoped no daría por
    // sí solo. La expiración del hold la gestiona el contenedor a través de
    // ExpiradorDeHolds, que es un @Singleton con TimerService.
    private final ServicioDeTurnosLocal servicio;

    private final ServicioDeIdempotencia idempotencia;

    @Inject
    public TurnosResource(ServicioDeTurnosLocal servicio, ServicioDeIdempotencia idempotencia) {
        this.servicio = servicio;
        this.idempotencia = idempotencia;
    }

    // El proxy del alcance de request necesita un constructor sin argumentos; no atiende pedidos.
    protected TurnosResource() {
        this(null, null);
    }

    // SCRUM-141. El nombre del primero es el del borrador de la IETF
    // (draft-ietf-httpapi-idempotency-key-header); el segundo avisa que la
    // respuesta sale de una clave ya usada y no de ejecutar la operacion.
    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    // Se puede guardar en el navegador, pero hay que revalidarla siempre con
    // If-None-Match: un turno cambia de estado en cualquier momento.
    private static final String REVALIDAR_SIEMPRE = "private, no-cache";

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public List<TurnoDTO> consultarDisponibilidad(@QueryParam("profesionalId") Long profesionalId) {
        List<TurnoDTO> salida = new ArrayList<>();
        for (Turno turno : servicio.consultarDisponibilidad(profesionalId)) {
            salida.add(new TurnoDTO(turno));
        }
        return salida;
    }

    /**
     * Turnos del usuario autenticado: proximo turno del paciente en su home,
     * agenda (con o sin filtro de dia) del profesional.
     *
     * "fecha" llega como String y no como LocalDate: JAX-RS solo convierte
     * @QueryParam automaticamente a tipos con un constructor o un valueOf/
     * fromString(String), y LocalDate no tiene ninguno de los dos (tiene
     * parse(CharSequence), que no cuenta). Parsearlo a mano tambien permite
     * responder 400 con un mensaje claro si el formato no es YYYY-MM-DD, en
     * vez de que WildFly lo rechace con un error generico.
     */
    @GET
    @Path("/mios")
    @Produces(MediaType.APPLICATION_JSON)
    public Response misTurnos(@QueryParam("fecha") String fechaParam) {
        LocalDate fecha = parsearFecha(fechaParam);
        List<TurnoDTO> salida = new ArrayList<>();
        for (Turno turno : servicio.misTurnos(fecha)) {
            salida.add(new TurnoDTO(turno));
        }
        return Response.ok(salida).build();
    }

    @POST
    @Path("/disponibilidad")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response abrirDisponibilidad(NuevaDisponibilidadRequest solicitud) {
        if (solicitud == null) {
            throw new DatosInvalidosException("Faltan los datos de la franja");
        }
        Turno turno = servicio.abrirDisponibilidad(solicitud.getFechaHora(),
                leerModalidad(solicitud.getModalidad()), solicitud.getConsultorio());
        return Response.status(Response.Status.CREATED).entity(new TurnoDTO(turno)).build();
    }

    /**
     * Traduce el texto del cuerpo al enum. Es validacion de formato, asi que
     * vive en presentacion; si no viene, se deja null y el negocio aplica el
     * default PRESENCIAL.
     */
    private ModalidadTurno leerModalidad(String modalidad) {
        if (modalidad == null || modalidad.isBlank()) {
            return null;
        }
        try {
            return ModalidadTurno.valueOf(modalidad.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new DatosInvalidosException(
                    "Modalidad desconocida: tiene que ser presencial o telemedicina");
        }
    }

    /**
     * Un turno, con su ETag (SCRUM-141). Si el If-None-Match coincide con la
     * version vigente, 304 sin cuerpo: el cliente ya tiene esa version.
     *
     * Solo lo ven su paciente, su profesional o un administrador (ver
     * ServicioDeTurnos.verTurno).
     */
    @GET
    @Path("/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response obtener(@PathParam("id") Long id,
            @HeaderParam(HttpHeaders.IF_NONE_MATCH) String ifNoneMatch) {
        Turno turno = servicio.verTurno(id);
        String etag = CondicionesDeVersion.etag(turno.getVersion());
        Response.ResponseBuilder respuesta = CondicionesDeVersion.coincideIfNoneMatch(ifNoneMatch, turno.getVersion())
                ? Response.notModified()
                : Response.ok(new TurnoDTO(turno));
        return respuesta.header(HttpHeaders.ETAG, etag)
                .header(HttpHeaders.CACHE_CONTROL, REVALIDAR_SIEMPRE)
                .build();
    }

    /**
     * Reserva. Con Idempotency-Key, un reintento con la misma clave devuelve la
     * misma respuesta sin volver a reservar (ver ServicioDeIdempotencia). La
     * huella es la operacion y el turno: la misma clave con otro turno es 422.
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response reservar(ReservaTurnoRequest reserva,
            @HeaderParam(IDEMPOTENCY_KEY) String claveDeIdempotencia) {
        if (reserva == null) {
            throw new DatosInvalidosException("El id del turno es obligatorio");
        }
        Long turnoId = reserva.getTurnoId();
        return ejecutar(claveDeIdempotencia, "POST /turnos turnoId=" + turnoId,
                () -> servicio.reservarTurno(turnoId));
    }

    /**
     * Confirma el hold. El cuerpo es opcional: solo hace falta cuando el turno
     * tiene copago, y lleva el token del medio de pago para cobrarlo (SCRUM-93).
     * Sin cuerpo, "cuerpo" llega null y el token queda null.
     *
     * Admite Idempotency-Key (un reintento no cobra dos veces el copago) e
     * If-Match (412 si el turno cambio desde que el cliente lo leyo). La huella
     * incluye el token: la misma clave con otro medio de pago es 422.
     */
    @PUT
    @Path("/{id}/confirmar")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response confirmar(@PathParam("id") Long id, ConfirmarTurnoRequest cuerpo,
            @HeaderParam(IDEMPOTENCY_KEY) String claveDeIdempotencia,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        String token = cuerpo != null ? cuerpo.getTokenMedioDePago() : null;
        return ejecutar(claveDeIdempotencia,
                "PUT /turnos/" + id + "/confirmar tokenMedioDePago=" + (token != null ? token : ""),
                () -> servicio.confirmarTurno(id, token, CondicionesDeVersion.versionesDeIfMatch(ifMatch)));
    }

    /**
     * Cancela. Admite If-Match (412 si el turno cambio). No lleva
     * Idempotency-Key: cancelar ya es idempotente en sus efectos (la segunda
     * vez responde 409 "no hay nada que cancelar" sin tocar nada).
     */
    @PUT
    @Path("/{id}/cancelar")
    @Produces(MediaType.APPLICATION_JSON)
    public Response cancelar(@PathParam("id") Long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        return conEtag(servicio.cancelarTurno(id, CondicionesDeVersion.versionesDeIfMatch(ifMatch)));
    }

    /**
     * Sin clave, ejecuta y responde como siempre. Con clave, la operacion corre
     * dentro de la transaccion de ServicioDeIdempotencia y la respuesta se
     * serializa para poder guardarla y repetirla tal cual.
     */
    private Response ejecutar(String claveDeIdempotencia, String huella, Supplier<Turno> operacion) {
        if (claveDeIdempotencia == null) {
            return conEtag(operacion.get());
        }
        RespuestaGuardada respuesta = idempotencia.ejecutar(claveDeIdempotencia, huella, () -> {
            Turno turno = operacion.get();
            return RespuestaGuardada.nueva(Response.Status.OK.getStatusCode(),
                    Json.JSONB.toJson(new TurnoDTO(turno)), CondicionesDeVersion.etag(turno.getVersion()));
        });
        Response.ResponseBuilder http = Response.status(respuesta.estado())
                .entity(respuesta.cuerpo())
                .type(MediaType.APPLICATION_JSON);
        if (respuesta.etag() != null) {
            http.header(HttpHeaders.ETAG, respuesta.etag());
        }
        if (respuesta.repetida()) {
            http.header(IDEMPOTENT_REPLAYED, "true");
        }
        return http.build();
    }

    private static Response conEtag(Turno turno) {
        return Response.ok(new TurnoDTO(turno))
                .header(HttpHeaders.ETAG, CondicionesDeVersion.etag(turno.getVersion()))
                .build();
    }

    // El mismo Jsonb que usa JAX-RS (JsonEstricto), para que la respuesta
    // guardada sea identica a la que se habria escrito. Se crea recien al primer
    // uso: los tests de unidad no tienen una implementacion de JSON-B.
    private static final class Json {
        static final Jsonb JSONB = new JsonEstricto().getContext(TurnoDTO.class);
    }

    private LocalDate parsearFecha(String fecha) {
        if (fecha == null || fecha.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(fecha);
        } catch (DateTimeParseException e) {
            throw new DatosInvalidosException("Fecha inválida: se espera el formato AAAA-MM-DD");
        }
    }
}
