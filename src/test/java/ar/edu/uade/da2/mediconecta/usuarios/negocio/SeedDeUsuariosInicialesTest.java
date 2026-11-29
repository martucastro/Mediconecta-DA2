package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Especialidad;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.datos.UsuarioDAO;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** SCRUM-144: los profesionales sembrados tienen especialidades distintas. */
@ExtendWith(MockitoExtension.class)
class SeedDeUsuariosInicialesTest {

    @Mock
    private UsuarioDAO usuarioDAO;

    @InjectMocks
    private SeedDeUsuariosIniciales seed;

    @Test
    void enUnaBaseVaciaSiembraDosProfesionalesDeEspecialidadesDistintas() {
        when(usuarioDAO.listarTodos()).thenReturn(List.of());

        seed.sembrar();

        ArgumentCaptor<Usuario> guardados = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioDAO, times(4)).guardar(guardados.capture());
        Map<String, Especialidad> profesionales = guardados.getAllValues().stream()
                .filter(u -> "PROFESIONAL".equals(u.getRol()))
                .collect(Collectors.toMap(Usuario::getEmail, Usuario::getEspecialidad));
        assertEquals(Map.of("profesional@mediconecta.com", Especialidad.CLINICA_MEDICA,
                "cardiologa@mediconecta.com", Especialidad.CARDIOLOGIA), profesionales);
    }

    @Test
    void enUnaBaseCargadaSoloCompletaLaEspecialidadDelProfesionalDePrueba() {
        Usuario profesional = new Usuario("Profesional de prueba", "profesional@mediconecta.com", "PROFESIONAL", "h");
        when(usuarioDAO.listarTodos()).thenReturn(List.of(profesional));
        when(usuarioDAO.buscarPorEmail("profesional@mediconecta.com")).thenReturn(profesional);

        seed.sembrar();

        assertEquals(Especialidad.CLINICA_MEDICA, profesional.getEspecialidad());
        verify(usuarioDAO, never()).guardar(any());
    }

    @Test
    void noPisaUnaEspecialidadYaAsignada() {
        Usuario profesional = new Usuario("Profesional de prueba", "profesional@mediconecta.com", "PROFESIONAL", "h");
        profesional.setEspecialidad(Especialidad.NEUROLOGIA);
        when(usuarioDAO.buscarPorEmail("profesional@mediconecta.com")).thenReturn(profesional);

        seed.completarEspecialidadDelProfesionalDePrueba();

        assertEquals(Especialidad.NEUROLOGIA, profesional.getEspecialidad());
    }

    @Test
    void noLeAsignaEspecialidadSiEseEmailNoEsProfesional() {
        Usuario otro = new Usuario("Otro", "profesional@mediconecta.com", "PACIENTE", "h");
        when(usuarioDAO.buscarPorEmail("profesional@mediconecta.com")).thenReturn(otro);

        seed.completarEspecialidadDelProfesionalDePrueba();

        assertEquals(null, otro.getEspecialidad());
    }
}
