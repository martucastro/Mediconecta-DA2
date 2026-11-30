package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AfiliacionDAO;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AfiliacionDePaciente;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AutorizacionDAO;
import ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;

/** La fachada armada por su constructor de inyeccion, como la arma el contenedor. */
@ExtendWith(MockitoExtension.class)
class ServicioDeObrasSocialesInyeccionTest {

    @Mock
    private SistemaDeObraSocial obraSocial;
    @Mock
    private AfiliacionDAO afiliacionDAO;
    @Mock
    private AutorizacionDAO autorizacionDAO;
    @Mock
    private ServicioDeUsuariosLocal servicioDeUsuarios;
    @Mock
    private ServicioDeTurnosLocal servicioDeTurnos;

    private ServicioDeObrasSociales servicio() {
        return new ServicioDeObrasSociales(obraSocial, afiliacionDAO, autorizacionDAO, servicioDeUsuarios,
                servicioDeTurnos);
    }

    @Test
    void validarCoberturaConsultaAlLegadoConLosDatosDeLaAfiliacion() {
        Usuario paciente = new Usuario("Paciente", "p@test.com", "PACIENTE", "hash");
        paciente.setId(3L);
        when(servicioDeUsuarios.obtenerUsuario(3L)).thenReturn(paciente);
        when(afiliacionDAO.buscarPorPaciente(3L)).thenReturn(new AfiliacionDePaciente(3L, "30333444", "OS-2002"));
        Cobertura esperada = new Cobertura(true, 70, new BigDecimal("6000.00"), null, "Cubierta al 70%");
        when(obraSocial.consultar("30333444", "OS-2002", Prestacion.CONSULTA)).thenReturn(esperada);

        assertEquals(esperada, servicio().validarCobertura(3L, Prestacion.CONSULTA));
    }

    @Test
    void cotizarSinPrestacionEsDatoInvalidoYNoLlamaAlLegado() {
        assertThrows(DatosInvalidosException.class, () -> servicio().cotizarReserva(3L, null));
        verifyNoInteractions(obraSocial, afiliacionDAO, autorizacionDAO);
    }
}
