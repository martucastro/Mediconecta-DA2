package ar.edu.uade.da2.mediconecta.historiaclinica.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.ProblemDetails;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Antecedente;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Diagnostico;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.HistoriaClinica;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Receta;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.TipoEntrada;
import ar.edu.uade.da2.mediconecta.historiaclinica.negocio.NuevaEntradaDTO;
import ar.edu.uade.da2.mediconecta.historiaclinica.negocio.RegistrarConsultaDTO;
import ar.edu.uade.da2.mediconecta.historiaclinica.negocio.ServicioDeHistoriaClinicaLocal;
import jakarta.ejb.EJBAccessException;
import jakarta.ws.rs.core.Response;

@ExtendWith(MockitoExtension.class)
class HistoriaClinicaResourceTest {

    @Mock
    private ServicioDeHistoriaClinicaLocal servicio;

    @InjectMocks
    private HistoriaClinicaResource recurso;

    @Test
    void sinHistoriaEs404ComoProblemDetails() {
        // SCRUM-132: antes salia como texto plano. SCRUM-137: ahora es RFC 9457.
        when(servicio.obtenerHistoriaDePaciente(3L)).thenReturn(null);

        Response respuesta = recurso.obtener(3L);

        assertEquals(404, respuesta.getStatus());
        assertEquals(ProblemDetails.CONTENT_TYPE, respuesta.getMediaType().toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) respuesta.getEntity();
        assertEquals("Not Found", cuerpo.get("title"));
        assertEquals(404, cuerpo.get("status"));
        assertEquals("El paciente no tiene una historia clínica abierta.", cuerpo.get("detail"));
        assertEquals("El paciente no tiene una historia clínica abierta.", cuerpo.get("error"));
    }

    @Test
    void crearRespondeCreatedConLaHistoriaNueva() {
        when(servicio.crearHistoria(3L)).thenReturn(historia(3L));

        Response respuesta = recurso.crear(3L);

        assertEquals(201, respuesta.getStatus());
        HistoriaClinicaDTO cuerpo = (HistoriaClinicaDTO) respuesta.getEntity();
        assertEquals(3L, cuerpo.pacienteId());
        assertEquals(List.of(), cuerpo.entradas());
    }

    @Test
    void obtenerRespondeOkConLaHistoriaYSusEntradas() {
        HistoriaClinica historia = historia(3L);
        historia.agregarEntrada(new Diagnostico(historia, 2L, "J06.9", "Faringitis"));
        when(servicio.obtenerHistoriaDePaciente(3L)).thenReturn(historia);

        Response respuesta = recurso.obtener(3L);

        assertEquals(200, respuesta.getStatus());
        HistoriaClinicaDTO cuerpo = (HistoriaClinicaDTO) respuesta.getEntity();
        assertEquals(1, cuerpo.entradas().size());
        assertEquals("J06.9", cuerpo.entradas().get(0).codigoCIE10());
    }

    @Test
    void sinHistoriaLaInstanciaDelProblemaEsLaRutaPedida() throws Exception {
        when(servicio.obtenerHistoriaDePaciente(3L)).thenReturn(null);
        jakarta.ws.rs.core.UriInfo uriInfo = mock(jakarta.ws.rs.core.UriInfo.class);
        when(uriInfo.getPath()).thenReturn("historias/paciente/3");
        var campo = HistoriaClinicaResource.class.getDeclaredField("uriInfo");
        campo.setAccessible(true);
        campo.set(recurso, uriInfo);

        @SuppressWarnings("unchecked")
        Map<String, Object> cuerpo = (Map<String, Object>) recurso.obtener(3L).getEntity();

        assertEquals("/historias/paciente/3", cuerpo.get("instance"));
    }

    @Test
    void agregarEntradaRespondeCreatedConLaEntradaDelTipoPedido() {
        NuevaEntradaDTO datos = new NuevaEntradaDTO();
        datos.setTipo(TipoEntrada.RECETA);
        when(servicio.agregarEntrada(3L, datos))
                .thenReturn(new Receta(historia(3L), 2L, "Amoxicilina", "500 mg", 7));

        Response respuesta = recurso.agregarEntrada(3L, datos);

        assertEquals(201, respuesta.getStatus());
        EntradaClinicaDTO cuerpo = (EntradaClinicaDTO) respuesta.getEntity();
        assertEquals(TipoEntrada.RECETA, cuerpo.tipo());
        assertEquals("Amoxicilina", cuerpo.medicamento());
        assertEquals(7, cuerpo.diasTratamiento());
    }

    @Test
    void registrarConsultaRespondeCreatedConLaHistoriaActualizada() {
        RegistrarConsultaDTO datos = new RegistrarConsultaDTO();
        HistoriaClinica historia = historia(3L);
        historia.agregarEntrada(new Diagnostico(historia, 2L, "E11", "Diabetes"));
        historia.agregarEntrada(new Receta(historia, 2L, "Metformina", "850 mg", 30));
        when(servicio.registrarConsulta(3L, datos)).thenReturn(historia);

        Response respuesta = recurso.registrarConsulta(3L, datos);

        assertEquals(201, respuesta.getStatus());
        HistoriaClinicaDTO cuerpo = (HistoriaClinicaDTO) respuesta.getEntity();
        assertEquals(List.of(TipoEntrada.DIAGNOSTICO, TipoEntrada.RECETA),
                cuerpo.entradas().stream().map(EntradaClinicaDTO::tipo).toList());
    }

    @Test
    void listarEntradasDevuelveUnaVistaPorEntrada() {
        HistoriaClinica historia = historia(3L);
        when(servicio.listarEntradas(3L)).thenReturn(List.of(
                new Antecedente(historia, 2L, "ALERGIA", "Penicilina"),
                new Diagnostico(historia, 2L, "J06.9", "Faringitis")));

        Response respuesta = recurso.listarEntradas(3L);

        assertEquals(200, respuesta.getStatus());
        @SuppressWarnings("unchecked")
        List<EntradaClinicaDTO> cuerpo = (List<EntradaClinicaDTO>) respuesta.getEntity();
        assertEquals("Penicilina", cuerpo.get(0).detalle());
        assertEquals("Faringitis", cuerpo.get(1).descripcion());
    }

    @Test
    void laNegativaDeLaFachadaPorBolaLlegaIntactaAlMapper() {
        // La regla de "cual historia" vive en ServicioDeHistoriaClinica; el recurso
        // no la atrapa, asi que AccesoDenegadoMapper responde el 403.
        EJBAccessException negado = new EJBAccessException("No podes ver la historia de otro paciente.");
        when(servicio.obtenerHistoriaDePaciente(4L)).thenThrow(negado);
        when(servicio.listarEntradas(4L)).thenThrow(negado);

        assertSame(negado, assertThrows(EJBAccessException.class, () -> recurso.obtener(4L)));
        assertSame(negado, assertThrows(EJBAccessException.class, () -> recurso.listarEntradas(4L)));
    }

    private static HistoriaClinica historia(Long pacienteId) {
        HistoriaClinica historia = new HistoriaClinica(pacienteId);
        historia.setId(10L);
        return historia;
    }

    @Test
    void elProxyDeCdiTieneUnConstructorSinArgumentosNoPrivado() throws Exception {
        // Sin el, el contenedor no puede armar el proxy y el despliegue falla.
        var constructor = HistoriaClinicaResource.class.getDeclaredConstructor();
        assertFalse(java.lang.reflect.Modifier.isPrivate(constructor.getModifiers()));
        assertNotNull(new HistoriaClinicaResource());
    }
}
