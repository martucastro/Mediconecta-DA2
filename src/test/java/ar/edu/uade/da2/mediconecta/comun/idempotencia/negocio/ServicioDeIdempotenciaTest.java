package ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.security.Principal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.comun.idempotencia.datos.ClaveDeIdempotencia;
import ar.edu.uade.da2.mediconecta.comun.idempotencia.datos.ClaveDeIdempotenciaDAO;
import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import jakarta.ejb.EJBAccessException;
import jakarta.ejb.EJBTransactionRolledbackException;
import jakarta.ejb.SessionContext;
import jakarta.persistence.PersistenceException;

/**
 * Idempotency-Key (SCRUM-141).
 *
 * Los dos casos que pide la card, reintento con la misma clave y misma clave
 * con otro pedido, corren contra una base en memoria (conLaBase): el segundo
 * pedido encuentra de verdad lo que guardo el primero, en vez de un stub que
 * ya trae la respuesta armada.
 *
 * Lo que aporta el contenedor no se puede ver sin levantarlo: que el rollback
 * de una operacion fallida se lleve tambien la clave, y que el indice UNIQUE
 * frene a un pedido simultaneo. Aca se prueba lo que depende del codigo: que
 * una operacion fallida no registra respuesta y que la violacion de unicidad
 * se traduce a 409.
 */
@ExtendWith(MockitoExtension.class)
class ServicioDeIdempotenciaTest {

