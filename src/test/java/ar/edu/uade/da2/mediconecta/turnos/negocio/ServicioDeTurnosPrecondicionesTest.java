package ar.edu.uade.da2.mediconecta.turnos.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.comun.negocio.VersionDesactualizadaException;
import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoDAO;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoTestSupport;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuarios;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;
import jakarta.ejb.EJBAccessException;
import jakarta.ejb.SessionContext;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSProducer;
import jakarta.jms.MapMessage;
import jakarta.jms.Topic;

/**
 * If-Match y lectura con ETag de ServicioDeTurnos (SCRUM-141).
 *
 * La precondicion se evalua en el servicio, con el lock de la fila tomado, y
 * no en el recurso: por eso el 412 se prueba aca. Un 412 no cambia nada: ni el
 * estado, ni el evento de confirmacion, ni el mensaje al topico.
 */
@ExtendWith(MockitoExtension.class)
class ServicioDeTurnosPrecondicionesTest {

    @Mock
    private SessionContext contexto;
    @Mock
    private TurnoDAO turnoDAO;
    @Mock
    private ExpiradorDeHolds expirador;
    @Mock
    private ServicioDeUsuariosLocal servicioDeUsuarios;
    @Mock
    private JMSContext jmsContext;
    @Mock
    private Topic topicoTurnoConfirmado;
    @Mock
    private JMSProducer productor;

    private ServicioDeTurnos servicio;

    private final EventoSincronico<TurnoEnConfirmacion> eventoConfirmacion = new EventoSincronico<>();
    private final EventoSincronico<TurnoEnCancelacion> eventoCancelacion = new EventoSincronico<>();
    private int confirmacionesAvisadas;

    private Usuario paciente;
    private Usuario otroPaciente;
    private Usuario profesional;

    @BeforeEach
    void preparar() throws Exception {
        paciente = usuario(1L, "paciente@mediconecta.com");
        otroPaciente = usuario(3L, "otro@mediconecta.com");
        profesional = usuario(2L, "profesional@mediconecta.com");
        servicio = new ServicioDeTurnos(turnoDAO, expirador, servicioDeUsuarios,
                new EventoSincronico<TurnoEnReserva>(), eventoConfirmacion, eventoCancelacion, jmsContext);
        // Los @Resource los inyecta el contenedor despues del constructor.
        inyectar(servicio, "contexto", contexto);
        inyectar(servicio, "topicoTurnoConfirmado", topicoTurnoConfirmado);
        eventoConfirmacion.observadoPor(evento -> confirmacionesAvisadas++);
    }

    // ---- If-Match en confirmar ------------------------------------------------

    @Test
    void confirmarConUnaVersionViejaEs412YNoCambiaNada() throws Exception {
        Turno turno = turnoEnHold(10L, 3L);
        autenticadoComo(paciente);
        when(turnoDAO.buscarParaActualizar(10L)).thenReturn(turno);

        VersionDesactualizadaException e = assertThrows(VersionDesactualizadaException.class,
                () -> servicio.confirmarTurno(10L, null, Set.of(2L)));

        assertEquals("El turno cambió desde que lo consultaste: volvé a cargarlo antes de seguir.",
                e.getMessage());
        assertEquals(EstadoTurno.EN_HOLD, turno.getEstado());
        assertEquals(0, confirmacionesAvisadas, "no se cobra ni se crea la sala");
        verify(turnoDAO, never()).actualizar(any());
        verify(expirador, never()).cancelar(any());
        verify(jmsContext, never()).createProducer();
    }

    @Test
    void confirmarConLaVersionVigenteConfirma() throws Exception {
        Turno turno = turnoEnHold(11L, 3L);
        prepararConfirmacion(turno);

        Turno confirmado = servicio.confirmarTurno(11L, null, Set.of(3L));

        assertEquals(EstadoTurno.CONFIRMADO, confirmado.getEstado());
        assertEquals(1, confirmacionesAvisadas);
    }

    @Test
    void sinIfMatchNoHayPrecondicion() throws Exception {
        Turno turno = turnoEnHold(12L, 7L);
        prepararConfirmacion(turno);

        assertEquals(EstadoTurno.CONFIRMADO, servicio.confirmarTurno(12L, null, null).getEstado());
    }

    @Test
    void unIfMatchSinNingunaVersionValidaEs412() throws Exception {
        // El recurso traduce If-Match: W/"3" o "abc" a un conjunto vacio.
        Turno turno = turnoEnHold(13L, 3L);
        autenticadoComo(paciente);
        when(turnoDAO.buscarParaActualizar(13L)).thenReturn(turno);

        assertThrows(VersionDesactualizadaException.class,
                () -> servicio.confirmarTurno(13L, null, Set.of()));
    }

    @Test
    void otroPacienteRecibe403AunqueLaVersionNoCoincida() throws Exception {
        // Un 412 le contaria que el turno ajeno cambio.
        Turno turno = turnoEnHold(14L, 3L);
        autenticadoComo(otroPaciente);
        when(turnoDAO.buscarParaActualizar(14L)).thenReturn(turno);

        assertThrows(EJBAccessException.class, () -> servicio.confirmarTurno(14L, null, Set.of(1L)));
    }

    @Test
    void confirmarSincronizaAntesDeDevolverParaQueElEtagSeaElNuevo() throws Exception {
        Turno turno = turnoEnHold(15L, 3L);
        prepararConfirmacion(turno);

        servicio.confirmarTurno(15L, null, null);

        InOrder orden = inOrder(turnoDAO);
        orden.verify(turnoDAO).actualizar(turno);
        orden.verify(turnoDAO).sincronizar();
    }

