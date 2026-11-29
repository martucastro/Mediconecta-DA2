package ar.edu.uade.da2.mediconecta.ia.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.ia.negocio.ServicioDeIALocal;
import ar.edu.uade.da2.mediconecta.ia.negocio.SugerenciaDeEspecialidad;
import ar.edu.uade.da2.mediconecta.ia.negocio.SugerenciaDeEspecialidad.Fuente;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IAResourceTest {

    @Mock
    private ServicioDeIALocal servicio;

    @InjectMocks
    private IAResource recurso;

    @Test
    void sinCuerpoEsDatoInvalido() {
        assertThrows(DatosInvalidosException.class, () -> recurso.sugerirEspecialidad(null));
    }

    @Test
    void devuelveLosCuatroCamposDelContrato() {
        SintomasRequest pedido = new SintomasRequest();
        pedido.setSintomas("tos");
        when(servicio.sugerirEspecialidad("tos")).thenReturn(
                new SugerenciaDeEspecialidad(Especialidad.CLINICA_MEDICA,
                        true, "Consultá con clínica médica.", Fuente.RESPALDO));

        SugerenciaDTO dto = recurso.sugerirEspecialidad(pedido);

        assertEquals(Especialidad.CLINICA_MEDICA, dto.getEspecialidad());
        assertTrue(dto.isUrgente());
        assertEquals("Consultá con clínica médica.", dto.getExplicacion());
        assertEquals(Fuente.RESPALDO, dto.getFuente());
    }
}
