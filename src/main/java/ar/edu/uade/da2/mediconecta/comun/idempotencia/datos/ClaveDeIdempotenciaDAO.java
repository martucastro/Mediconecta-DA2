package ar.edu.uade.da2.mediconecta.comun.idempotencia.datos;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Stateless
public class ClaveDeIdempotenciaDAO {

    @PersistenceContext(unitName = "mediconectaPU")
    private EntityManager em;

    public ClaveDeIdempotencia buscar(String usuario, String clave) {
        List<ClaveDeIdempotencia> encontradas = em.createQuery(
                "SELECT c FROM ClaveDeIdempotencia c WHERE c.usuario = :usuario AND c.clave = :clave",
                ClaveDeIdempotencia.class)
                .setParameter("usuario", usuario)
                .setParameter("clave", clave)
                .getResultList();
        return encontradas.isEmpty() ? null : encontradas.get(0);
    }

    /**
     * Inserta la clave en el acto (flush) y no al commit: asi el lock del
     * indice UNIQUE se toma antes de ejecutar la operacion, y un pedido
     * simultaneo con la misma clave espera aca en vez de ejecutarla tambien.
     */
    public void guardarYSincronizar(ClaveDeIdempotencia clave) {
        em.persist(clave);
        em.flush();
    }

    public int borrarCreadasAntesDe(LocalDateTime limite) {
        return em.createQuery("DELETE FROM ClaveDeIdempotencia c WHERE c.creada < :limite")
                .setParameter("limite", limite)
                .executeUpdate();
    }
}
