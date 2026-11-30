package ar.edu.uade.da2.mediconecta.obrassociales.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.uade.da2.mediconecta.comun.datos.BaseDeDatosDePrueba;
import jakarta.persistence.PersistenceException;

class AfiliacionDAOIntegracionTest extends BaseDeDatosDePrueba {

    private AfiliacionDAO dao;

    @BeforeEach
    void crearDao() {
        dao = nuevoDao(AfiliacionDAO.class);
    }

    @Test
    void guardarYBuscarPorPaciente() {
        AfiliacionDePaciente afiliacion = new AfiliacionDePaciente(7L, "30111222", "OS-123/01");
        dao.guardar(afiliacion);
        confirmar();

        AfiliacionDePaciente leida = dao.buscarPorPaciente(7L);
        assertEquals(afiliacion.getId(), leida.getId());
        assertEquals(7L, leida.getPacienteId());
        assertEquals("30111222", leida.getDni());
        assertEquals("OS-123/01", leida.getNumeroAfiliado());
    }

    @Test
    void losCambiosDeDniYNumeroSeGuardan() {
        AfiliacionDePaciente afiliacion = new AfiliacionDePaciente(8L, "1", "A");
        dao.guardar(afiliacion);
        afiliacion.setDni("30999888");
        afiliacion.setNumeroAfiliado("OS-999");
        confirmar();

        AfiliacionDePaciente leida = enOtraSesion(
                otra -> otra.find(AfiliacionDePaciente.class, afiliacion.getId()));
        assertEquals("30999888", leida.getDni());
        assertEquals("OS-999", leida.getNumeroAfiliado());
    }

    @Test
    void buscarPorPacienteDevuelveNullSiNoEstaAfiliado() {
        dao.guardar(new AfiliacionDePaciente(7L, "30111222", "OS-123"));
        confirmar();

        assertNull(dao.buscarPorPaciente(9L));
    }

    @Test
    void unPacienteTieneUnaSolaAfiliacion() {
        dao.guardar(new AfiliacionDePaciente(7L, "30111222", "OS-123"));

        assertThrows(PersistenceException.class, () -> {
            dao.guardar(new AfiliacionDePaciente(7L, "30111222", "OS-456"));
            em.flush();
        });
    }
}
