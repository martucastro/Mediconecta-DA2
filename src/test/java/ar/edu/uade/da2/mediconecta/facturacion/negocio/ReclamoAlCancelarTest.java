package ar.edu.uade.da2.mediconecta.facturacion.negocio;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.TurnoEnCancelacion;

@ExtendWith(MockitoExtension.class)
class ReclamoAlCancelarTest {

    @Mock
    private ServicioDeFacturacionLocal servicioDeFacturacion;

    @InjectMocks
    private ReclamoAlCancelar observador;

    @Test
    void cancelarUnTurnoAnulaSuReclamo() {
        Turno turno = new Turno(null, LocalDateTime.now().plusDays(1));
        turno.setId(12L);

        observador.alCancelar(new TurnoEnCancelacion(turno));

        verify(servicioDeFacturacion).anularReclamo(12L);
        verifyNoMoreInteractions(servicioDeFacturacion);
    }

    @Test
    void elConstructorDelProxyNoTieneDependencias() {
        ReclamoAlCancelar proxy = new ReclamoAlCancelar();

        assertThrows(NullPointerException.class, () -> proxy.alCancelar(new TurnoEnCancelacion(new Turno(null, LocalDateTime.now()))));
    }
}
