package ar.edu.uade.da2.mediconecta.telemedicina.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.SesionVideo;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.SesionVideoDAO;
import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoTestSupport;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import jakarta.ejb.Schedule;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;

/** SCRUM-146: el proceso en segundo plano que crea las salas que quedaron pendientes. */
@ExtendWith(MockitoExtension.class)
class ReintentoDeSalasTest {

    private static final SalaDeVideo SALA =
            new SalaDeVideo("sala-9", "https://video/sala-9#host", "https://video/sala-9#guest");

    @Mock
    private SesionVideoDAO sesionDAO;
    @Mock
    private ProveedorDeVideoAdapter proveedor;
    @Mock
    private ServicioDeTurnosLocal servicioDeTurnos;

    @InjectMocks
    private ReintentoDeSalas reintento;

    @Test
    void conElProveedorDeVueltaCreaLaSalaYCompletaLaSesion() {
        Turno turno = turno(5L, 1L, EstadoTurno.CONFIRMADO);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno);
        when(proveedor.crearSala(5L, turno.getFechaHora())).thenReturn(SALA);
        when(sesionDAO.completarSiPendiente(5L, 1L, "sala-9", "https://video/sala-9#host",
                "https://video/sala-9#guest")).thenReturn(true);

        reintento.reintentarPendientes();

