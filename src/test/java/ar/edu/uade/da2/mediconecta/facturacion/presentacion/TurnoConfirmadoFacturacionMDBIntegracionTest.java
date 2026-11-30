package ar.edu.uade.da2.mediconecta.facturacion.presentacion;

import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.COLA_RECLAMOS;
import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.DLQ_GENERAL;
import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.TOPICO_TURNO_CONFIRMADO;
import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.inyectar;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import ar.edu.uade.da2.mediconecta.facturacion.datos.Reclamo;
import ar.edu.uade.da2.mediconecta.facturacion.datos.ReclamoDAO;
import ar.edu.uade.da2.mediconecta.facturacion.negocio.ServicioDeFacturacion;
import ar.edu.uade.da2.mediconecta.facturacion.negocio.ServicioDeFacturacionLocal;
import ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis;
import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoTestSupport;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.MapMessage;
import jakarta.jms.Message;

/**
 * TurnoConfirmadoFacturacionMDB contra un Artemis real en contenedor:
 * suscripcion durable al topico TurnoConfirmado, idempotencia ante un
 * TurnoConfirmado duplicado (un solo reclamo y un solo mensaje en la cola
 * ReclamosFacturacion) y DLQ tras agotar los intentos. Se saltea si no hay
 * Docker; lo corre maven-failsafe en "mvn verify".
 */
@Testcontainers(disabledWithoutDocker = true)
class TurnoConfirmadoFacturacionMDBIntegracionTest {

    @Container
    private static final GenericContainer<?> CONTENEDOR = BrokerArtemis.nuevoContenedor();

    private BrokerArtemis broker;
    private BrokerArtemis.Suscripcion suscripcion;
    private JMSContext contextoDelServicio;
    private final AtomicInteger entregas = new AtomicInteger();

    @BeforeEach
    void prepararBroker() throws JMSException {
        broker = BrokerArtemis.de(CONTENEDOR);
        broker.drenar(DLQ_GENERAL);
        broker.drenar(COLA_RECLAMOS);
    }

    @AfterEach
    void cerrar() throws JMSException {
        if (suscripcion != null) {
            suscripcion.close();
        }
        if (contextoDelServicio != null) {
            contextoDelServicio.close();
        }
    }

    private void suscribir(ServicioDeFacturacionLocal servicio) throws JMSException {
        TurnoConfirmadoFacturacionMDB mdb = new TurnoConfirmadoFacturacionMDB();
        inyectar(mdb, "servicio", servicio);
        suscripcion = broker.suscribirATopico(TOPICO_TURNO_CONFIRMADO,
                TurnoConfirmadoFacturacionMDB.CLIENT_ID, TurnoConfirmadoFacturacionMDB.SUBSCRIPTION_NAME,
                mensaje -> {
                    // Se cuenta al terminar, para que "entregas" implique "ya se proceso".
                    try {
                        mdb.onMessage(mensaje);
                    } finally {
                        entregas.incrementAndGet();
                    }
                });
    }

    @Test
    void unTurnoConfirmadoPublicadoEnElTopicoLlegaAlServicioDeFacturacion() throws JMSException {
        ServicioDeFacturacionLocal servicio = mock(ServicioDeFacturacionLocal.class);
        suscribir(servicio);

        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 101L, "pacienteId", 7L, "fechaHora", "2026-12-01T10:30:00");

        verify(servicio, timeout(10_000)).registrarReclamo(101L);
        assertEquals(1, entregas.get());
    }

    @Test
    void unTurnoConfirmadoDuplicadoCreaUnSoloReclamoYEncolaUnSoloMensaje() throws JMSException {
        // Servicio real, con un DAO que recuerda los reclamos (como el UNIQUE de
        // turnoId) y el JMSContext y la cola reales del broker: lo que se
        // verifica es lo que efectivamente quedo en ReclamosFacturacion.
        Turno turno = turnoConfirmadoConCobertura();
        ServicioDeTurnosLocal turnos = mock(ServicioDeTurnosLocal.class);
        when(turnos.obtenerTurno(202L)).thenReturn(turno);
        ReclamoDAO dao = mock(ReclamoDAO.class);
        Map<Long, Reclamo> porTurno = new HashMap<>();
        AtomicLong secuencia = new AtomicLong(900);
        when(dao.buscarPorTurno(anyLong())).thenAnswer(i -> porTurno.get(i.<Long>getArgument(0)));
        doAnswer(i -> {
            Reclamo r = i.getArgument(0);
            r.setId(secuencia.incrementAndGet());
            porTurno.put(r.getTurnoId(), r);
            return null;
        }).when(dao).guardar(any(Reclamo.class));
        contextoDelServicio = broker.fabrica().createContext();
        ServicioDeFacturacion servicio = new ServicioDeFacturacion();
        inyectar(servicio, "servicioDeTurnos", turnos);
        inyectar(servicio, "reclamoDAO", dao);
        inyectar(servicio, "jmsContext", contextoDelServicio);
        inyectar(servicio, "colaReclamos", contextoDelServicio.createQueue(COLA_RECLAMOS));
        suscribir(servicio);

        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 202L, "pacienteId", 8L, "fechaHora", "2026-12-01T10:30:00");
        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 202L, "pacienteId", 8L, "fechaHora", "2026-12-01T10:30:00");

        await().atMost(Duration.ofSeconds(10)).until(() -> entregas.get() == 2);
        ArgumentCaptor<Reclamo> guardado = ArgumentCaptor.forClass(Reclamo.class);
        verify(dao, times(1)).guardar(guardado.capture());
        assertEquals(202L, guardado.getValue().getTurnoId());
        assertEquals(8L, guardado.getValue().getPacienteId());
        List<Message> encolados = broker.drenar(COLA_RECLAMOS);
        assertEquals(1, encolados.size(), "dos TurnoConfirmado iguales no pueden encolar dos reclamos");
        assertEquals(901L, ((MapMessage) encolados.get(0)).getLong("reclamoId"));
    }

    @Test
    void unMensajeQueFallaSiempreTerminaEnLaDLQTrasDiezIntentos() throws JMSException {
        ServicioDeFacturacionLocal servicio = mock(ServicioDeFacturacionLocal.class);
        doThrow(new IllegalStateException("base caida")).when(servicio).registrarReclamo(303L);
        suscribir(servicio);

        broker.publicarEnTopico(TOPICO_TURNO_CONFIRMADO,
                "turnoId", 303L, "pacienteId", 9L, "fechaHora", "2026-12-01T10:30:00");

        await().atMost(Duration.ofSeconds(30)).until(() -> entregas.get() >= 10);
        List<Message> muertos = broker.drenar(DLQ_GENERAL);
        assertEquals(1, muertos.size(), "el mensaje agotado tiene que quedar en la DLQ");
        assertEquals(303L, ((MapMessage) muertos.get(0)).getLong("turnoId"));
        // max-delivery-attempts=10: ni un intento mas.
        assertEquals(10, entregas.get());
        verify(servicio, times(10)).registrarReclamo(303L);
        assertTrue(broker.drenar(COLA_RECLAMOS).isEmpty());
    }

    private static Turno turnoConfirmadoConCobertura() {
        Usuario paciente = new Usuario();
        paciente.setId(8L);
        Turno turno = new Turno();
        turno.setId(202L);
        turno.setPaciente(paciente);
        turno.setCoberturaAutorizada(true);
        turno.setNumeroAutorizacion("AUT-202");
        turno.setCoberturaPorcentaje(new BigDecimal("70"));
        TurnoTestSupport.forzarEstado(turno, EstadoTurno.CONFIRMADO);
        return turno;
    }
}
