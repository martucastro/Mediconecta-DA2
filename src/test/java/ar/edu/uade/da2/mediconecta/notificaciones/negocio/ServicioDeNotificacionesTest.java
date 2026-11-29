package ar.edu.uade.da2.mediconecta.notificaciones.negocio;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ar.edu.uade.da2.mediconecta.notificaciones.datos.Notificacion;
import ar.edu.uade.da2.mediconecta.notificaciones.datos.NotificacionDAO;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;

import java.security.Principal;
import java.util.List;

import jakarta.ejb.EJBAccessException;
import jakarta.ejb.EJBException;
import jakarta.ejb.SessionContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Prueba la logica del recordatorio sin levantar WildFly: el DAO se reemplaza
 * por un doble de Mockito, igual que en ServicioDeTurnosTest.
 */
@ExtendWith(MockitoExtension.class)
class ServicioDeNotificacionesTest {

    @Mock
    private NotificacionDAO notificacionDAO;

    @Mock
    private SessionContext contexto;

    @Mock
    private ServicioDeUsuariosLocal servicioDeUsuarios;

    private ServicioDeNotificaciones servicio;

    @BeforeEach
    void preparar() {
        servicio = new ServicioDeNotificaciones(notificacionDAO, servicioDeUsuarios, contexto);
    }

    @Test
    void guardaElRegistroConElMensajeDelTurno() {
        when(notificacionDAO.existePorTurno(7L)).thenReturn(false);

        servicio.notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00");

        ArgumentCaptor<Notificacion> captor = ArgumentCaptor.forClass(Notificacion.class);
        verify(notificacionDAO).guardar(captor.capture());
        Notificacion guardada = captor.getValue();
        assertEquals(7L, guardada.getTurnoId());
        assertEquals(3L, guardada.getPacienteId());
        assertEquals("LOG", guardada.getCanal());
        assertEquals("Tu turno #7 quedo confirmado para el 20/10/2026 a las 10:00.", guardada.getMensaje());
    }

    @Test
    void elConstructorDelContenedorNotificaSinContextoDeLlamada() {
        // El MDB llama sin usuario: notificar no usa el SessionContext.
        ServicioDeNotificaciones delContenedor = new ServicioDeNotificaciones(notificacionDAO, servicioDeUsuarios);

        delContenedor.notificarTurnoConfirmado(8L, 3L, null);

        ArgumentCaptor<Notificacion> captor = ArgumentCaptor.forClass(Notificacion.class);
        verify(notificacionDAO).guardar(captor.capture());
        assertEquals("Tu turno #8 quedo confirmado para el fecha sin informar.", captor.getValue().getMensaje());
    }

    @Test
    void noDuplicaSiElTurnoYaFueNotificado() {
        when(notificacionDAO.existePorTurno(7L)).thenReturn(true);

        servicio.notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00");

        verify(notificacionDAO, never()).guardar(any(Notificacion.class));
    }

    @Test
    void elMismoMensajeEntregadoDosVecesGuardaUnaSolaNotificacion() {
        // Primera entrega: no hay nada. Segunda: ya esta guardada.
        when(notificacionDAO.existePorTurno(7L)).thenReturn(false, true);

        servicio.notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00");
        servicio.notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00");

        verify(notificacionDAO, times(1)).guardar(any(Notificacion.class));
    }

    @Test
    void siDosEntregasConcurrentesChocanConElUniqueSeDescartaElDuplicadoSinError() {
        // Las dos entregas vieron "no existe"; la segunda pierde contra el UNIQUE
        // de turnoId y, al revisar de nuevo, el turno ya esta notificado.
        when(notificacionDAO.existePorTurno(7L)).thenReturn(false, true);
        doThrow(new EJBException("duplicate key value violates unique constraint"))
                .when(notificacionDAO).guardar(any(Notificacion.class));

        assertDoesNotThrow(() -> servicio.notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00"));
    }

    @Test
    void siElGuardadoFallaPorOtraCausaLaExcepcionSubeParaQueArtemisReintente() {
        // La base no responde: el turno sigue sin notificacion, no es un duplicado.
        when(notificacionDAO.existePorTurno(7L)).thenReturn(false, false);
        doThrow(new EJBException("la base no responde"))
                .when(notificacionDAO).guardar(any(Notificacion.class));

        assertThrows(EJBException.class,
                () -> servicio.notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00"));
    }

    @Test
    void siLaFechaNoEsIsoLaDejaTalCual() {
        when(notificacionDAO.existePorTurno(7L)).thenReturn(false);

        servicio.notificarTurnoConfirmado(7L, 3L, "pasado manana");

        ArgumentCaptor<Notificacion> captor = ArgumentCaptor.forClass(Notificacion.class);
        verify(notificacionDAO).guardar(captor.capture());
        assertTrue(captor.getValue().getMensaje().contains("pasado manana"));
    }

    @Test
    void siFaltaLaFechaNoGuardaElTextoNull() {
        when(notificacionDAO.existePorTurno(7L)).thenReturn(false);

        servicio.notificarTurnoConfirmado(7L, 3L, null);

        ArgumentCaptor<Notificacion> captor = ArgumentCaptor.forClass(Notificacion.class);
        verify(notificacionDAO).guardar(captor.capture());
        assertTrue(captor.getValue().getMensaje().contains("fecha sin informar"));
    }

    @Test
    void listarMiasDevuelveLasDelPacienteAutenticado() {
        Usuario paciente = new Usuario("Ana Perez", "ana@test.com", "PACIENTE", "hash");
        paciente.setId(3L);
        Principal principal = () -> "ana@test.com";
        when(contexto.getCallerPrincipal()).thenReturn(principal);
        when(servicioDeUsuarios.obtenerPorEmail("ana@test.com")).thenReturn(paciente);
        Notificacion una = new Notificacion(7L, 3L, "LOG", "hola");
        when(notificacionDAO.buscarPorPaciente(3L)).thenReturn(List.of(una));

        assertEquals(List.of(una), servicio.listarMias());
    }

    @Test
    void listarMiasConUnCallerQueNoExisteEsAccesoDenegado() {
        Principal fantasma = () -> "fantasma@test.com";
        when(contexto.getCallerPrincipal()).thenReturn(fantasma);
        when(servicioDeUsuarios.obtenerPorEmail("fantasma@test.com")).thenReturn(null);

        assertThrows(EJBAccessException.class, () -> servicio.listarMias());
        verify(notificacionDAO, never()).buscarPorPaciente(any());
    }
}
