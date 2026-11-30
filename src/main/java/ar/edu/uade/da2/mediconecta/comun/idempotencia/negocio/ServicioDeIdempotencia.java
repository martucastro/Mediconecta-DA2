package ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.function.Supplier;
import java.util.logging.Logger;

import ar.edu.uade.da2.mediconecta.comun.idempotencia.datos.ClaveDeIdempotencia;
import ar.edu.uade.da2.mediconecta.comun.idempotencia.datos.ClaveDeIdempotenciaDAO;
import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.ejb.EJBAccessException;
import jakarta.ejb.EJBTransactionRolledbackException;
import jakarta.ejb.Schedule;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;

/**
 * Idempotency-Key para los POST y PUT que no son idempotentes por si mismos
 * (SCRUM-141): reservar y confirmar un turno.
 *
 * Un cliente que no sabe si su pedido llego (se corto la red, vencio el
 * timeout) lo reintenta con la misma clave. Si la clave ya se uso con el mismo
 * pedido y la operacion habia salido bien, se devuelve la respuesta guardada
 * sin volver a ejecutar: no se reserva dos veces ni se cobra dos veces el
 * copago. Si se uso con otro pedido, 422.
 *
 * Todo pasa en UNA transaccion, la misma de la operacion: se inserta la clave,
 * se ejecuta la operacion (ServicioDeTurnos se une a esta transaccion) y se
 * guarda la respuesta. Por eso:
 * - si la operacion falla, el rollback se lleva tambien la clave y el
 *   reintento la vuelve a ejecutar. Solo se guardan las respuestas exitosas.
 *   Un error puede haber dejado un efecto fuera de la transaccion: si la
 *   pasarela no respondio al cobro (502), el pago queda INCIERTO y puede
 *   haberse cobrado. La clave no protege ese caso; lo protege ServicioDePagos,
 *   que rechaza (409) confirmar un turno con un pago INCIERTO hasta que un
 *   administrador lo concilie (DEF-23);
 * - no hay una ventana entre "la operacion se hizo" y "la clave se guardo"
 *   donde una caida del servidor deje la operacion hecha y la clave sin guardar;
 * - dos pedidos simultaneos con la misma clave no ejecutan los dos: el segundo
 *   INSERT espera en el indice UNIQUE a que el primero termine y despues falla,
 *   y ese pedido recibe 409 ("reintentá"); el reintento ya encuentra la
 *   respuesta guardada.
 *
 * Las claves viven 24 horas, como en las APIs de pago que popularizaron el
 * encabezado: alcanza para cualquier reintento razonable.
 */
@Stateless
@PermitAll
public class ServicioDeIdempotencia {

    private static final Logger LOGGER = Logger.getLogger(ServicioDeIdempotencia.class.getName());

    public static final int LARGO_MAXIMO_CLAVE = 100;
    static final long HORAS_DE_VIDA = 24;

    // SQLSTATE de PostgreSQL (y del estandar SQL) para unique_violation.
    private static final String VIOLACION_DE_UNICIDAD = "23505";

    @Resource
    private SessionContext contexto;

    private final ClaveDeIdempotenciaDAO claveDAO;

    // final: un @Stateless no guarda estado modificable, porque el contenedor
    // reparte sus instancias entre pedidos (Sonar java:S8983). Los tests pasan
    // un reloj fijo por el constructor de paquete.
    private final Clock reloj;

    @Inject
    public ServicioDeIdempotencia(ClaveDeIdempotenciaDAO claveDAO) {
        this(claveDAO, Clock.systemDefaultZone(), null);
    }

    // La vista sin interfaz de un EJB es un proxy que extiende esta clase y
    // necesita un constructor sin argumentos; no atiende llamadas.
    protected ServicioDeIdempotencia() {
        this(null);
    }

    // Para las pruebas: un reloj fijo y un contexto de llamada propios.
    ServicioDeIdempotencia(ClaveDeIdempotenciaDAO claveDAO, Clock reloj, SessionContext contexto) {
        this.claveDAO = claveDAO;
        this.reloj = reloj;
        this.contexto = contexto;
    }

