package ar.edu.uade.da2.mediconecta.notificaciones.presentacion;

import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.DLQ_GENERAL;
import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.TOPICO_TURNO_CONFIRMADO;
import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.inyectar;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis;
import ar.edu.uade.da2.mediconecta.notificaciones.datos.Notificacion;
import ar.edu.uade.da2.mediconecta.notificaciones.datos.NotificacionDAO;
import ar.edu.uade.da2.mediconecta.notificaciones.negocio.ServicioDeNotificaciones;
import ar.edu.uade.da2.mediconecta.notificaciones.negocio.ServicioDeNotificacionesLocal;
import jakarta.jms.JMSException;
import jakarta.jms.MapMessage;
import jakarta.jms.Message;

/**
 * NotificacionMDB contra un Artemis real en contenedor: entrega por el topico
 * TurnoConfirmado, idempotencia ante un mensaje duplicado y destino final (DLQ)
 * de un mensaje que falla siempre. Se saltea si no hay Docker; lo corre
 * maven-failsafe en "mvn verify".
 */
@Testcontainers(disabledWithoutDocker = true)
class NotificacionMDBIntegracionTest {

    @Container
    private static final GenericContainer<?> CONTENEDOR = BrokerArtemis.nuevoContenedor();

    private static final String FECHA = "2026-12-01T10:30:00";

    private BrokerArtemis broker;
    private BrokerArtemis.Suscripcion suscripcion;
    private final AtomicInteger entregas = new AtomicInteger();

    @BeforeEach
    void prepararBroker() throws JMSException {
        broker = BrokerArtemis.de(CONTENEDOR);
        broker.drenar(DLQ_GENERAL);
    }

    @AfterEach
    void cerrar() throws JMSException {
        if (suscripcion != null) {
            suscripcion.close();
        }
    }

    private void suscribir(ServicioDeNotificacionesLocal servicio) throws JMSException {
        NotificacionMDB mdb = new NotificacionMDB();
        inyectar(mdb, "servicio", servicio);
        suscripcion = broker.suscribirATopico(TOPICO_TURNO_CONFIRMADO, NotificacionMDB.CLIENT_ID,
                NotificacionMDB.SUBSCRIPTION_NAME, mensaje -> {
                    // Se cuenta al terminar, para que "entregas" implique "ya se proceso".
                    try {
                        mdb.onMessage(mensaje);
                    } finally {
                        entregas.incrementAndGet();
                    }
                });
    }

    @Test
    void unTurnoConfirmadoPublicadoEnElTopicoLlegaAlServicioConSusDatos() throws JMSException {
        ServicioDeNotificacionesLocal servicio = mock(ServicioDeNotificacionesLocal.class);
        suscribir(servicio);

        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 101L, "pacienteId", 7L, "fechaHora", FECHA);

        verify(servicio, timeout(10_000)).notificarTurnoConfirmado(101L, 7L, FECHA);
        assertEquals(1, entregas.get());
    }

    @Test
    void unMensajeDuplicadoSeEntregaDosVecesPeroSoloGeneraUnaNotificacion() throws JMSException {
        // Servicio real con un DAO que recuerda lo guardado: la idempotencia que
        // se prueba es la de ServicioDeNotificaciones, no la de un doble.
        NotificacionDAO dao = mock(NotificacionDAO.class);
        Set<Long> notificados = new HashSet<>();
        when(dao.existePorTurno(anyLong())).thenAnswer(i -> notificados.contains(i.<Long>getArgument(0)));
        org.mockito.Mockito.doAnswer(i -> notificados.add(i.<Notificacion>getArgument(0).getTurnoId()))
                .when(dao).guardar(any(Notificacion.class));
        ServicioDeNotificaciones servicio = new ServicioDeNotificaciones();
        inyectar(servicio, "notificacionDAO", dao);
        suscribir(servicio);

        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 202L, "pacienteId", 8L, "fechaHora", FECHA);
        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 202L, "pacienteId", 8L, "fechaHora", FECHA);

        await().atMost(Duration.ofSeconds(10)).until(() -> entregas.get() == 2);
        ArgumentCaptor<Notificacion> guardada = ArgumentCaptor.forClass(Notificacion.class);
        verify(dao, times(1)).guardar(guardada.capture());
        assertEquals(202L, guardada.getValue().getTurnoId());
        assertEquals(8L, guardada.getValue().getPacienteId());
        assertTrue(guardada.getValue().getMensaje().contains("01/12/2026 a las 10:30"),
                guardada.getValue().getMensaje());
    }

    @Test
    void unMensajeQueNoEsMapMessageSeDescartaSinReintentosNiDLQ() throws JMSException {
        ServicioDeNotificacionesLocal servicio = mock(ServicioDeNotificacionesLocal.class);
        suscribir(servicio);

        broker.publicarTextoEnTopico(TOPICO_TURNO_CONFIRMADO, "no soy un MapMessage");
        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 303L, "pacienteId", 9L, "fechaHora", FECHA);

        await().atMost(Duration.ofSeconds(10)).until(() -> entregas.get() == 2);
        verify(servicio).notificarTurnoConfirmado(303L, 9L, FECHA);
        // Dos mensajes, dos entregas: el malformado se confirmo en el primer intento.
        verifyNoMoreInteractions(servicio);
    }

    @Test
    void unMensajeQueFallaSiempreTerminaEnLaDLQTrasDiezIntentos() throws JMSException {
        ServicioDeNotificacionesLocal servicio = mock(ServicioDeNotificacionesLocal.class);
        doThrow(new IllegalStateException("base caida")).when(servicio)
                .notificarTurnoConfirmado(404L, 5L, FECHA);
        suscribir(servicio);

        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 404L, "pacienteId", 5L, "fechaHora", FECHA);

        await().atMost(Duration.ofSeconds(30)).until(() -> entregas.get() >= 10);
        List<Message> muertos = broker.drenar(DLQ_GENERAL);
        assertEquals(1, muertos.size(), "el mensaje agotado tiene que quedar en la DLQ");
        assertEquals(404L, ((MapMessage) muertos.get(0)).getLong("turnoId"));
        // max-delivery-attempts=10: ni un intento mas.
        assertEquals(10, entregas.get());
        verify(servicio, times(10)).notificarTurnoConfirmado(404L, 5L, FECHA);
    }
}
