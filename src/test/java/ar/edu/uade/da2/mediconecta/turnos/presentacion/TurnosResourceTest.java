package ar.edu.uade.da2.mediconecta.turnos.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.ClaveDeIdempotenciaReutilizadaException;
import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.RespuestaGuardada;
import ar.edu.uade.da2.mediconecta.comun.idempotencia.negocio.ServicioDeIdempotencia;
import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.comun.negocio.VersionDesactualizadaException;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;

/**
 * TurnosResource traduce HTTP: cuerpos nulos a 400, encabezados de
 * idempotencia y de version (SCRUM-141) a llamadas al negocio, y versiones a
 * ETag.
 */
@ExtendWith(MockitoExtension.class)
class TurnosResourceTest {

    @Mock
    private ServicioDeTurnosLocal servicio;
    @Mock
    private ServicioDeIdempotencia idempotencia;

    @InjectMocks
    private TurnosResource recurso;

    // Un POST sin cuerpo llega como request nulo: tiene que ser 400 (via
    // DatosInvalidosMapper), no un NullPointerException que sale como 500.
    @Test
    void reservarSinCuerpoEsDatoInvalido() {
        assertThrows(DatosInvalidosException.class, () -> recurso.reservar(null, null));
    }

    @Test
    void abrirDisponibilidadSinCuerpoEsDatoInvalido() {
        assertThrows(DatosInvalidosException.class, () -> recurso.abrirDisponibilidad(null));
    }

    // Los mensajes llegan tal cual a la pantalla (SCRUM-131): sin nombres de enum.
    @Test
    void unaModalidadDesconocidaSeExplicaConPalabras() {
        NuevaDisponibilidadRequest solicitud = new NuevaDisponibilidadRequest();
        solicitud.setModalidad("VIDEO");

        DatosInvalidosException e = assertThrows(DatosInvalidosException.class,
                () -> recurso.abrirDisponibilidad(solicitud));
        assertEquals("Modalidad desconocida: tiene que ser presencial o telemedicina",
                e.getMessage());
    }

    @Test
    void unaFechaMalEscritaLlevaTildeYElFormatoEsperado() {
        DatosInvalidosException e = assertThrows(DatosInvalidosException.class,
                () -> recurso.misTurnos("15/11/2026"));
        assertEquals("Fecha inválida: se espera el formato AAAA-MM-DD", e.getMessage());
    }

    // ---- GET /turnos/{id}: ETag e If-None-Match ---------------------------

    @Test
    void elTurnoSaleConSuEtagYSinCacheSinRevalidar() throws Exception {
        when(servicio.verTurno(7L)).thenReturn(turno(7L, 3L));

        Response respuesta = recurso.obtener(7L, null);

        assertEquals(200, respuesta.getStatus());
        assertEquals("\"3\"", respuesta.getHeaderString(HttpHeaders.ETAG));
        assertEquals("private, no-cache", respuesta.getHeaderString(HttpHeaders.CACHE_CONTROL));
        assertInstanceOf(TurnoDTO.class, respuesta.getEntity());
        assertEquals(3L, ((TurnoDTO) respuesta.getEntity()).getVersion());
    }

    @Test
    void conElIfNoneMatchDeLaVersionVigenteResponde304SinCuerpo() throws Exception {
        when(servicio.verTurno(7L)).thenReturn(turno(7L, 3L));

        Response respuesta = recurso.obtener(7L, "\"3\"");

        assertEquals(304, respuesta.getStatus());
        assertFalse(respuesta.hasEntity());
        assertEquals("\"3\"", respuesta.getHeaderString(HttpHeaders.ETAG));
    }

    @Test
    void conElIfNoneMatchDeUnaVersionViejaDevuelveElTurnoNuevo() throws Exception {
        when(servicio.verTurno(7L)).thenReturn(turno(7L, 4L));

        Response respuesta = recurso.obtener(7L, "\"3\"");

        assertEquals(200, respuesta.getStatus());
        assertEquals("\"4\"", respuesta.getHeaderString(HttpHeaders.ETAG));
    }

    // ---- If-Match en confirmar y cancelar ---------------------------------

    @Test
    void confirmarLeLlevaAlServicioLasVersionesDelIfMatch() throws Exception {
        when(servicio.confirmarTurno(7L, null, Set.of(3L))).thenReturn(turno(7L, 4L));

        Response respuesta = recurso.confirmar(7L, null, null, "\"3\"");

        assertEquals(200, respuesta.getStatus());
        // El ETag de la respuesta es la version nueva: sirve para el proximo If-Match.
        assertEquals("\"4\"", respuesta.getHeaderString(HttpHeaders.ETAG));
    }