    private static final String PACIENTE = "paciente@mediconecta.com";
    private static final String CLAVE = "c7f1d3a2-reserva-turno-5";
    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 11, 28, 12, 0);

    @Mock
    private SessionContext contexto;
    @Mock
    private ClaveDeIdempotenciaDAO claveDAO;

    // Se arma a mano y no con @InjectMocks: el reloj entra por el constructor,
    // y con un constructor con argumentos Mockito ya no inyecta los campos.
    private ServicioDeIdempotencia servicio;

    private final AtomicInteger ejecuciones = new AtomicInteger();

    @BeforeEach
    void preparar() throws Exception {
        Principal principal = () -> PACIENTE;
        lenient().when(contexto.getCallerPrincipal()).thenReturn(principal);
        servicio = new ServicioDeIdempotencia(Clock.fixed(AHORA.atZone(ZONA).toInstant(), ZONA));
        inyectar("contexto", contexto);
        inyectar("claveDAO", claveDAO);
    }

    // ---- Los dos casos de la card ---------------------------------------------

    @Test
    void unReintentoConLaMismaClaveDevuelveLaMismaRespuestaSinVolverAEjecutar() {
        conLaBase();

        RespuestaGuardada primera = servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", reservaDelTurno(5));
        RespuestaGuardada reintento = servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", reservaDelTurno(5));

        assertEquals(1, ejecuciones.get(), "la reserva se hizo una sola vez");
        assertFalse(primera.repetida());
        assertTrue(reintento.repetida());
        assertEquals(primera.estado(), reintento.estado());
        assertEquals(primera.cuerpo(), reintento.cuerpo());
        assertEquals(primera.etag(), reintento.etag());
    }

    @Test
    void laMismaClaveConOtroPedidoEs422YNoEjecutaNada() {
        conLaBase();
        servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", reservaDelTurno(5));

        ClaveDeIdempotenciaReutilizadaException e = assertThrows(ClaveDeIdempotenciaReutilizadaException.class,
                () -> servicio.ejecutar(CLAVE, "POST /turnos turnoId=6", reservaDelTurno(6)));

        assertEquals("La Idempotency-Key ya se usó con otro pedido: generá una clave nueva para este.",
                e.getMessage());
        assertEquals(1, ejecuciones.get(), "el turno 6 no se reservo");
    }

    @Test
    void laMismaClaveEnOtraOperacionTambienEs422() {
        // La huella incluye la operacion: reservar y confirmar con la misma
        // clave son pedidos distintos aunque traigan el mismo turno.
        conLaBase();
        servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", reservaDelTurno(5));

        assertThrows(ClaveDeIdempotenciaReutilizadaException.class, () -> servicio.ejecutar(CLAVE,
                "PUT /turnos/5/confirmar tokenMedioDePago=", reservaDelTurno(5)));
    }

    // ---- Que se guarda ----------------------------------------------------

    @Test
    void laPrimeraVezGuardaLaClaveConLaHuellaYLaRespuesta() {
        ArgumentCaptor<ClaveDeIdempotencia> guardada = ArgumentCaptor.forClass(ClaveDeIdempotencia.class);

        servicio.ejecutar(CLAVE, "PUT /turnos/5/confirmar tokenMedioDePago=tok_visa", reservaDelTurno(5));

        verify(claveDAO).guardarYSincronizar(guardada.capture());
        ClaveDeIdempotencia fila = guardada.getValue();
        assertEquals(PACIENTE, fila.getUsuario());
        assertEquals(CLAVE, fila.getClave());
        assertEquals(AHORA, fila.getCreada());
        assertEquals(200, fila.getEstadoHttp());
        assertEquals("{\"id\":5}", fila.getCuerpo());
        assertEquals("\"1\"", fila.getEtag());
        // Se guarda la huella, nunca el pedido: el token del medio de pago no
        // queda en la base.
        assertEquals(64, fila.getHuella().length());
        assertFalse(fila.getHuella().contains("tok_visa"));
    }

    @Test
    void laClaveEsPorUsuario() {
        servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", reservaDelTurno(5));

        verify(claveDAO).buscar(PACIENTE, CLAVE);
    }

    @Test
    void siLaOperacionFallaNoSeRegistraNingunaRespuesta() {
        // El contenedor ademas revierte la transaccion y se lleva la fila: el
        // reintento vuelve a ejecutar.
        ArgumentCaptor<ClaveDeIdempotencia> guardada = ArgumentCaptor.forClass(ClaveDeIdempotencia.class);
        Supplier<RespuestaGuardada> falla = () -> {
            throw new ConflictoDeNegocioException("El turno ya no está disponible");
        };

        assertThrows(ConflictoDeNegocioException.class,
                () -> servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", falla));

        verify(claveDAO).guardarYSincronizar(guardada.capture());
        assertNull(guardada.getValue().getEstadoHttp());
        assertNull(guardada.getValue().getCuerpo());
    }

    // ---- Pedidos simultaneos ----------------------------------------------

    @Test
    void unPedidoSimultaneoConLaMismaClaveEs409YNoEjecuta() {
        // Asi llega la violacion del indice UNIQUE desde el DAO (que es un EJB).
        SQLException duplicada = new SQLException("duplicate key value", "23505");
        doThrow(new EJBTransactionRolledbackException("rollback",
                new PersistenceException("could not execute statement", duplicada)))
                .when(claveDAO).guardarYSincronizar(any());

        ConflictoDeNegocioException e = assertThrows(ConflictoDeNegocioException.class,
                () -> servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", reservaDelTurno(5)));

        assertEquals("Hay otro pedido en curso con la misma Idempotency-Key: reintentá en unos segundos.",
                e.getMessage());
        assertEquals(0, ejecuciones.get());
    }

    @Test
    void otraFallaAlGuardarLaClaveNoSeDisfrazaDe409() {
        EJBTransactionRolledbackException caida = new EJBTransactionRolledbackException("rollback",
                new PersistenceException(new SQLException("connection refused", "08001")));
        doThrow(caida).when(claveDAO).guardarYSincronizar(any());

        assertSame(caida, assertThrows(EJBTransactionRolledbackException.class,
                () -> servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", reservaDelTurno(5))));
        assertEquals(0, ejecuciones.get());
    }

    // ---- Excepciones de la operacion --------------------------------------

    @Test
    void unAccesoDenegadoQueElContenedorEnvolvioSaleComoAccesoDenegado() {
        // Sin desenvolverlo, "el turno es de otro paciente" salia como 500.
        EJBAccessException ajeno = new EJBAccessException("El turno fue reservado por otro paciente.");
        Supplier<RespuestaGuardada> operacion = () -> {
            throw new EJBTransactionRolledbackException("rollback", ajeno);
        };

        assertSame(ajeno, assertThrows(EJBAccessException.class,
                () -> servicio.ejecutar(CLAVE, "POST /turnos turnoId=5", operacion)));
    }

    // ---- Formato de la clave ----------------------------------------------

    @Test
    void unaClaveVaciaEsDatoInvalido() {
        assertThrows(DatosInvalidosException.class,
                () -> servicio.ejecutar("  ", "POST /turnos turnoId=5", reservaDelTurno(5)));
        verify(claveDAO, never()).buscar(anyString(), anyString());
    }

    @Test
    void unaClaveDeMasDeCienCaracteresEsDatoInvalido() {
        String larga = "x".repeat(ServicioDeIdempotencia.LARGO_MAXIMO_CLAVE + 1);

        assertThrows(DatosInvalidosException.class,
                () -> servicio.ejecutar(larga, "POST /turnos turnoId=5", reservaDelTurno(5)));
    }

    @Test
    void unaClaveConEspaciosOCaracteresNoAsciiEsDatoInvalido() {
        assertThrows(DatosInvalidosException.class,
                () -> servicio.ejecutar("clave con espacios", "POST /turnos turnoId=5", reservaDelTurno(5)));
        assertThrows(DatosInvalidosException.class,
                () -> servicio.ejecutar("reservación", "POST /turnos turnoId=5", reservaDelTurno(5)));
    }

    // ---- Limpieza ---------------------------------------------------------

    @Test
    void seBorranLasClavesDeMasDeVeinticuatroHoras() {
        servicio.borrarVencidas();

        verify(claveDAO).borrarCreadasAntesDe(AHORA.minusHours(24));
    }

    // ---- Ayudas -----------------------------------------------------------

    // Lo que el contenedor inyecta por campo (@Resource, @Inject).
    private void inyectar(String campo, Object valor) throws Exception {
        Field field = ServicioDeIdempotencia.class.getDeclaredField(campo);
        field.setAccessible(true);
        field.set(servicio, valor);
    }

    /** La operacion simulada: cuenta cuantas veces se ejecuto de verdad. */
    private Supplier<RespuestaGuardada> reservaDelTurno(int turnoId) {
        return () -> {
            ejecuciones.incrementAndGet();
            return RespuestaGuardada.nueva(200, "{\"id\":" + turnoId + "}", "\"1\"");
        };
    }

    /** buscar y guardarYSincronizar sobre un mapa, como lo harian sobre la tabla. */
    private void conLaBase() {
        Map<String, ClaveDeIdempotencia> tabla = new HashMap<>();
        when(claveDAO.buscar(anyString(), anyString()))
                .thenAnswer(invocacion -> tabla.get(invocacion.getArgument(0) + "|" + invocacion.getArgument(1)));
        doAnswer(invocacion -> {
            ClaveDeIdempotencia fila = invocacion.getArgument(0);
            tabla.put(fila.getUsuario() + "|" + fila.getClave(), fila);
            return null;
        }).when(claveDAO).guardarYSincronizar(any());
    }
}
