package ar.edu.uade.da2.mediconecta.telemedicina.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.telemedicina.datos.EstadoSesionVideo;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.EnlaceDeSesion;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.ServicioDeTelemedicinaLocal;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.SesionCreada;
import ar.edu.uade.da2.mediconecta.ProblemDetails;
import jakarta.ws.rs.core.Response;

import java.util.Map;

/** SCRUM-146: una sala que todavia no existe responde 202, no 201 ni 200. */
class TelemedicinaResourceTest {

    private ServicioDeTelemedicinaLocal servicio;
    private TelemedicinaResource recurso;

    @BeforeEach
    void preparar() {
        servicio = mock(ServicioDeTelemedicinaLocal.class);
        recurso = new TelemedicinaResource(servicio);
    }

    @Test
    void unaSalaPendienteResponde202SinEnlace() {
        when(servicio.crearSesion(7L)).thenReturn(new SesionCreada(
                new EnlaceDeSesion(7L, "PACIENTE", null, EstadoSesionVideo.PENDIENTE), true));

        Response respuesta = recurso.crearSesion(7L);

        assertEquals(202, respuesta.getStatus());
        EnlaceSesionDTO cuerpo = (EnlaceSesionDTO) respuesta.getEntity();
        assertEquals("PENDIENTE", cuerpo.estado());
        assertNull(cuerpo.enlace());
    }

    @Test
    void unaSalaNuevaResponde201() {
        when(servicio.crearSesion(8L)).thenReturn(new SesionCreada(
                new EnlaceDeSesion(8L, "PACIENTE", "https://video/s#guest", EstadoSesionVideo.CREADA), true));

        assertEquals(201, recurso.crearSesion(8L).getStatus());
    }

    @Test
    void unaSalaQueYaExistiaResponde200() {
        when(servicio.crearSesion(9L)).thenReturn(new SesionCreada(
                new EnlaceDeSesion(9L, "PACIENTE", "https://video/s#guest", EstadoSesionVideo.CREADA), false));

        assertEquals(200, recurso.crearSesion(9L).getStatus());
    }

    @Test
    void elEnlaceDeQuienPreguntaResponde200ConSuRolYEstado() {
        when(servicio.obtenerEnlace(8L)).thenReturn(
                new EnlaceDeSesion(8L, "PROFESIONAL", "https://video/s#host", EstadoSesionVideo.CREADA));

        Response respuesta = recurso.obtenerEnlace(8L);

        assertEquals(200, respuesta.getStatus());
        EnlaceSesionDTO cuerpo = (EnlaceSesionDTO) respuesta.getEntity();
        assertEquals(new EnlaceSesionDTO(8L, "PROFESIONAL", "https://video/s#host", "CREADA"), cuerpo);
    }

    @Test
    void unTurnoSinSalaResponde404ComoProblemDetails() {
        when(servicio.obtenerEnlace(9L)).thenReturn(null);

        Response respuesta = recurso.obtenerEnlace(9L);

        assertEquals(404, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("El turno 9 no tiene sala de video.", cuerpo.get("detail"));
    }

    @Test
    void unEnlaceSinEstadoNoInventaUno() {
        assertNull(new EnlaceSesionDTO(new EnlaceDeSesion(8L, "PACIENTE", "https://video/s#guest", null)).estado());
    }

    @Test
    void elProxyDeCdiTieneUnConstructorSinArgumentosNoPrivado() throws Exception {
        // Sin el, el contenedor no puede armar el proxy y el despliegue falla.
        var constructor = TelemedicinaResource.class.getDeclaredConstructor();
        assertFalse(java.lang.reflect.Modifier.isPrivate(constructor.getModifiers()));
        assertNotNull(new TelemedicinaResource());
    }
}
