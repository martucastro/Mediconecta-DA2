package ar.edu.uade.da2.mediconecta.obrassociales.negocio.soap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.Closeable;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import javax.xml.namespace.QName;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import ar.edu.uade.da2.mediconecta.obrassociales.negocio.Cobertura;
import ar.edu.uade.da2.mediconecta.obrassociales.negocio.Prestacion;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.soap.SOAPBinding;

/**
 * nuevoPuerto arma el proxy JAX-WS con la URL y los timeouts de las propiedades
 * de sistema. Service.create se reemplaza con un mock estatico, asi que no
 * hace falta un runtime de JAX-WS ni red.
 */
class SistemaDeObraSocialSoapPuertoTest {

    private static final String URL = "http://legado.test/obrasocial";

    @AfterEach
    void limpiarPropiedades() {
        System.clearProperty(SistemaDeObraSocialSoap.PROPIEDAD_TIMEOUT_CONEXION);
        System.clearProperty(SistemaDeObraSocialSoap.PROPIEDAD_TIMEOUT_RESPUESTA);
    }

    @Test
    void elPuertoApuntaALaUrlConLosTimeoutsPorDefecto() {
        Map<String, Object> contexto = new HashMap<>();
        try (MockedStatic<Service> fabrica = mockStatic(Service.class)) {
            Service servicio = servicioQueDevuelve(fabrica, contexto);

            new SistemaDeObraSocialSoap().nuevoPuerto(URL);

            verify(servicio).addPort(any(QName.class), eq(SOAPBinding.SOAP11HTTP_BINDING), anyString());
        }
        assertEquals(URL, contexto.get(BindingProvider.ENDPOINT_ADDRESS_PROPERTY));
        assertEquals(2000, contexto.get("jakarta.xml.ws.client.connectionTimeout"));
        assertEquals(2000, contexto.get("javax.xml.ws.client.connectionTimeout"));
        assertEquals(5000, contexto.get("jakarta.xml.ws.client.receiveTimeout"));
        assertEquals(5000, contexto.get("javax.xml.ws.client.receiveTimeout"));
    }

    @Test
    void losTimeoutsSalenDeLasPropiedadesYUnValorInvalidoUsaElPorDefecto() {
        System.setProperty(SistemaDeObraSocialSoap.PROPIEDAD_TIMEOUT_CONEXION, " 750 ");
        System.setProperty(SistemaDeObraSocialSoap.PROPIEDAD_TIMEOUT_RESPUESTA, "mucho");
        Map<String, Object> contexto = new HashMap<>();
        try (MockedStatic<Service> fabrica = mockStatic(Service.class)) {
            servicioQueDevuelve(fabrica, contexto);

            new SistemaDeObraSocialSoap().nuevoPuerto(URL);
        }
        assertEquals(750, contexto.get("jakarta.xml.ws.client.connectionTimeout"));
        assertEquals(5000, contexto.get("jakarta.xml.ws.client.receiveTimeout"));
    }

    @Test
    void elServiceSeCreaUnaSolaVezYCadaLlamadaPideUnPuertoNuevo() {
        System.setProperty(SistemaDeObraSocialSoap.PROPIEDAD_TIMEOUT_CONEXION, "  ");
        try (MockedStatic<Service> fabrica = mockStatic(Service.class)) {
            Service servicio = servicioQueDevuelve(fabrica, new HashMap<>());
            SistemaDeObraSocialSoap sistema = new SistemaDeObraSocialSoap();

            sistema.nuevoPuerto(URL);
            sistema.nuevoPuerto(URL);

            fabrica.verify(() -> Service.create(any(QName.class)), times(1));
            verify(servicio, times(2)).getPort(any(QName.class), eq(ObraSocialLegadoPort.class));
        }
    }

    @Test
    void siCerrarElProxyFallaLaRespuestaIgualLlega() throws IOException {
        ObraSocialLegadoPort puerto = mock(ObraSocialLegadoPort.class, withSettings().extraInterfaces(Closeable.class));
        doThrow(new IOException("ya cerrado")).when((Closeable) puerto).close();
        RespuestaCoberturaXml xml = new RespuestaCoberturaXml();
        xml.autorizado = true;
        xml.porcentajeCobertura = 70;
        xml.copago = new BigDecimal("6000.00");
        when(puerto.validarCobertura("30333444", "OS-2002", "CONSULTA")).thenReturn(xml);
        SistemaDeObraSocialSoap sistema = spy(new SistemaDeObraSocialSoap());
        doReturn(puerto).when(sistema).nuevoPuerto(anyString());

        Cobertura cobertura = sistema.consultar("30333444", "OS-2002", Prestacion.CONSULTA);

        assertEquals(new BigDecimal("6000.00"), cobertura.copago());
        verify((Closeable) puerto).close();
    }

    private static Service servicioQueDevuelve(MockedStatic<Service> fabrica, Map<String, Object> contexto) {
        Service servicio = mock(Service.class);
        ObraSocialLegadoPort puerto = mock(ObraSocialLegadoPort.class,
                withSettings().extraInterfaces(BindingProvider.class));
        when(((BindingProvider) puerto).getRequestContext()).thenReturn(contexto);
        when(servicio.getPort(any(QName.class), eq(ObraSocialLegadoPort.class))).thenReturn(puerto);
        fabrica.when(() -> Service.create(any(QName.class))).thenReturn(servicio);
        return servicio;
    }
}