        verify(sesionDAO).completarSiPendiente(5L, 1L, "sala-9", "https://video/sala-9#host",
                "https://video/sala-9#guest");
        verify(sesionDAO, never()).cancelarSiPendiente(anyLong());
    }

    @Test
    void conElProveedorDeVueltaNoSeBorraLaSalaGuardada() {
        Turno turno = turno(5L, 1L, EstadoTurno.CONFIRMADO);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno);
        when(proveedor.crearSala(5L, turno.getFechaHora())).thenReturn(SALA);
        when(sesionDAO.completarSiPendiente(any(), any(), any(), any(), any())).thenReturn(true);

        reintento.reintentarPendientes();

        verify(proveedor, never()).eliminarSala(any());
    }

    @Test
    void unaSesionQueYaNoEstabaPendienteBorraLaSalaRecienCreada() {
        // DEF-10: la sala recien creada no la usa nadie; se borra del proveedor.
        Turno turno = turno(5L, 1L, EstadoTurno.EN_HOLD);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno);
        when(proveedor.crearSala(5L, turno.getFechaHora())).thenReturn(SALA);
        when(sesionDAO.completarSiPendiente(any(), any(), any(), any(), any())).thenReturn(false);

        reintento.reintentarPendientes();

        verify(proveedor).eliminarSala("sala-9");
    }

    @Test
    void siNoSePuedeGuardarLaSalaSeBorraDelProveedor() {
        // DEF-10: si falla el UPDATE, la sala ya creada quedaria huerfana.
        Turno turno = turno(5L, 1L, EstadoTurno.CONFIRMADO);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno);
        when(proveedor.crearSala(5L, turno.getFechaHora())).thenReturn(SALA);
        when(sesionDAO.completarSiPendiente(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("base caida"));

        reintento.reintentarPendientes();

        verify(proveedor).eliminarSala("sala-9");
    }

    @Test
    void siTampocoSePuedeBorrarLaSalaNoSeDetieneLaPasada() {
        Turno turno = turno(5L, 1L, EstadoTurno.EN_HOLD);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno);
        when(proveedor.crearSala(5L, turno.getFechaHora())).thenReturn(SALA);
        when(sesionDAO.completarSiPendiente(any(), any(), any(), any(), any())).thenReturn(false);
        org.mockito.Mockito.doThrow(new ProveedorDeVideoNoDisponibleException("caido"))
                .when(proveedor).eliminarSala("sala-9");

        reintento.reintentarPendientes();

        verify(proveedor).eliminarSala("sala-9");
    }

    @Test
    void conElProveedorTodaviaCaidoCortaLaPasadaYLaSesionSigueSinTocarse() {
        when(sesionDAO.listarPendientes())
                .thenReturn(List.of(pendiente(5L, 1L), pendiente(6L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno(5L, 1L, EstadoTurno.CONFIRMADO));
        when(proveedor.crearSala(anyLong(), any()))
                .thenThrow(new ProveedorDeVideoNoDisponibleException("sigue caido"));

        reintento.reintentarPendientes();

        verify(proveedor).crearSala(anyLong(), any());
        verify(sesionDAO, never()).completarSiPendiente(any(), any(), any(), any(), any());
        verify(sesionDAO, never()).cancelarSiPendiente(anyLong());
    }

    @Test
    void unTurnoCanceladoCancelaLaSalaPendienteEnVezDeReintentar() {
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno(5L, 1L, EstadoTurno.CANCELADO));

        reintento.reintentarPendientes();

        verify(sesionDAO).cancelarSiPendiente(5L);
        verify(proveedor, never()).crearSala(anyLong(), any());
    }

    @Test
    void unTurnoTomadoPorOtroPacienteNoRecibeLaSalaDelAnterior() {
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno(5L, 2L, EstadoTurno.CONFIRMADO));

        reintento.reintentarPendientes();

        verify(sesionDAO).cancelarSiPendiente(5L);
        verify(proveedor, never()).crearSala(anyLong(), any());
    }

    @Test
    void unTurnoInexistenteTambienCancelaLaSalaPendiente() {
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(null);

        reintento.reintentarPendientes();

        verify(sesionDAO).cancelarSiPendiente(5L);
    }

    @Test
    void unaSalaRechazadaPorElProveedorNoDetieneLasDemas() {
        Turno primero = turno(5L, 1L, EstadoTurno.CONFIRMADO);
        Turno segundo = turno(6L, 1L, EstadoTurno.CONFIRMADO);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L), pendiente(6L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(primero);
        when(servicioDeTurnos.obtenerTurnoDelSistema(6L)).thenReturn(segundo);
        when(proveedor.crearSala(5L, primero.getFechaHora())).thenThrow(new ConflictoDeNegocioException("rechazada"));
        when(proveedor.crearSala(6L, segundo.getFechaHora())).thenReturn(SALA);

        reintento.reintentarPendientes();

        verify(sesionDAO).completarSiPendiente(6L, 1L, "sala-9", "https://video/sala-9#host",
                "https://video/sala-9#guest");
    }

    @Test
    void sinPendientesNoHaceNada() {
        when(sesionDAO.listarPendientes()).thenReturn(List.of());

        reintento.reintentarPendientes();

        verify(proveedor, never()).crearSala(anyLong(), any());
    }

    @Test
    void estaProgramadoCadaQuinceSegundosYSinTransaccionPorLaLlamadaHttp() throws Exception {
        var metodo = ReintentoDeSalas.class.getMethod("reintentarPendientes");

        Schedule programacion = metodo.getAnnotation(Schedule.class);
        assertNotNull(programacion);
        assertEquals("*/15", programacion.second());
        assertEquals(false, programacion.persistent());
        assertEquals(TransactionAttributeType.NOT_SUPPORTED,
                metodo.getAnnotation(TransactionAttribute.class).value());
    }

    @Test
    void unaSesionQueDejoDeEstarPendienteNoSePisa() {
        // completarSiPendiente es un UPDATE condicional: si la sesion se cancelo
        // mientras se pedia la sala, no escribe y no se cancela nada mas.
        Turno turno = turno(5L, 1L, EstadoTurno.EN_HOLD);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(turno);
        when(proveedor.crearSala(5L, turno.getFechaHora())).thenReturn(SALA);
        when(sesionDAO.completarSiPendiente(5L, 1L, "sala-9", "https://video/sala-9#host",
                "https://video/sala-9#guest")).thenReturn(false);

        reintento.reintentarPendientes();

        verify(sesionDAO).completarSiPendiente(5L, 1L, "sala-9", "https://video/sala-9#host",
                "https://video/sala-9#guest");
        verify(sesionDAO, never()).cancelarSiPendiente(anyLong());
    }

    @Test
    void unErrorInesperadoConUnaSalaNoDetieneLasDemas() {
        Turno primero = turno(5L, 1L, EstadoTurno.CONFIRMADO);
        Turno segundo = turno(6L, 1L, EstadoTurno.CONFIRMADO);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L), pendiente(6L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(primero);
        when(servicioDeTurnos.obtenerTurnoDelSistema(6L)).thenReturn(segundo);
        when(proveedor.crearSala(5L, primero.getFechaHora())).thenThrow(new IllegalStateException("inesperado"));
        when(proveedor.crearSala(6L, segundo.getFechaHora())).thenReturn(SALA);

        reintento.reintentarPendientes();

        verify(sesionDAO).completarSiPendiente(6L, 1L, "sala-9", "https://video/sala-9#host",
                "https://video/sala-9#guest");
        verify(sesionDAO, never()).cancelarSiPendiente(anyLong());
    }

    @Test
    void unTurnoSinPacienteCancelaLaSalaPendiente() {
        Turno liberado = turno(5L, 1L, EstadoTurno.CONFIRMADO);
        liberado.setPaciente(null);
        when(sesionDAO.listarPendientes()).thenReturn(List.of(pendiente(5L, 1L)));
        when(servicioDeTurnos.obtenerTurnoDelSistema(5L)).thenReturn(liberado);

        reintento.reintentarPendientes();

        verify(sesionDAO).cancelarSiPendiente(5L);
        verify(proveedor, never()).crearSala(anyLong(), any());
    }

    @Test
    void elProxyDeCdiTieneUnConstructorSinArgumentosNoPrivado() throws Exception {
        // Sin el, WildFly no puede armar la vista sin interfaz del EJB y el despliegue falla.
        var constructor = ReintentoDeSalas.class.getDeclaredConstructor();
        assertFalse(java.lang.reflect.Modifier.isPrivate(constructor.getModifiers()));
        assertNotNull(new ReintentoDeSalas());
    }

    private static SesionVideo pendiente(Long turnoId, Long pacienteId) {
        return SesionVideo.pendiente(turnoId, pacienteId, 99L);
    }

    private static Turno turno(Long id, Long pacienteId, EstadoTurno estado) {
        Usuario paciente = new Usuario("Paciente", "p" + pacienteId + "@mediconecta.com", "PACIENTE", "hash");
        paciente.setId(pacienteId);
        Turno turno = new Turno(null, LocalDateTime.now().plusDays(1), ModalidadTurno.TELEMEDICINA, null);
        turno.setId(id);
        turno.setPaciente(paciente);
        TurnoTestSupport.forzarEstado(turno, estado);
        return turno;
    }
}
