package ar.edu.uade.da2.mediconecta.historiaclinica.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;

/**
 * Las tres variantes comparten la tabla entradas_clinicas (SINGLE_TABLE) y se
 * distinguen por la columna "tipo"; las columnas de las otras variantes quedan
 * nulas.
 */
class EntradaClinicaDAOIntegracionTest extends BaseDeDatosDePrueba {

    private static final LocalDateTime FECHA = LocalDateTime.of(2026, 11, 20, 10, 0);

    private EntradaClinicaDAO dao;
    private HistoriaClinica historia;

    @BeforeEach
    void preparar() {
        dao = nuevoDao(EntradaClinicaDAO.class);
        historia = new HistoriaClinica(7L);
        em.persist(historia);
    }

    @Test
    void guardaUnAntecedenteConSuDiscriminador() {
        LocalDateTime antes = LocalDateTime.now().minusSeconds(1);
        Antecedente antecedente = new Antecedente(historia, 3L, "QUIRURGICO", "Apendicectomia 2010");
        dao.guardar(antecedente);
        confirmar();

        Antecedente leido = assertInstanceOf(Antecedente.class, leer(antecedente.getId()));
        assertEquals(TipoEntrada.ANTECEDENTE, leido.getTipo());
        assertEquals("QUIRURGICO", leido.getTipoAntecedente());
        assertEquals("Apendicectomia 2010", leido.getDetalle());
        assertEquals(3L, leido.getProfesionalId());
        assertEquals(historia.getId(), leido.getHistoria().getId());
        assertTrue(leido.getFecha().isAfter(antes));
        assertEquals("ANTECEDENTE", columna("tipo", antecedente.getId()));
        assertNull(columna("codigo_cie10", antecedente.getId()));
        assertNull(columna("medicamento", antecedente.getId()));
        assertNull(columna("diasTratamiento", antecedente.getId()));
    }

    @Test
    void guardaUnDiagnosticoConSuCodigoCie10() {
        Diagnostico diagnostico = new Diagnostico(historia, 3L, "M79.604", "Dolor en pierna derecha");
        dao.guardar(diagnostico);
        confirmar();

        Diagnostico leido = assertInstanceOf(Diagnostico.class, leer(diagnostico.getId()));
        assertEquals(TipoEntrada.DIAGNOSTICO, leido.getTipo());
        assertEquals("M79.604", leido.getCodigoCIE10());
        assertEquals("Dolor en pierna derecha", leido.getDescripcion());
        assertEquals("DIAGNOSTICO", columna("tipo", diagnostico.getId()));
        assertEquals("M79.604", columna("codigo_cie10", diagnostico.getId()));
        assertNull(columna("detalle", diagnostico.getId()));
    }

    @Test
    void guardaUnaRecetaConLosDiasDeTratamiento() {
        Receta receta = new Receta(historia, 3L, "Ibuprofeno", "400 mg c/8 h", 5);
        dao.guardar(receta);
        confirmar();

        Receta leida = assertInstanceOf(Receta.class, leer(receta.getId()));
        assertEquals(TipoEntrada.RECETA, leida.getTipo());
        assertEquals("Ibuprofeno", leida.getMedicamento());
        assertEquals("400 mg c/8 h", leida.getDosis());
        assertEquals(5, leida.getDiasTratamiento());
        assertEquals("RECETA", columna("tipo", receta.getId()));
        assertNull(columna("descripcion", receta.getId()));
    }

    @Test
    void losSettersDeCadaVarianteSeGuardan() {
        Antecedente antecedente = new Antecedente(historia, 3L, "ALERGIA", "Polen");
        Diagnostico diagnostico = new Diagnostico(historia, 3L, "J30", "Rinitis");
        Receta receta = new Receta(historia, 3L, "Loratadina", "10 mg", 10);
        dao.guardar(antecedente);
        dao.guardar(diagnostico);
        dao.guardar(receta);
        antecedente.setTipoAntecedente("FAMILIAR");
        antecedente.setDetalle("Asma");
        diagnostico.setCodigoCIE10("J45");
        diagnostico.setDescripcion("Asma");
        receta.setMedicamento("Salbutamol");
        receta.setDosis("2 puff");
        receta.setDiasTratamiento(null);
        receta.setProfesionalId(4L);
        receta.setFecha(FECHA);
        confirmar();

        Antecedente a = (Antecedente) leer(antecedente.getId());
        assertEquals(List.of("FAMILIAR", "Asma"), List.of(a.getTipoAntecedente(), a.getDetalle()));
        Diagnostico d = (Diagnostico) leer(diagnostico.getId());
        assertEquals(List.of("J45", "Asma"), List.of(d.getCodigoCIE10(), d.getDescripcion()));
        Receta r = (Receta) leer(receta.getId());
        assertEquals(List.of("Salbutamol", "2 puff"), List.of(r.getMedicamento(), r.getDosis()));
        assertNull(r.getDiasTratamiento());
        assertEquals(4L, r.getProfesionalId());
        assertEquals(FECHA, r.getFecha());
    }

    @Test
    void buscarPorIdDevuelveNullSiNoExiste() {
        assertNull(dao.buscarPorId(999L));
    }

    @Test
    void listarPorHistoriaDevuelveSusEntradasPolimorficasOrdenadasPorFecha() {
        HistoriaClinica otra = new HistoriaClinica(8L);
        em.persist(otra);
        Receta receta = new Receta(historia, 3L, "Ibuprofeno", "400 mg", 5);
        receta.setFecha(FECHA.plusDays(2));
        Antecedente antecedente = new Antecedente(historia, 3L, "ALERGIA", "Polen");
        antecedente.setFecha(FECHA);
        Diagnostico diagnostico = new Diagnostico(historia, 3L, "J30", "Rinitis");
        diagnostico.setFecha(FECHA.plusDays(1));
        Diagnostico ajeno = new Diagnostico(otra, 3L, "R51", "Cefalea");
        ajeno.setFecha(FECHA.minusDays(1));
        List.of(receta, antecedente, diagnostico, ajeno).forEach(dao::guardar);
        confirmar();

        List<EntradaClinica> entradas = dao.listarPorHistoria(historia.getId());

        assertEquals(List.of(antecedente.getId(), diagnostico.getId(), receta.getId()),
                entradas.stream().map(EntradaClinica::getId).toList());
        assertEquals(List.of(TipoEntrada.ANTECEDENTE, TipoEntrada.DIAGNOSTICO, TipoEntrada.RECETA),
                entradas.stream().map(EntradaClinica::getTipo).toList());
        assertEquals(List.of(), dao.listarPorHistoria(999L));
    }

    private EntradaClinica leer(Long id) {
        return dao.buscarPorId(id);
    }

    private static Object columna(String nombre, Long id) {
        return valorEnLaBase("SELECT " + nombre + " FROM entradas_clinicas WHERE id = ?1", id);
    }
}
