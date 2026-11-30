package ar.edu.uade.da2.mediconecta.turnos.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;

class TurnoDAOIntegracionTest extends BaseDeDatosDePrueba {

    private static final LocalDate DIA = LocalDate.of(2026, 12, 7);
    private static final LocalDateTime DIA_9 = DIA.atTime(9, 0);

    private TurnoDAO dao;
    private Usuario profesional;
    private Usuario otroProfesional;
    private Usuario paciente;
    private Usuario otroPaciente;

    @BeforeEach
    void preparar() {
        dao = nuevoDao(TurnoDAO.class);
        profesional = usuario("Dra. Paz", "paz@mail.com", "PROFESIONAL");
        otroProfesional = usuario("Dr. Ruiz", "ruiz@mail.com", "PROFESIONAL");
        paciente = usuario("Ana", "ana@mail.com", "PACIENTE");
        otroPaciente = usuario("Beto", "beto@mail.com", "PACIENTE");
    }

    @Test
    void guardarPersisteTodasLasColumnasYLosEnumsComoTexto() {
        Turno turno = new Turno(profesional, DIA_9, ModalidadTurno.TELEMEDICINA, null);
        turno.setPaciente(paciente);
        turno.reservar();
        turno.setInicioHold(DIA_9.minusDays(1));
        turno.setCoberturaAutorizada(true);
        turno.setCoberturaPorcentaje(new BigDecimal("40.00"));
        turno.setCopago(new BigDecimal("1234.50"));
        turno.setNumeroAutorizacion("AUT-77");
        turno.setCoberturaPendiente(true);
        dao.guardar(turno);
        confirmar();

        Turno leido = enOtraSesion(otra -> otra.find(Turno.class, turno.getId()));
        assertEquals(profesional.getId(), leido.getProfesional().getId());
        assertEquals("Ana", leido.getPaciente().getNombre());
        assertEquals(DIA_9, leido.getFechaHora());
        assertEquals(EstadoTurno.EN_HOLD, leido.getEstado());
        assertEquals(DIA_9.minusDays(1), leido.getInicioHold());
        assertEquals(ModalidadTurno.TELEMEDICINA, leido.getModalidad());
        assertNull(leido.getConsultorio());
        assertEquals(Boolean.TRUE, leido.getCoberturaAutorizada());
        assertEquals(new BigDecimal("40.00"), leido.getCoberturaPorcentaje());
        assertEquals(new BigDecimal("1234.50"), leido.getCopago());
        assertEquals("AUT-77", leido.getNumeroAutorizacion());
        assertTrue(leido.isCoberturaPendiente());
        assertEquals("EN_HOLD", valorEnLaBase("SELECT estado FROM turnos WHERE id = ?1", turno.getId()));
        assertEquals("TELEMEDICINA",
                valorEnLaBase("SELECT modalidad FROM turnos WHERE id = ?1", turno.getId()));
    }

    @Test
    void unTurnoNuevoQuedaPresencialDisponibleYSinCobertura() {
        Turno turno = new Turno(profesional, DIA_9);
        dao.guardar(turno);
        confirmar();

        Turno leido = enOtraSesion(otra -> otra.find(Turno.class, turno.getId()));
        assertEquals(ModalidadTurno.PRESENCIAL, leido.getModalidad());
        assertEquals(EstadoTurno.DISPONIBLE, leido.getEstado());
        assertNull(leido.getPaciente());
        assertNull(leido.getInicioHold());
        assertNull(leido.getCoberturaAutorizada());
        assertNull(leido.getCoberturaPorcentaje());
        assertNull(leido.getCopago());
        assertNull(leido.getNumeroAutorizacion());
        assertFalse(leido.isCoberturaPendiente());
    }

    @Test
    void actualizarGuardaLosCambiosDeUnTurnoDesacoplado() {
        Turno turno = turno(profesional, DIA_9);
        confirmar();
        turno.setConsultorio("Consultorio 3");
        turno.setFechaHora(DIA_9.plusHours(1));

        Turno resultado = dao.actualizar(turno);
        confirmar();

        assertEquals("Consultorio 3", resultado.getConsultorio());
        Turno leido = enOtraSesion(otra -> otra.find(Turno.class, turno.getId()));
        assertEquals("Consultorio 3", leido.getConsultorio());
        assertEquals(DIA_9.plusHours(1), leido.getFechaHora());
    }

