package ar.edu.uade.da2.mediconecta.facturacion.presentacion;

import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.COLA_RECLAMOS;
import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.COLA_RECLAMOS_DLQ;
import static ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis.inyectar;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import ar.edu.uade.da2.mediconecta.facturacion.datos.EstadoReclamo;
import ar.edu.uade.da2.mediconecta.facturacion.datos.Reclamo;
import ar.edu.uade.da2.mediconecta.facturacion.datos.ReclamoDAO;
import ar.edu.uade.da2.mediconecta.facturacion.negocio.CanalDeReclamos;
import ar.edu.uade.da2.mediconecta.facturacion.negocio.CanalDeReclamosNoDisponibleException;
import ar.edu.uade.da2.mediconecta.facturacion.negocio.ServicioDeFacturacion;
import ar.edu.uade.da2.mediconecta.facturacion.negocio.ServicioDeFacturacionLocal;
import ar.edu.uade.da2.mediconecta.mensajeria.BrokerArtemis;
import jakarta.jms.JMSException;
import jakarta.jms.MapMessage;
import jakarta.jms.Message;

/**
 * ReclamoMDB contra un Artemis real en contenedor: consumo de la cola
 * ReclamosFacturacion, el JMSXDeliveryCount que asigna el broker en cada
 * reentrega y el destino final (ReclamosFacturacionDLQ) de un reclamo que no se
 * puede entregar. Se saltea si no hay Docker; lo corre maven-failsafe en
 * "mvn verify".
 */
@Testcontainers(disabledWithoutDocker = true)
class ReclamoMDBIntegracionTest {

    @Container
    private static final GenericContainer<?> CONTENEDOR = BrokerArtemis.nuevoContenedor();

    private BrokerArtemis broker;
    private BrokerArtemis.Suscripcion suscripcion;
    private final AtomicInteger entregas = new AtomicInteger();

    @BeforeEach
    void prepararBroker() throws JMSException {
        broker = BrokerArtemis.de(CONTENEDOR);
        broker.drenar(COLA_RECLAMOS);
        broker.drenar(COLA_RECLAMOS_DLQ);
    }

    @AfterEach
    void cerrar() throws JMSException {
        if (suscripcion != null) {
            suscripcion.close();
        }
    }

    private void suscribir(ServicioDeFacturacionLocal servicio) throws JMSException {
        ReclamoMDB mdb = new ReclamoMDB();
        inyectar(mdb, "servicio", servicio);
        suscripcion = broker.suscribirACola(COLA_RECLAMOS, mensaje -> {
            // Se cuenta al terminar, para que "entregas" implique "ya se proceso".
            try {
                mdb.onMessage(mensaje);
            } finally {
                entregas.incrementAndGet();
            }
        });
    }

    @Test
    void unReclamoPublicadoEnLaColaLlegaAlServicioComoPrimerIntento() throws JMSException {
        ServicioDeFacturacionLocal servicio = mock(ServicioDeFacturacionLocal.class);
        suscribir(servicio);

        broker.publicarEnCola(COLA_RECLAMOS, "reclamoId", 11L);

        // JMSXDeliveryCount=1 lo pone el broker real, no el test.
        verify(servicio, timeout(10_000)).procesarReclamo(11L, 1);
        assertEquals(0, broker.drenar(COLA_RECLAMOS_DLQ).size());
    }

    @Test
    void unReclamoQueFallaSiempreSeReentregaCincoVecesYTerminaEnLaDLQDeFacturacion() throws JMSException {
        ServicioDeFacturacionLocal servicio = mock(ServicioDeFacturacionLocal.class);
        List<Integer> intentos = Collections.synchronizedList(new ArrayList<>());
        org.mockito.Mockito.doAnswer(i -> {
            intentos.add(i.<Integer>getArgument(1));
            throw new CanalDeReclamosNoDisponibleException("obra social caida");
        }).when(servicio).procesarReclamo(eq(22L), org.mockito.ArgumentMatchers.anyInt());
        suscribir(servicio);

        broker.publicarEnCola(COLA_RECLAMOS, "reclamoId", 22L);

        await().atMost(Duration.ofSeconds(30)).until(() -> entregas.get() >= 5);
        List<Message> muertos = broker.drenar(COLA_RECLAMOS_DLQ);
        assertEquals(1, muertos.size(), "el reclamo agotado tiene que quedar en la DLQ de facturacion");
        assertEquals(22L, ((MapMessage) muertos.get(0)).getLong("reclamoId"));
        // El broker cuenta 1..5 y se detiene: max-delivery-attempts=5.
        assertEquals(List.of(1, 2, 3, 4, 5), intentos);
        assertEquals(0, broker.drenar(COLA_RECLAMOS).size());
    }