    @Test
    void elIfMatchViejoLlegaComo412() {
        when(servicio.confirmarTurno(7L, null, Set.of(2L)))
                .thenThrow(new VersionDesactualizadaException("El turno cambió"));

        assertThrows(VersionDesactualizadaException.class, () -> recurso.confirmar(7L, null, null, "\"2\""));
    }

    @Test
    void cancelarLeLlevaAlServicioLasVersionesDelIfMatch() throws Exception {
        when(servicio.cancelarTurno(7L, Set.of(5L))).thenReturn(turno(7L, 6L));

        Response respuesta = recurso.cancelar(7L, "\"5\"");

        assertEquals("\"6\"", respuesta.getHeaderString(HttpHeaders.ETAG));
    }

    @Test
    void sinIfMatchNoHayPrecondicion() throws Exception {
        when(servicio.cancelarTurno(7L, null)).thenReturn(turno(7L, 6L));

        assertEquals(200, recurso.cancelar(7L, null).getStatus());
    }

    // ---- Idempotency-Key ------------------------------------------------------

    @Test
    void sinIdempotencyKeyNoPasaPorLaIdempotencia() throws Exception {
        when(servicio.reservarTurno(5L)).thenReturn(turno(5L, 1L));

        Response respuesta = recurso.reservar(reserva(5L), null);

        assertEquals(200, respuesta.getStatus());
        assertEquals("\"1\"", respuesta.getHeaderString(HttpHeaders.ETAG));
        verify(idempotencia, never()).ejecutar(anyString(), anyString(), any());
    }

    @Test
    void conIdempotencyKeyLaHuellaEsLaOperacionYElTurno() {
        when(idempotencia.ejecutar(eq("clave-1"), eq("POST /turnos turnoId=5"), any()))
                .thenReturn(RespuestaGuardada.nueva(200, "{\"id\":5}", "\"1\""));

        Response respuesta = recurso.reservar(reserva(5L), "clave-1");

        assertEquals(200, respuesta.getStatus());
        assertEquals("{\"id\":5}", respuesta.getEntity());
        assertEquals("\"1\"", respuesta.getHeaderString(HttpHeaders.ETAG));
        assertNull(respuesta.getHeaderString(TurnosResource.IDEMPOTENT_REPLAYED));
    }

    @Test
    void unaRespuestaRepetidaLoAvisaEnUnEncabezado() {
        when(idempotencia.ejecutar(eq("clave-1"), anyString(), any()))
                .thenReturn(new RespuestaGuardada(200, "{\"id\":5}", "\"1\"", true));

        Response respuesta = recurso.reservar(reserva(5L), "clave-1");

        assertEquals("{\"id\":5}", respuesta.getEntity());
        assertEquals("true", respuesta.getHeaderString(TurnosResource.IDEMPOTENT_REPLAYED));
    }

    @Test
    void laHuellaDeConfirmarIncluyeElMedioDePago() {
        // Por eso la misma clave con otro medio de pago es 422.
        ConfirmarTurnoRequest cuerpo = new ConfirmarTurnoRequest();
        cuerpo.setTokenMedioDePago("tok_visa_demo");
        when(idempotencia.ejecutar(eq("clave-2"), eq("PUT /turnos/7/confirmar tokenMedioDePago=tok_visa_demo"),
                any())).thenThrow(new ClaveDeIdempotenciaReutilizadaException("ya se usó"));

        assertThrows(ClaveDeIdempotenciaReutilizadaException.class,
                () -> recurso.confirmar(7L, cuerpo, "clave-2", null));
    }

    // ---- Ayudas -----------------------------------------------------------

    private static ReservaTurnoRequest reserva(Long turnoId) {
        ReservaTurnoRequest reserva = new ReservaTurnoRequest();
        reserva.setTurnoId(turnoId);
        return reserva;
    }

    private static Turno turno(Long id, Long version) throws Exception {
        Turno turno = new Turno(null, LocalDateTime.now().plusDays(1));
        turno.setId(id);
        Field campo = Turno.class.getDeclaredField("version");
        campo.setAccessible(true);
        campo.set(turno, version);
        return turno;
    }
}