    @Test
    void buscarPorIdDevuelveElTurnoONullSiNoExiste() {
        Turno turno = turno(profesional, DIA_9);
        confirmar();

        assertEquals(DIA_9, dao.buscarPorId(turno.getId()).getFechaHora());
        assertNull(dao.buscarPorId(999L));
    }

    @Test
    void buscarParaActualizarTomaUnLockDeEscrituraHastaElFinDeLaTransaccion() {
        Long id = turno(profesional, DIA_9).getId();
        confirmar();

        assertEquals(id, dao.buscarParaActualizar(id).getId());

        EntityManager otra = nuevaSesion();
        try {
            otra.getTransaction().begin();
            assertThrows(PersistenceException.class, () -> otra
                    .createNativeQuery("SELECT id FROM turnos WHERE id = ?1 FOR UPDATE NOWAIT")
                    .setParameter(1, id)
                    .getSingleResult());
        } finally {
            otra.getTransaction().rollback();
            otra.close();
        }

        confirmar();
        assertEquals(id, ((Number) enOtraSesion(sesion -> sesion
                .createNativeQuery("SELECT id FROM turnos WHERE id = ?1 FOR UPDATE NOWAIT")
                .setParameter(1, id)
                .getSingleResult())).longValue());
    }

    @Test
    void buscarParaActualizarReleeLaFilaAunqueElTurnoYaEsteEnElContexto() {
        Long id = turno(profesional, DIA_9).getId();
        confirmar();
        Turno enContexto = dao.buscarPorId(id);
        assertEquals(EstadoTurno.DISPONIBLE, enContexto.getEstado());

        // Otro pedido reserva el turno y confirma mientras este lo tiene cargado.
        enOtraSesion(otra -> {
            Turno ajeno = otra.find(Turno.class, id);
            ajeno.setPaciente(otra.find(Usuario.class, paciente.getId()));
            ajeno.reservar();
            return null;
        });

        Turno bloqueado = dao.buscarParaActualizar(id);

        assertSame(enContexto, bloqueado);
        assertEquals(EstadoTurno.EN_HOLD, bloqueado.getEstado());
        assertEquals(paciente.getId(), bloqueado.getPaciente().getId());
    }

    @Test
    void buscarParaActualizarDevuelveNullSiNoExiste() {
        assertNull(dao.buscarParaActualizar(999L));
    }

    @Test
    void listarDisponiblesPorProfesionalExcluyeOtrosEstadosYProfesionales() {
        Turno disponible1 = turno(profesional, DIA_9);
        Turno disponible2 = turno(profesional, DIA_9.plusHours(1));
        reservado(turno(profesional, DIA_9.plusHours(2)), paciente);
        turno(otroProfesional, DIA_9);
        confirmar();

        assertEquals(List.of(disponible1.getId(), disponible2.getId()),
                ids(dao.listarDisponiblesPorProfesional(profesional.getId())).stream().sorted().toList());
        assertEquals(List.of(), dao.listarDisponiblesPorProfesional(paciente.getId()));
    }

    @Test
    void listarHoldsVencidosDevuelveSoloLosEnHoldAnterioresAlLimite() {
        LocalDateTime ahora = LocalDateTime.now();
        Turno vencido = reservado(turno(profesional, DIA_9), paciente);
        vencido.setInicioHold(ahora.minusMinutes(30));
        Turno vigente = reservado(turno(profesional, DIA_9.plusHours(1)), otroPaciente);
        vigente.setInicioHold(ahora.minusMinutes(1));
        Turno confirmado = reservado(turno(profesional, DIA_9.plusHours(2)), paciente);
        confirmado.setInicioHold(ahora.minusHours(2));
        confirmado.confirmar();
        confirmar();

        assertEquals(List.of(vencido.getId()), ids(dao.listarHoldsVencidos(ahora.minusMinutes(10))));
        assertEquals(List.of(), dao.listarHoldsVencidos(ahora.minusHours(1)));
    }

