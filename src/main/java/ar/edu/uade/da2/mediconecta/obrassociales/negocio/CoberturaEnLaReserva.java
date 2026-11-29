package ar.edu.uade.da2.mediconecta.obrassociales.negocio;

import java.math.BigDecimal;

import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.negocio.PuntosDeExtension;
import ar.edu.uade.da2.mediconecta.turnos.negocio.TurnoEnReserva;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.transaction.Transactional.TxType;

/**
 * Paso 4 del caso de uso: antes de retener el turno, consulta la cobertura del
 * paciente y deja en el turno lo que corresponde pagar.
 *
 * Observa TurnoEnReserva, así que ServicioDeTurnos no conoce a este componente.
 * Corre en la transacción de la reserva. Si la obra social no responde la
 * reserva no se revierte (SCRUM-146): cotizarReserva devuelve una cobertura
 * pendiente de validación con el copago provisorio igual al arancel, y acá se
 * deja marcada en el turno para que RevalidadorDeCoberturas la complete cuando
 * el legado vuelva. Ver docs/adr/0012-fallbacks-ante-sistemas-externos-caidos.md.
 */
@ApplicationScoped
public class CoberturaEnLaReserva {

    private final ServicioDeObrasSocialesLocal obrasSociales;

    @Inject
    public CoberturaEnLaReserva(ServicioDeObrasSocialesLocal obrasSociales) {
        this.obrasSociales = obrasSociales;
    }

    // El proxy del alcance de aplicacion necesita un constructor sin argumentos. Es
    // publico porque las pruebas de turnos lo usan e inyectan por reflexion.
    public CoberturaEnLaReserva() {
        this(null);
    }

    @Transactional(TxType.MANDATORY)
    public void alReservar(@Observes @Priority(PuntosDeExtension.COBERTURA) TurnoEnReserva evento) {
        Turno turno = evento.getTurno();
        Cobertura cobertura = obrasSociales.cotizarReserva(
                turno.getPaciente().getId(), prestacionDe(turno));

        turno.setCoberturaAutorizada(cobertura.autorizada());
        turno.setCoberturaPorcentaje(BigDecimal.valueOf(cobertura.porcentaje()));
        turno.setCopago(cobertura.copago());
        turno.setNumeroAutorizacion(cobertura.numeroAutorizacion());
        turno.setCoberturaPendiente(cobertura.pendienteDeValidacion());
    }

    static Prestacion prestacionDe(Turno turno) {
        return turno.getModalidad() == ModalidadTurno.TELEMEDICINA
                ? Prestacion.TELECONSULTA : Prestacion.CONSULTA;
    }
}
