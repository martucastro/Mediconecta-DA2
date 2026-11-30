package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.datos.UsuarioDAO;

/** Las consultas de la fachada, con el bean armado por su constructor de inyeccion. */
@ExtendWith(MockitoExtension.class)
class ServicioDeUsuariosConsultasTest {

    @Mock
    private UsuarioDAO usuarioDAO;

    @Test
    void obtenerUsuarioYListarUsuariosDeleganEnElDao() {
        ServicioDeUsuarios servicio = new ServicioDeUsuarios(usuarioDAO);
        Usuario ana = new Usuario("Ana", "ana@test.com", "PACIENTE", "hash");
        when(usuarioDAO.buscarPorId(1L)).thenReturn(ana);
        when(usuarioDAO.listarTodos()).thenReturn(List.of(ana));

        assertSame(ana, servicio.obtenerUsuario(1L));
        assertEquals(List.of(ana), servicio.listarUsuarios());
    }

    @Test
    void obtenerPorEmailBuscaPorEseEmail() {
        Usuario ana = new Usuario("Ana", "ana@test.com", "PACIENTE", "hash");
        when(usuarioDAO.buscarPorEmail("ana@test.com")).thenReturn(ana);

        assertSame(ana, new ServicioDeUsuarios(usuarioDAO).obtenerPorEmail("ana@test.com"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void obtenerPorEmailSinEmailNoConsultaLaBase(String email) {
        assertNull(new ServicioDeUsuarios(usuarioDAO).obtenerPorEmail(email));
        verify(usuarioDAO, never()).buscarPorEmail(anyString());
    }
}
