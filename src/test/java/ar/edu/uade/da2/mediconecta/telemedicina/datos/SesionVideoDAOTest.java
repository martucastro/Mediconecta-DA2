package ar.edu.uade.da2.mediconecta.telemedicina.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

/**
 * SCRUM-146: las consultas que usa ReintentoDeSalas para las salas pendientes.
 * El EntityManager es un doble; se verifica que cada una filtre por el estado
 * PENDIENTE y que sea condicional (UPDATE ... WHERE estado = PENDIENTE), para no
 * pisar una sesion cancelada mientras tanto.
 */
class SesionVideoDAOTest {

    @Mock
    private EntityManager em;

    @InjectMocks
    private SesionVideoDAO dao;

    @BeforeEach
    void preparar() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listarPendientesFiltraPorElEstadoPendiente() {
        TypedQuery<SesionVideo> consulta = mock(TypedQuery.class, Answers.RETURNS_SELF);
        SesionVideo sesion = SesionVideo.pendiente(5L, 1L, 2L);
        when(em.createQuery(anyString(), eq(SesionVideo.class))).thenReturn(consulta);
        when(consulta.getResultList()).thenReturn(List.of(sesion));

        List<SesionVideo> pendientes = dao.listarPendientes();

        assertEquals(List.of(sesion), pendientes);
        verify(consulta).setParameter("estado", EstadoSesionVideo.PENDIENTE);
    }

    @Test
    void completarSiPendienteEscribeLaSalaYDevuelveTrueSiActualizoUnaFila() {
        Query actualizacion = mock(Query.class, Answers.RETURNS_SELF);
        when(em.createQuery(anyString())).thenReturn(actualizacion);
        when(actualizacion.executeUpdate()).thenReturn(1);

        boolean completada = dao.completarSiPendiente(5L, 1L, "sala-9", "host", "guest");

        assertTrue(completada);
        verify(actualizacion).setParameter("salaId", "sala-9");
        verify(actualizacion).setParameter("host", "host");
        verify(actualizacion).setParameter("guest", "guest");
        verify(actualizacion).setParameter("creada", EstadoSesionVideo.CREADA);
        verify(actualizacion).setParameter("turnoId", 5L);
        verify(actualizacion).setParameter("pacienteId", 1L);
        verify(actualizacion).setParameter("pendiente", EstadoSesionVideo.PENDIENTE);
        verify(actualizacion).setParameter(eq("ahora"), any());
    }

    @Test
    void completarSiPendienteDevuelveFalseSiLaSesionYaNoEstabaPendiente() {
        Query actualizacion = mock(Query.class, Answers.RETURNS_SELF);
        when(em.createQuery(anyString())).thenReturn(actualizacion);
        when(actualizacion.executeUpdate()).thenReturn(0);

        assertFalse(dao.completarSiPendiente(5L, 1L, "sala-9", "host", "guest"));
    }

    @Test
    void cancelarSiPendienteSoloTocaLasPendientesDelTurno() {
        Query actualizacion = mock(Query.class, Answers.RETURNS_SELF);
        when(em.createQuery(anyString())).thenReturn(actualizacion);
        when(actualizacion.executeUpdate()).thenReturn(1);

        assertTrue(dao.cancelarSiPendiente(5L));

        verify(actualizacion).setParameter("cancelada", EstadoSesionVideo.CANCELADA);
        verify(actualizacion).setParameter("turnoId", 5L);
        verify(actualizacion).setParameter("pendiente", EstadoSesionVideo.PENDIENTE);
    }

    @Test
    void cancelarSiPendienteDevuelveFalseSiNoHabiaNada() {
        Query actualizacion = mock(Query.class, Answers.RETURNS_SELF);
        when(em.createQuery(anyString())).thenReturn(actualizacion);
        when(actualizacion.executeUpdate()).thenReturn(0);

        assertFalse(dao.cancelarSiPendiente(5L));
    }
}