    @Test
    void listarConCoberturaPendienteDevuelveSoloLosHoldsPendientes() {
        Turno pendiente = reservado(turno(profesional, DIA_9), paciente);
        pendiente.setCoberturaPendiente(true);
        reservado(turno(profesional, DIA_9.plusHours(1)), otroPaciente);
        Turno confirmado = reservado(turno(profesional, DIA_9.plusHours(2)), paciente);
        confirmado.setCoberturaPendiente(true);
        confirmado.confirmar();
        confirmar();

        assertEquals(List.of(pendiente.getId()), ids(dao.listarConCoberturaPendiente()));
    }

    @Test
    void listarPorPacienteDevuelveSusTurnosNoDisponiblesOrdenadosPorFecha() {
        Turno cancelado = reservado(turno(profesional, DIA_9.plusDays(2)), paciente);
        cancelado.confirmar();
        cancelado.cancelar();
        Turno confirmado = reservado(turno(otroProfesional, DIA_9.plusDays(1)), paciente);
        confirmado.confirmar();
        Turno enHold = reservado(turno(profesional, DIA_9), paciente);
        Turno disponibleConPaciente = turno(profesional, DIA_9.minusDays(1));
        disponibleConPaciente.setPaciente(paciente);
        reservado(turno(profesional, DIA_9.plusHours(1)), otroPaciente);
        confirmar();

        List<Turno> turnos = dao.listarPorPaciente(paciente.getId());

        assertEquals(List.of(enHold.getId(), confirmado.getId(), cancelado.getId()), ids(turnos));
        assertEquals(List.of(EstadoTurno.EN_HOLD, EstadoTurno.CONFIRMADO, EstadoTurno.CANCELADO),
                turnos.stream().map(Turno::getEstado).toList());
        assertEquals(List.of(), dao.listarPorPaciente(profesional.getId()));
    }

    @Test
    void listarPorProfesionalSinFechaDevuelveTodosSusTurnosOrdenados() {
        Turno tercero = reservado(turno(profesional, DIA_9.plusDays(3)), paciente);
        tercero.confirmar();
        tercero.cancelar();
        Turno primero = turno(profesional, DIA_9.minusDays(1));
        Turno segundo = reservado(turno(profesional, DIA_9), paciente);
        turno(otroProfesional, DIA_9);
        confirmar();

        assertEquals(List.of(primero.getId(), segundo.getId(), tercero.getId()),
                ids(dao.listarPorProfesional(profesional.getId(), null)));
    }

    @Test
    void listarPorProfesionalConFechaAcotaAlDiaCompleto() {
        Turno medianoche = turno(profesional, DIA.atStartOfDay());
        Turno ultimoMinuto = turno(profesional, DIA.atTime(23, 59));
        Turno mediodia = turno(profesional, DIA.atTime(12, 0));
        turno(profesional, DIA.minusDays(1).atTime(23, 59));
        turno(profesional, DIA.plusDays(1).atStartOfDay());
        turno(otroProfesional, DIA.atTime(10, 0));
        confirmar();

        assertEquals(List.of(medianoche.getId(), mediodia.getId(), ultimoMinuto.getId()),
                ids(dao.listarPorProfesional(profesional.getId(), DIA)));
        assertEquals(List.of(), dao.listarPorProfesional(profesional.getId(), DIA.plusDays(5)));
    }

    private Usuario usuario(String nombre, String email, String rol) {
        Usuario usuario = new Usuario(nombre, email, rol, "hash");
        em.persist(usuario);
        return usuario;
    }

    private Turno turno(Usuario duenio, LocalDateTime fechaHora) {
        Turno turno = new Turno(duenio, fechaHora);
        dao.guardar(turno);
        return turno;
    }

    private static Turno reservado(Turno turno, Usuario quien) {
        turno.setPaciente(quien);
        turno.reservar();
        return turno;
    }

    private static List<Long> ids(List<Turno> turnos) {
        return turnos.stream().map(Turno::getId).toList();
    }
}