    @Test
    void conElServicioRealElQuintoIntentoNoRelanzaYElReclamoQuedaEnRevisionManualSinIrALaDLQ()
            throws JMSException {
        // Servicio real: en el intento MAX_INTENTOS deja de relanzar. Este test
        // ata las dos mitades de la politica: ServicioDeFacturacion.MAX_INTENTOS
        // y max-delivery-attempts del broker. Si dejaran de coincidir, el reclamo
        // iria a la DLQ sin quedar EN_REVISION_MANUAL (o se perderia un intento).
        ReclamoDAO dao = mock(ReclamoDAO.class);
        Reclamo pendiente = new Reclamo(5L, 1L, "AUT-1", new BigDecimal("80"));
        pendiente.setId(33L);
        when(dao.buscar(33L)).thenReturn(pendiente);
        CanalDeReclamos canal = mock(CanalDeReclamos.class);
        when(canal.presentarReclamo(any(), any(), any(), any()))
                .thenThrow(new CanalDeReclamosNoDisponibleException("timeout"));
        ServicioDeFacturacion servicio = new ServicioDeFacturacion();
        inyectar(servicio, "reclamoDAO", dao);
        inyectar(servicio, "canal", canal);
        suscribir(servicio);

        broker.publicarEnCola(COLA_RECLAMOS, "reclamoId", 33L);

        await().atMost(Duration.ofSeconds(30)).until(() -> entregas.get() >= 5);
        ArgumentCaptor<Boolean> agotado = ArgumentCaptor.forClass(Boolean.class);
        verify(dao, times(5)).registrarIntentoFallido(eq(33L), anyString(), agotado.capture());
        assertEquals(List.of(false, false, false, false, true), agotado.getAllValues());
        assertTrue(broker.drenar(COLA_RECLAMOS_DLQ).isEmpty(),
                "el quinto intento se confirma: no hay nada que mandar a la DLQ");
        assertTrue(broker.drenar(COLA_RECLAMOS).isEmpty());
        verify(dao, never()).marcarEnviado(anyLong(), any(), anyString());
        verify(dao, never()).cambiarEstado(anyLong(), any(EstadoReclamo.class), any(EstadoReclamo.class),
                anyString());
        // Cada llamada al canal es un intento distinto.
        verify(canal, times(5)).presentarReclamo(5L, 1L, "AUT-1", new BigDecimal("80"));
    }

    @Test
    void unMensajeSinReclamoIdSeDescartaSinReintentosNiDLQ() throws JMSException {
        ServicioDeFacturacionLocal servicio = mock(ServicioDeFacturacionLocal.class);
        suscribir(servicio);

        broker.publicarEnCola(COLA_RECLAMOS, "otroCampo", 1L);
        broker.publicarEnCola(COLA_RECLAMOS, "reclamoId", 44L);

        verify(servicio, timeout(10_000)).procesarReclamo(44L, 1);
        await().atMost(Duration.ofSeconds(10)).until(() -> entregas.get() == 2);
        // El malformado se confirmo en la primera entrega: ni se reintento ni fue a la DLQ.
        verifyNoMoreInteractions(servicio);
        assertTrue(broker.drenar(COLA_RECLAMOS_DLQ).isEmpty());
    }

    @Test
    void elReintentoSeDetieneCuandoElServicioPorFinResponde() throws JMSException {
        // Falla dos veces y a la tercera responde: el reclamo se confirma en el
        // intento 3 y no llega a la DLQ.
        ServicioDeFacturacionLocal servicio = mock(ServicioDeFacturacionLocal.class);
        doThrow(new CanalDeReclamosNoDisponibleException("1")).doThrow(new CanalDeReclamosNoDisponibleException("2"))
                .doNothing().when(servicio).procesarReclamo(eq(55L), org.mockito.ArgumentMatchers.anyInt());
        suscribir(servicio);

        broker.publicarEnCola(COLA_RECLAMOS, "reclamoId", 55L);

        await().atMost(Duration.ofSeconds(20)).until(() -> entregas.get() == 3);
        ArgumentCaptor<Integer> intento = ArgumentCaptor.forClass(Integer.class);
        verify(servicio, times(3)).procesarReclamo(eq(55L), intento.capture());
        assertEquals(List.of(1, 2, 3), intento.getAllValues());
        assertTrue(broker.drenar(COLA_RECLAMOS_DLQ).isEmpty());
        assertTrue(broker.drenar(COLA_RECLAMOS).isEmpty());
    }
}
