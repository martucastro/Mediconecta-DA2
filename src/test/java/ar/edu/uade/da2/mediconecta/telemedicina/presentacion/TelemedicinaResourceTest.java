package ar.edu.uade.da2.mediconecta.telemedicina.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.telemedicina.datos.EstadoSesionVideo;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.EnlaceDeSesion;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.ServicioDeTelemedicinaLocal;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.SesionCreada;
import jakarta.ws.rs.core.Response;

/** SCRUM-146: una sala que todavia no existe responde 202, no 201 ni 200. */
class TelemedicinaResourceTest {

    private ServicioDeTelemedicinaLocal servicio;
    private TelemedicinaResource recurso;

    @BeforeEach
    void preparar() throws Exception {
        servicio = mock(ServicioDeTelemedicinaLocal.class);
        recurso = new TelemedicinaResource();
        Field campo = TelemedicinaResource.class.getDeclaredField("servicio");
        campo.setAccessible(true);
        campo.set(recurso, servicio);
    }

    @Test
    void unaSalaPendienteResponde202SinEnlace() {
        when(servicio.crearSesion(7L)).thenReturn(new SesionCreada(
                new EnlaceDeSesion(7L, "PACIENTE", null, EstadoSesionVideo.PENDIENTE), true));

        Response respuesta = recurso.crearSesion(7L);

        assertEquals(202, respuesta.getStatus());
        EnlaceSesionDTO cuerpo = (EnlaceSesionDTO) respuesta.getEntity();
        assertEquals("PENDIENTE", cuerpo.getEstado());
        assertNull(cuerpo.getEnlace());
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
}
