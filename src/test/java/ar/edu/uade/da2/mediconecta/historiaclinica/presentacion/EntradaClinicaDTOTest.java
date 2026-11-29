package ar.edu.uade.da2.mediconecta.historiaclinica.presentacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Antecedente;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Diagnostico;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.EntradaClinica;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.HistoriaClinica;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.Receta;
import ar.edu.uade.da2.mediconecta.historiaclinica.datos.TipoEntrada;

/**
 * La vista de salida aplana las tres subclases: cada tipo lleva solo sus
 * campos y el resto queda nulo (JSON-B no lo serializa).
 */
class EntradaClinicaDTOTest {

    private static final LocalDateTime FECHA = LocalDateTime.of(2027, 3, 16, 10, 0);

    @Test
    void unAntecedenteLlevaSoloSuTipoYDetalle() {
        Antecedente antecedente = new Antecedente();
        antecedente.setTipoAntecedente("ALERGIA");
        antecedente.setDetalle("Penicilina");

        EntradaClinicaDTO dto = EntradaClinicaDTO.desde(conDatosComunes(antecedente));

        assertComunes(dto, TipoEntrada.ANTECEDENTE);
        assertEquals("ALERGIA", dto.tipoAntecedente());
        assertEquals("Penicilina", dto.detalle());
        assertNull(dto.codigoCIE10());
        assertNull(dto.descripcion());
        assertNull(dto.medicamento());
        assertNull(dto.dosis());
        assertNull(dto.diasTratamiento());
    }

    @Test
    void unDiagnosticoLlevaSoloCodigoYDescripcion() {
        Diagnostico diagnostico = new Diagnostico();
        diagnostico.setCodigoCIE10("J06.9");
        diagnostico.setDescripcion("Infeccion respiratoria aguda");

        EntradaClinicaDTO dto = EntradaClinicaDTO.desde(conDatosComunes(diagnostico));

        assertComunes(dto, TipoEntrada.DIAGNOSTICO);
        assertEquals("J06.9", dto.codigoCIE10());
        assertEquals("Infeccion respiratoria aguda", dto.descripcion());
        assertNull(dto.tipoAntecedente());
        assertNull(dto.detalle());
        assertNull(dto.medicamento());
        assertNull(dto.dosis());
        assertNull(dto.diasTratamiento());
    }

    @Test
    void unaRecetaLlevaSoloMedicamentoDosisYDias() {
        Receta receta = new Receta();
        receta.setMedicamento("Amoxicilina");
        receta.setDosis("500 mg cada 8 h");
        receta.setDiasTratamiento(7);

        EntradaClinicaDTO dto = EntradaClinicaDTO.desde(conDatosComunes(receta));

        assertComunes(dto, TipoEntrada.RECETA);
        assertEquals("Amoxicilina", dto.medicamento());
        assertEquals("500 mg cada 8 h", dto.dosis());
        assertEquals(7, dto.diasTratamiento());
        assertNull(dto.tipoAntecedente());
        assertNull(dto.detalle());
        assertNull(dto.codigoCIE10());
        assertNull(dto.descripcion());
    }

    @Test
    void unTipoDesconocidoLlevaSoloLosDatosComunes() {
        EntradaClinica otra = new EntradaClinica() {
            @Override
            public TipoEntrada getTipo() {
                return TipoEntrada.DIAGNOSTICO;
            }
        };

        EntradaClinicaDTO dto = EntradaClinicaDTO.desde(conDatosComunes(otra));

        assertComunes(dto, TipoEntrada.DIAGNOSTICO);
        assertNull(dto.tipoAntecedente());
        assertNull(dto.codigoCIE10());
        assertNull(dto.medicamento());
        assertNull(dto.diasTratamiento());
    }

    @Test
    void losConstructoresDelDominioFirmanConElProfesionalYLaFechaDeAlta() {
        HistoriaClinica historia = new HistoriaClinica(3L);
        LocalDateTime antes = LocalDateTime.now();

        Receta receta = new Receta(historia, 2L, "Ibuprofeno", "400 mg", 3);
        EntradaClinicaDTO dto = EntradaClinicaDTO.desde(receta);

        assertSame(historia, receta.getHistoria());
        assertEquals(2L, dto.profesionalId());
        assertEquals("Ibuprofeno", dto.medicamento());
        assertFalse(dto.fecha().isBefore(antes));
    }

    @Test
    void laHistoriaIncluyeSusEntradasEnOrden() {
        HistoriaClinica historia = new HistoriaClinica();
        historia.setId(10L);
        historia.setPacienteId(3L);
        historia.setFechaCreacion(FECHA);
        historia.agregarEntrada(new Antecedente(null, 2L, "FAMILIAR", "Diabetes"));
        historia.agregarEntrada(new Diagnostico(null, 2L, "E11", "Diabetes tipo 2"));

        HistoriaClinicaDTO dto = new HistoriaClinicaDTO(historia);

        assertEquals(10L, dto.id());
        assertEquals(3L, dto.pacienteId());
        assertEquals(FECHA, dto.fechaCreacion());
        assertEquals(List.of(TipoEntrada.ANTECEDENTE, TipoEntrada.DIAGNOSTICO),
                dto.entradas().stream().map(EntradaClinicaDTO::tipo).toList());
        assertEquals("Diabetes", dto.entradas().get(0).detalle());
        assertEquals("E11", dto.entradas().get(1).codigoCIE10());
        assertSame(historia, historia.getEntradas().get(0).getHistoria());
    }

    @Test
    void unaHistoriaSinEntradasTieneUnaListaVacia() {
        HistoriaClinica historia = new HistoriaClinica(3L);
        historia.setEntradas(new java.util.ArrayList<>());

        assertTrue(new HistoriaClinicaDTO(historia).entradas().isEmpty());
    }

    private static <T extends EntradaClinica> T conDatosComunes(T entrada) {
        entrada.setId(5L);
        entrada.setProfesionalId(2L);
        entrada.setFecha(FECHA);
        entrada.setHistoria(new HistoriaClinica(3L));
        return entrada;
    }

    private static void assertComunes(EntradaClinicaDTO dto, TipoEntrada tipo) {
        assertEquals(5L, dto.id());
        assertEquals(tipo, dto.tipo());
        assertEquals(2L, dto.profesionalId());
        assertEquals(FECHA, dto.fecha());
    }
}
