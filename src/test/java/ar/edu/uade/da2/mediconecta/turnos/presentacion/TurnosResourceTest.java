package ar.edu.uade.da2.mediconecta.turnos.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import jakarta.ws.rs.core.Response;

/**
 * Un POST sin cuerpo llega como request nulo: tiene que ser 400 (via
 * DatosInvalidosMapper), no un NullPointerException que sale como 500.
 */
class TurnosResourceTest {

    private static final LocalDateTime MANANA = LocalDateTime.of(2026, 12, 1, 10, 30);

    private final ServicioDeTurnosLocal servicio = mock(ServicioDeTurnosLocal.class);
    private final TurnosResource recurso = new TurnosResource(servicio);

    @Test
    void reservarSinCuerpoEsDatoInvalido() {
        assertThrows(DatosInvalidosException.class, () -> recurso.reservar(null));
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

    // ---- Lecturas -----------------------------------------------------------

    @Test
    void laDisponibilidadSaleComoDTOsEnElOrdenDelServicio() {
        when(servicio.consultarDisponibilidad(2L)).thenReturn(List.of(turno(10L), turno(11L)));

        List<TurnoDTO> salida = recurso.consultarDisponibilidad(2L);

        assertEquals(List.of(10L, 11L), salida.stream().map(TurnoDTO::id).toList());
        assertEquals("Dra. Ana Gómez", salida.get(0).profesionalNombre());
    }

    @Test
    void misTurnosConFechaLaPasaParseadaYRespondeOk() {
        when(servicio.misTurnos(LocalDate.of(2026, 12, 1))).thenReturn(List.of(turno(10L)));

        Response respuesta = recurso.misTurnos("2026-12-01");

        assertEquals(200, respuesta.getStatus());
        assertEquals(List.of(new TurnoDTO(turno(10L))), respuesta.getEntity());
    }

    @Test
    void misTurnosSinFechaOConFechaEnBlancoNoFiltra() {
        when(servicio.misTurnos(null)).thenReturn(List.of());

        assertEquals(List.of(), recurso.misTurnos(null).getEntity());
        assertEquals(List.of(), recurso.misTurnos("  ").getEntity());
    }

    // ---- Apertura de franjas ------------------------------------------------

    @Test
    void abrirDisponibilidadResponde201ConLaFranja() {
        NuevaDisponibilidadRequest solicitud = new NuevaDisponibilidadRequest();
        solicitud.setFechaHora(MANANA);
        solicitud.setModalidad(" telemedicina ");
        when(servicio.abrirDisponibilidad(MANANA, ModalidadTurno.TELEMEDICINA, null)).thenReturn(turno(12L));

        Response respuesta = recurso.abrirDisponibilidad(solicitud);

        assertEquals(201, respuesta.getStatus());
        assertEquals(12L, ((TurnoDTO) respuesta.getEntity()).id());
    }

    @Test
    void sinModalidadElNegocioRecibeNullYElConsultorioTalCual() {
        NuevaDisponibilidadRequest solicitud = new NuevaDisponibilidadRequest();
        solicitud.setFechaHora(MANANA);
        solicitud.setModalidad(" ");
        solicitud.setConsultorio("Consultorio 3");
        when(servicio.abrirDisponibilidad(any(), any(), any())).thenReturn(turno(13L));

        recurso.abrirDisponibilidad(solicitud);

        verify(servicio).abrirDisponibilidad(MANANA, null, "Consultorio 3");
    }

    @Test
    void sinModalidadEnElCuerpoElNegocioRecibeNull() {
        NuevaDisponibilidadRequest solicitud = new NuevaDisponibilidadRequest();
        solicitud.setFechaHora(MANANA);
        when(servicio.abrirDisponibilidad(MANANA, null, null)).thenReturn(turno(14L));

        assertEquals(201, recurso.abrirDisponibilidad(solicitud).getStatus());
        verify(servicio).abrirDisponibilidad(MANANA, null, null);
    }

    @Test
    void elConstructorDelProxyNoAtiendePedidos() {
        TurnosResource delProxy = new TurnosResource();

        assertThrows(NullPointerException.class, () -> delProxy.cancelar(1L));
    }

    @Test
    void unaModalidadDesconocidaNoLlegaAlNegocio() {
        NuevaDisponibilidadRequest solicitud = new NuevaDisponibilidadRequest();
        solicitud.setModalidad("domicilio");

        assertThrows(DatosInvalidosException.class, () -> recurso.abrirDisponibilidad(solicitud));
        verifyNoInteractions(servicio);
    }

    // ---- Reserva, confirmacion y cancelacion --------------------------------

    @Test
    void reservarDevuelveElHoldConOk() {
        ReservaTurnoRequest reserva = new ReservaTurnoRequest();
        reserva.setTurnoId(10L);
        when(servicio.reservarTurno(10L)).thenReturn(turno(10L));

        Response respuesta = recurso.reservar(reserva);

        assertEquals(200, respuesta.getStatus());
        assertEquals(new TurnoDTO(turno(10L)), respuesta.getEntity());
    }

    @Test
    void confirmarPasaElTokenDelCuerpo() {
        ConfirmarTurnoRequest cuerpo = new ConfirmarTurnoRequest();
        cuerpo.setTokenMedioDePago("tok_visa");
        when(servicio.confirmarTurno(10L, "tok_visa")).thenReturn(turno(10L));

        Response respuesta = recurso.confirmar(10L, cuerpo);

        assertEquals(200, respuesta.getStatus());
        assertEquals(10L, ((TurnoDTO) respuesta.getEntity()).id());
    }

    @Test
    void confirmarSinCuerpoVaSinToken() {
        when(servicio.confirmarTurno(10L, null)).thenReturn(turno(10L));

        assertEquals(200, recurso.confirmar(10L, null).getStatus());
        verify(servicio).confirmarTurno(10L, null);
    }

    @Test
    void cancelarDevuelveElTurnoConOk() {
        when(servicio.cancelarTurno(10L)).thenReturn(turno(10L));

        Response respuesta = recurso.cancelar(10L);

        assertEquals(200, respuesta.getStatus());
        assertEquals(new TurnoDTO(turno(10L)), respuesta.getEntity());
    }

    private static Turno turno(Long id) {
        Usuario profesional = new Usuario("Dra. Ana Gómez", "ana@mediconecta.com", "PROFESIONAL", "hash");
        profesional.setId(2L);
        Turno turno = new Turno(profesional, MANANA);
        turno.setId(id);
        return turno;
    }
}
