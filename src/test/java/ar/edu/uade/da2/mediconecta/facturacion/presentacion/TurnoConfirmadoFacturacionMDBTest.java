package ar.edu.uade.da2.mediconecta.facturacion.presentacion;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.facturacion.negocio.ServicioDeFacturacionLocal;

import java.util.HashMap;
import java.util.Map;

import jakarta.ejb.ActivationConfigProperty;
import jakarta.ejb.MessageDriven;
import jakarta.jms.JMSException;
import jakarta.jms.MapMessage;
import jakarta.jms.TextMessage;

/**
 * Parseo de TurnoConfirmadoFacturacionMDB, segundo suscriptor del topico
 * TurnoConfirmado (NotificacionMDB es el primero). Mismo criterio que
 * ReclamoMDBTest: no hace falta contenedor para probar el parseo.
 */
@ExtendWith(MockitoExtension.class)
class TurnoConfirmadoFacturacionMDBTest {

    @Mock
    private ServicioDeFacturacionLocal servicio;

    @InjectMocks
    private TurnoConfirmadoFacturacionMDB mdb;

    @Test
    void unMensajeBienFormadoDelegaElTurnoId() throws JMSException {
        MapMessage mensaje = mock(MapMessage.class);
        when(mensaje.getLong("turnoId")).thenReturn(50L);

        mdb.onMessage(mensaje);

        verify(servicio).registrarReclamo(50L);
    }

    @Test
    void unMensajeDuplicadoSeDelegaSinErrorEnCadaEntrega() throws JMSException {
        // La idempotencia es del servicio (Reclamo.turnoId UNIQUE); el consumidor
        // no tiene que fallar ante una reentrega, o Artemis reintentaria.
        MapMessage mensaje = mock(MapMessage.class);
        when(mensaje.getLong("turnoId")).thenReturn(50L);

        assertDoesNotThrow(() -> {
            mdb.onMessage(mensaje);
            mdb.onMessage(mensaje);
        });

        verify(servicio, times(2)).registrarReclamo(50L);
    }

    @Test
    void laSuscripcionEsDurableConIdentificadoresPropios() {
        Map<String, String> config = new HashMap<>();
        for (ActivationConfigProperty p : TurnoConfirmadoFacturacionMDB.class
                .getAnnotation(MessageDriven.class).activationConfig()) {
            config.put(p.propertyName(), p.propertyValue());
        }

        assertEquals("Durable", config.get("subscriptionDurability"));
        assertEquals("mediconecta-facturacion", config.get("clientId"));
        assertEquals("turno-confirmado-facturacion", config.get("subscriptionName"));
    }

    @Test
    void unMensajeQueNoEsMapMessageSeDescartaSinExcepcionNiLlamarAlServicio() {
        TextMessage mensaje = mock(TextMessage.class);

        assertDoesNotThrow(() -> mdb.onMessage(mensaje));

        verify(servicio, never()).registrarReclamo(anyLong());
    }

    @Test
    void unMensajeAlQueFallaLaLecturaSeDescartaSinExcepcion() throws JMSException {
        MapMessage mensaje = mock(MapMessage.class);
        when(mensaje.getLong("turnoId")).thenThrow(new JMSException("campo ausente"));

        assertDoesNotThrow(() -> mdb.onMessage(mensaje));

        verify(servicio, never()).registrarReclamo(anyLong());
    }

    @Test
    void unMapMessageSinTurnoIdSeDescartaSinExcepcion() throws JMSException {
        // Un MapMessage real sin la clave tira NumberFormatException en getLong.
        MapMessage mensaje = mock(MapMessage.class);
        when(mensaje.getLong("turnoId")).thenThrow(new NumberFormatException("null"));

        assertDoesNotThrow(() -> mdb.onMessage(mensaje));

        verify(servicio, never()).registrarReclamo(anyLong());
    }

    // Sin el constructor publico sin argumentos WildFly no despliega el MDB (WFLYEJB0127).
    @Test
    void tieneElConstructorPublicoSinArgumentosQuePideElContenedor() {
        assertDoesNotThrow(() -> TurnoConfirmadoFacturacionMDB.class.getConstructor().newInstance());
    }
}
