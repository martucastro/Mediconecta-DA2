package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.obrassociales.datos.AfiliacionDAO;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AfiliacionDePaciente;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;

/** El seed afilia al paciente de prueba una sola vez y solo si ya existe. */
@ExtendWith(MockitoExtension.class)
class SeedDeAfiliacionesTest {

    private static final String EMAIL_PACIENTE = "paciente@mediconecta.com";

    @Mock
    private AfiliacionDAO afiliacionDAO;
    @Mock
    private ServicioDeUsuariosLocal servicioDeUsuarios;

    @InjectMocks
    private SeedDeAfiliaciones seed;

    private static Usuario paciente() {
        Usuario paciente = new Usuario("Paciente de prueba", EMAIL_PACIENTE, "PACIENTE", "hash");
        paciente.setId(3L);
        return paciente;
    }

    @Test
    void afiliaAlPacienteDePruebaAlPlanMedio() {
        when(servicioDeUsuarios.obtenerPorEmail(EMAIL_PACIENTE)).thenReturn(paciente());

        seed.sembrar();

        ArgumentCaptor<AfiliacionDePaciente> guardada = ArgumentCaptor.forClass(AfiliacionDePaciente.class);
        verify(afiliacionDAO).guardar(guardada.capture());
        assertEquals(3L, guardada.getValue().getPacienteId());
        assertEquals("30333444", guardada.getValue().getDni());
        assertEquals("OS-2002", guardada.getValue().getNumeroAfiliado());
    }

    @Test
    void siElPacienteYaEstaAfiliadoNoHaceNada() {
        when(servicioDeUsuarios.obtenerPorEmail(EMAIL_PACIENTE)).thenReturn(paciente());
        when(afiliacionDAO.buscarPorPaciente(3L)).thenReturn(new AfiliacionDePaciente(3L, "30333444", "OS-2002"));

        seed.sembrar();

        verify(afiliacionDAO, never()).guardar(any());
    }

    @Test
    void sinElPacienteDePruebaNoHaceNada() {
        seed.sembrar();

        verify(afiliacionDAO, never()).buscarPorPaciente(any());
        verify(afiliacionDAO, never()).guardar(any());
    }

    @ParameterizedTest
    @ValueSource(classes = {SeedDeAfiliaciones.class, RevalidadorDeCoberturas.class})
    void losSingletonsTienenElConstructorSinArgumentosQuePideElProxy(Class<?> tipo) throws Exception {
        Constructor<?> constructor = tipo.getDeclaredConstructor();

        assertFalse(Modifier.isPrivate(constructor.getModifiers()));
        assertNotNull(constructor.newInstance());
    }
}
