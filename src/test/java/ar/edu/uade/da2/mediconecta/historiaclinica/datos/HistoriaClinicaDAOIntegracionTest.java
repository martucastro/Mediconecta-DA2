package ar.edu.uade.da2.mediconecta.historiaclinica.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;
import jakarta.persistence.PersistenceException;

class HistoriaClinicaDAOIntegracionTest extends BaseDeDatosDePrueba {

    private static final LocalDateTime CREACION = LocalDateTime.of(2026, 11, 1, 8, 0);

    private HistoriaClinicaDAO dao;

    @BeforeEach
    void crearDao() {
        dao = nuevoDao(HistoriaClinicaDAO.class);
    }

    @Test
    void guardarPersisteLaHistoriaYSusEntradasEnCascada() {
        HistoriaClinica historia = new HistoriaClinica(7L);
        historia.setFechaCreacion(CREACION);
        historia.agregarEntrada(new Antecedente(null, 3L, "ALERGIA", "Penicilina"));
        historia.agregarEntrada(new Diagnostico(null, 3L, "J18.9", "Neumonia"));
        historia.agregarEntrada(new Receta(null, 3L, "Amoxicilina", "500 mg c/8 h", 7));
        dao.guardar(historia);
        confirmar();

        HistoriaClinica leida = enOtraSesion(otra -> otra.find(HistoriaClinica.class, historia.getId()));
        assertEquals(7L, leida.getPacienteId());
        assertEquals(CREACION, leida.getFechaCreacion());
        List<EntradaClinica> entradas = leida.getEntradas().stream()
                .sorted(Comparator.comparing(EntradaClinica::getId)).toList();
        assertEquals(List.of(TipoEntrada.ANTECEDENTE, TipoEntrada.DIAGNOSTICO, TipoEntrada.RECETA),
                entradas.stream().map(EntradaClinica::getTipo).toList());
        assertEquals("Penicilina", assertInstanceOf(Antecedente.class, entradas.get(0)).getDetalle());
        assertEquals("J18.9", assertInstanceOf(Diagnostico.class, entradas.get(1)).getCodigoCIE10());
        assertEquals(7, assertInstanceOf(Receta.class, entradas.get(2)).getDiasTratamiento());
        entradas.forEach(entrada -> assertSame(leida, entrada.getHistoria()));
    }

    @Test
    void buscarPorIdDevuelveNullSiNoExiste() {
        assertNull(dao.buscarPorId(999L));
    }

    @Test
    void buscarPorIdDevuelveLaHistoriaSinEntradas() {
        HistoriaClinica historia = new HistoriaClinica(7L);
        dao.guardar(historia);
        confirmar();

        HistoriaClinica leida = dao.buscarPorId(historia.getId());
        assertEquals(7L, leida.getPacienteId());
        assertEquals(List.of(), leida.getEntradas());
    }

    @Test
    void buscarPorPacienteDevuelveSuHistoriaONull() {
        HistoriaClinica historia = new HistoriaClinica(7L);
        dao.guardar(historia);
        dao.guardar(new HistoriaClinica(8L));
        confirmar();

        assertEquals(historia.getId(), dao.buscarPorPaciente(7L).getId());
        assertNull(dao.buscarPorPaciente(9L));
    }

    @Test
    void listarTodasDevuelveCadaHistoria() {
        dao.guardar(new HistoriaClinica(7L));
        dao.guardar(new HistoriaClinica(8L));
        confirmar();

        assertEquals(List.of(7L, 8L), dao.listarTodas().stream()
                .map(HistoriaClinica::getPacienteId).sorted().toList());
    }

    @Test
    void unPacienteTieneUnaSolaHistoria() {
        dao.guardar(new HistoriaClinica(7L));

        assertThrows(PersistenceException.class, () -> {
            dao.guardar(new HistoriaClinica(7L));
            em.flush();
        });
    }

    @Test
    void quitarUnaEntradaDeLaListaLaBorraDeLaBase() {
        HistoriaClinica historia = new HistoriaClinica(7L);
        historia.agregarEntrada(new Antecedente(null, 3L, "FAMILIAR", "Diabetes"));
        historia.agregarEntrada(new Diagnostico(null, 3L, "E11", "Diabetes tipo 2"));
        dao.guardar(historia);
        confirmar();

        HistoriaClinica cargada = dao.buscarPorId(historia.getId());
        cargada.getEntradas().removeIf(entrada -> entrada.getTipo() == TipoEntrada.ANTECEDENTE);
        confirmar();

        assertEquals(1L, ((Number) valorEnLaBase(
                "SELECT COUNT(*) FROM entradas_clinicas WHERE historia_id = ?1", historia.getId())).longValue());
    }
}
