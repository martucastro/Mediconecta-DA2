package ar.edu.uade.da2.mediconecta.notificaciones.presentacion;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ar.edu.uade.da2.mediconecta.facturacion.presentacion.TurnoConfirmadoFacturacionMDB;
import ar.edu.uade.da2.mediconecta.notificaciones.datos.Notificacion;
import ar.edu.uade.da2.mediconecta.notificaciones.negocio.ServicioDeNotificacionesLocal;

import java.util.HashMap;
import java.util.Map;

import jakarta.ejb.ActivationConfigProperty;
import jakarta.ejb.MessageDriven;
import jakarta.jms.MapMessage;
import jakarta.persistence.Column;
import jakarta.jms.MessageFormatException;
import jakarta.jms.TextMessage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Prueba la traduccion del mensaje JMS y la politica de reintentos, sin
 * levantar WildFly ni Artemis: el MapMessage y el servicio son dobles.
 */
@ExtendWith(MockitoExtension.class)
class NotificacionMDBTest {

    @Mock
    private ServicioDeNotificacionesLocal servicio;

    @InjectMocks
    private NotificacionMDB mdb;

    private MapMessage mensajeCompleto() throws Exception {
        MapMessage mapa = mock(MapMessage.class);
        when(mapa.itemExists("turnoId")).thenReturn(true);
        when(mapa.itemExists("pacienteId")).thenReturn(true);
        when(mapa.itemExists("fechaHora")).thenReturn(true);
        when(mapa.getLong("turnoId")).thenReturn(7L);
        when(mapa.getLong("pacienteId")).thenReturn(3L);
        when(mapa.getString("fechaHora")).thenReturn("2026-10-20T10:00");
        return mapa;
    }

    @Test
    void traduceElMensajeYDelegaEnElServicio() throws Exception {
        mdb.onMessage(mensajeCompleto());

        verify(servicio).notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00");
    }

    @Test
    void unMensajeDuplicadoSeEntregaAlServicioSinErrorYSinReintento() throws Exception {
        // El servicio es el que descarta el duplicado (no hace nada la segunda
        // vez); el consumidor no tiene que fallar, o Artemis reintentaria.
        MapMessage mapa = mensajeCompleto();

        assertDoesNotThrow(() -> {
            mdb.onMessage(mapa);
            mdb.onMessage(mapa);
        });

        verify(servicio, times(2)).notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00");
    }

    @Test
    void laSuscripcionEsDurableConIdentificadoresPropios() {
        Map<String, String> config = configuracionDe(NotificacionMDB.class);

        assertEquals("Durable", config.get("subscriptionDurability"));
        assertEquals("mediconecta-notificaciones", config.get("clientId"));
        assertEquals("turno-confirmado-notificaciones", config.get("subscriptionName"));
    }

    @Test
    void notificacionesYFacturacionNoCompartenSuscripcion() {
        Map<String, String> notificaciones = configuracionDe(NotificacionMDB.class);
        Map<String, String> facturacion = configuracionDe(TurnoConfirmadoFacturacionMDB.class);

        assertEquals("Durable", facturacion.get("subscriptionDurability"));
        assertNotEquals(notificaciones.get("clientId"), facturacion.get("clientId"));
        assertNotEquals(notificaciones.get("subscriptionName"), facturacion.get("subscriptionName"));
    }

    @Test
    void laNotificacionTieneUnicoPorTurno() throws Exception {
        Column columna = Notificacion.class.getDeclaredField("turnoId").getAnnotation(Column.class);

        assertTrue(columna != null && columna.unique(), "notificaciones.turnoid tiene que ser UNIQUE");
    }

    private static Map<String, String> configuracionDe(Class<?> mdb) {
        Map<String, String> config = new HashMap<>();
        for (ActivationConfigProperty p : mdb.getAnnotation(MessageDriven.class).activationConfig()) {
            config.put(p.propertyName(), p.propertyValue());
        }
        return config;
    }

    @Test
    void descartaUnMensajeQueNoEsMapMessage() {
        mdb.onMessage(mock(TextMessage.class));

        verifyNoInteractions(servicio);
    }

    @Test
    void descartaUnMensajeSinFechaHora() throws Exception {
        MapMessage mapa = mock(MapMessage.class);
        when(mapa.itemExists("turnoId")).thenReturn(true);
        when(mapa.itemExists("pacienteId")).thenReturn(true);
        when(mapa.itemExists("fechaHora")).thenReturn(false);

        mdb.onMessage(mapa);

        verifyNoInteractions(servicio);
    }

    @Test
    void descartaUnMensajeSinTurnoId() throws Exception {
        MapMessage mapa = mock(MapMessage.class);
        when(mapa.itemExists("turnoId")).thenReturn(false);

        mdb.onMessage(mapa);

        verifyNoInteractions(servicio);
    }

    @Test
    void descartaUnMensajeCuyoTurnoIdNoSePuedeLeer() throws Exception {
        MapMessage mapa = mock(MapMessage.class);
        when(mapa.itemExists("turnoId")).thenReturn(true);
        when(mapa.itemExists("pacienteId")).thenReturn(true);
        when(mapa.itemExists("fechaHora")).thenReturn(true);
        when(mapa.getLong("turnoId")).thenThrow(new MessageFormatException("no es un numero"));

        mdb.onMessage(mapa);

        verifyNoInteractions(servicio);
    }

    @Test
    void siElServicioFallaLaExcepcionSubeParaQueArtemisReintente() throws Exception {
        MapMessage mapa = mensajeCompleto();
        doThrow(new IllegalStateException("la base no responde"))
                .when(servicio).notificarTurnoConfirmado(7L, 3L, "2026-10-20T10:00");

        assertThrows(IllegalStateException.class, () -> mdb.onMessage(mapa));
    }

    // Sin el constructor publico sin argumentos WildFly no despliega el MDB (WFLYEJB0127).
    @Test
    void tieneElConstructorPublicoSinArgumentosQuePideElContenedor() {
        assertDoesNotThrow(() -> NotificacionMDB.class.getConstructor().newInstance());
    }
}