    /**
     * Ejecuta la operacion una sola vez por clave.
     *
     * huella describe la operacion y sus datos (por ejemplo "POST /turnos
     * turnoId=5"); se guarda su SHA-256. operacion se ejecuta dentro de la
     * transaccion de este metodo y devuelve la respuesta ya serializada.
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public RespuestaGuardada ejecutar(String clave, String huella, Supplier<RespuestaGuardada> operacion) {
        validar(clave);
        String usuario = contexto.getCallerPrincipal().getName();
        String huellaHash = sha256(huella);

        ClaveDeIdempotencia previa = claveDAO.buscar(usuario, clave);
        if (previa != null) {
            if (!previa.getHuella().equals(huellaHash)) {
                throw new ClaveDeIdempotenciaReutilizadaException(
                        "La Idempotency-Key ya se usó con otro pedido: generá una clave nueva para este.");
            }
            return new RespuestaGuardada(previa.getEstadoHttp(), previa.getCuerpo(), previa.getEtag(), true);
        }

        ClaveDeIdempotencia nueva = new ClaveDeIdempotencia(usuario, clave, huellaHash,
                LocalDateTime.now(reloj));
        try {
            claveDAO.guardarYSincronizar(nueva);
        } catch (RuntimeException e) {
            if (esViolacionDeUnicidad(e)) {
                throw new ConflictoDeNegocioException("Hay otro pedido en curso con la misma "
                        + "Idempotency-Key: reintentá en unos segundos.");
            }
            throw e;
        }

        RespuestaGuardada respuesta = ejecutarDesenvolviendo(operacion);
        nueva.registrarRespuesta(respuesta.estado(), respuesta.cuerpo(), respuesta.etag());
        return respuesta;
    }

    /**
     * Borra las claves de mas de 24 horas. persistent=false por lo mismo que el
     * barrido de ExpiradorDeHolds: se reprograma en cada arranque.
     */
    @Schedule(hour = "4", minute = "0", persistent = false)
    @TransactionAttribute(TransactionAttributeType.REQUIRED)
    public void borrarVencidas() {
        int borradas = claveDAO.borrarCreadasAntesDe(LocalDateTime.now(reloj).minusHours(HORAS_DE_VIDA));
        LOGGER.info(() -> "Idempotencia: se borraron " + borradas + " claves vencidas.");
    }

    /**
     * La operacion llama a un EJB (ServicioDeTurnos) que se une a esta
     * transaccion. Si ese EJB lanza una excepcion de sistema, el contenedor la
     * entrega envuelta en EJBTransactionRolledbackException, porque el llamador
     * ya tenia una transaccion. Para un EJBAccessException ("el turno es de otro
     * paciente") eso convertia el 403 en un 500: se desenvuelve y se relanza el
     * original, que AccesoDenegadoMapper traduce como siempre. Las excepciones
     * de aplicacion (400, 409, 412, 502, 503) no se envuelven nunca.
     */
    private static RespuestaGuardada ejecutarDesenvolviendo(Supplier<RespuestaGuardada> operacion) {
        try {
            return operacion.get();
        } catch (EJBTransactionRolledbackException e) {
            if (e.getCause() instanceof EJBAccessException accesoDenegado) {
                throw accesoDenegado;
            }
            throw e;
        }
    }

    private static void validar(String clave) {
        if (clave == null || clave.isBlank()) {
            throw new DatosInvalidosException("La Idempotency-Key no puede estar vacía.");
        }
        if (clave.length() > LARGO_MAXIMO_CLAVE) {
            throw new DatosInvalidosException(
                    "La Idempotency-Key admite hasta " + LARGO_MAXIMO_CLAVE + " caracteres.");
        }
        // ASCII visible: lo que puede viajar sin ambiguedad en un encabezado HTTP.
        if (!clave.chars().allMatch(c -> c >= 0x21 && c <= 0x7e)) {
            throw new DatosInvalidosException(
                    "La Idempotency-Key solo admite caracteres ASCII visibles, sin espacios.");
        }
    }

    /**
     * El DAO es un EJB: su excepcion llega envuelta (EJBTransactionRolledbackException
     * con la PersistenceException de Hibernate adentro). Se busca el SQLException
     * en la cadena de causas, con tope por si la cadena formara un ciclo.
     */
    static boolean esViolacionDeUnicidad(Throwable excepcion) {
        int saltos = 0;
        for (Throwable t = excepcion; t != null && saltos++ < 10; t = t.getCause()) {
            if (t instanceof SQLException sql && VIOLACION_DE_UNICIDAD.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    static String sha256(String texto) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // Toda JVM esta obligada a traer SHA-256.
            throw new IllegalStateException(e);
        }
    }
}