    // ---- If-Match en cancelar -------------------------------------------------

    @Test
    void cancelarConUnaVersionViejaEs412YElHoldSigue() throws Exception {
        Turno turno = turnoEnHold(20L, 5L);
        autenticadoComo(paciente);
        when(turnoDAO.buscarParaActualizar(20L)).thenReturn(turno);

        assertThrows(VersionDesactualizadaException.class,
                () -> servicio.cancelarTurno(20L, Set.of(4L)));

        assertEquals(EstadoTurno.EN_HOLD, turno.getEstado());
        assertSame(paciente, turno.getPaciente());
        verify(turnoDAO, never()).actualizar(any());
        verify(expirador, never()).cancelar(any());
    }

    @Test
    void cancelarConLaVersionVigenteLiberaElHoldYSincroniza() throws Exception {
        Turno turno = turnoEnHold(21L, 5L);
        autenticadoComo(paciente);
        when(turnoDAO.buscarParaActualizar(21L)).thenReturn(turno);
        when(turnoDAO.actualizar(turno)).thenReturn(turno);

        Turno cancelado = servicio.cancelarTurno(21L, Set.of(5L));

        assertEquals(EstadoTurno.DISPONIBLE, cancelado.getEstado());
        InOrder orden = inOrder(turnoDAO);
        orden.verify(turnoDAO).actualizar(turno);
        orden.verify(turnoDAO).sincronizar();
    }

    // ---- Reservar devuelve la version nueva -----------------------------------

    @Test
    void reservarSincronizaAntesDeDevolverParaQueElEtagSeaElNuevo() throws Exception {
        Turno turno = new Turno(profesional, LocalDateTime.now().plusDays(2));
        turno.setId(30L);
        autenticadoComo(paciente);
        when(turnoDAO.buscarParaActualizar(30L)).thenReturn(turno);

        servicio.reservarTurno(30L);

        InOrder orden = inOrder(turnoDAO);
        orden.verify(turnoDAO).actualizar(turno);
        orden.verify(turnoDAO).sincronizar();
    }

    // ---- verTurno (GET /api/turnos/{id}) --------------------------------------

    @Test
    void elPacienteDelTurnoLoVe() throws Exception {
        Turno turno = turnoEnHold(40L, 1L);
        autenticadoComo(paciente);
        when(turnoDAO.buscarPorId(40L)).thenReturn(turno);

        assertSame(turno, servicio.verTurno(40L));
    }

    @Test
    void elProfesionalDelTurnoLoVe() throws Exception {
        Turno turno = turnoEnHold(41L, 1L);
        autenticadoComo(profesional);
        when(turnoDAO.buscarPorId(41L)).thenReturn(turno);

        assertSame(turno, servicio.verTurno(41L));
    }

    @Test
    void unAdministradorVeCualquierTurno() throws Exception {
        Turno turno = turnoEnHold(42L, 1L);
        when(turnoDAO.buscarPorId(42L)).thenReturn(turno);
        when(contexto.isCallerInRole(ServicioDeUsuarios.ROL_ADMINISTRADOR)).thenReturn(true);

        assertSame(turno, servicio.verTurno(42L));
    }

    @Test
    void otroPacienteNoVeUnTurnoAjeno() throws Exception {
        when(turnoDAO.buscarPorId(43L)).thenReturn(turnoEnHold(43L, 1L));
        autenticadoComo(otroPaciente);

        assertThrows(EJBAccessException.class, () -> servicio.verTurno(43L));
    }

    @Test
    void unTurnoInexistenteRespondeIgualQueUnoAjeno() {
        when(turnoDAO.buscarPorId(44L)).thenReturn(null);
        autenticadoComo(paciente);

        assertThrows(EJBAccessException.class, () -> servicio.verTurno(44L));
    }

    // ---- Ayudas -----------------------------------------------------------

    private void prepararConfirmacion(Turno turno) {
        autenticadoComo(paciente);
        when(turnoDAO.buscarParaActualizar(turno.getId())).thenReturn(turno);
        when(turnoDAO.actualizar(turno)).thenReturn(turno);
        when(jmsContext.createMapMessage()).thenReturn(mock(MapMessage.class));
        when(jmsContext.createProducer()).thenReturn(productor);
    }

    private void autenticadoComo(Usuario usuario) {
        Principal principal = usuario::getEmail;
        when(contexto.getCallerPrincipal()).thenReturn(principal);
        when(servicioDeUsuarios.obtenerPorEmail(usuario.getEmail())).thenReturn(usuario);
    }

    private Turno turnoEnHold(Long id, Long version) throws Exception {
        Turno turno = new Turno(profesional, LocalDateTime.now().plusDays(2), ModalidadTurno.PRESENCIAL, null);
        turno.setId(id);
        turno.setPaciente(paciente);
        TurnoTestSupport.forzarEstado(turno, EstadoTurno.EN_HOLD);
        turno.setInicioHold(LocalDateTime.now());
        // Turno no tiene setVersion: la version la maneja JPA.
        inyectar(turno, "version", version);
        return turno;
    }

    private static Usuario usuario(Long id, String email) {
        Usuario usuario = new Usuario("Nombre", email, ServicioDeUsuarios.ROL_PACIENTE, "hash");
        usuario.setId(id);
        return usuario;
    }

    private static void inyectar(Object destino, String campo, Object valor) throws Exception {
        Field field = destino.getClass().getDeclaredField(campo);
        field.setAccessible(true);
        field.set(destino, valor);
    }
}
