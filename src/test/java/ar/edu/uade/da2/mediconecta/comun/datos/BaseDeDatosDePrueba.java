package ar.edu.uade.da2.mediconecta.comun.datos;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

/**
 * Base de las pruebas de integracion de los DAO: PostgreSQL real en un
 * contenedor, sin dobles en memoria.
 *
 * Un solo contenedor y una sola EntityManagerFactory por JVM de pruebas (patron
 * singleton de Testcontainers): arrancar PostgreSQL por clase haria la suite
 * mucho mas lenta. Cada prueba empieza con las tablas vacias y recibe un
 * EntityManager propio con una transaccion abierta, que se descarta al final.
 *
 * Sin Docker, disabledWithoutDocker saltea la clase en vez de fallarla.
 */
@Testcontainers(disabledWithoutDocker = true)
public abstract class BaseDeDatosDePrueba {

    private static final String UNIDAD = "mediconectaPruebasPU";

    private static PostgreSQLContainer postgres;
    private static EntityManagerFactory emf;

    /** El EntityManager de la prueba, con una transaccion ya abierta. */
    protected EntityManager em;

    @BeforeAll
    static synchronized void iniciarBaseDeDatos() {
        if (emf != null) {
            return;
        }
        postgres = new PostgreSQLContainer("postgres:18-alpine");
        postgres.start();
        emf = Persistence.createEntityManagerFactory(UNIDAD, Map.of(
                "jakarta.persistence.jdbc.url", postgres.getJdbcUrl(),
                "jakarta.persistence.jdbc.user", postgres.getUsername(),
                "jakarta.persistence.jdbc.password", postgres.getPassword()));
        // Con Ryuk deshabilitado nadie mas para el contenedor al terminar la JVM.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            emf.close();
            postgres.stop();
        }));
    }

    @BeforeEach
    void abrirTransaccion() {
        vaciarTablas();
        em = emf.createEntityManager();
        em.getTransaction().begin();
    }

    @AfterEach
    void descartarTransaccion() {
        if (em.getTransaction().isActive()) {
            em.getTransaction().rollback();
        }
        em.close();
    }

    /**
     * Crea el DAO y le inyecta el EntityManager de la prueba en su campo
     * {@code @PersistenceContext}, como haria el contenedor.
     */
    protected <T> T nuevoDao(Class<T> tipo) {
        return conEntityManager(tipo, em);
    }

    /** Igual que nuevoDao, pero con otro EntityManager (otra conexion). */
    protected static <T> T conEntityManager(Class<T> tipo, EntityManager entityManager) {
        try {
            T dao = tipo.getDeclaredConstructor().newInstance();
            for (Field campo : tipo.getDeclaredFields()) {
                if (campo.isAnnotationPresent(PersistenceContext.class)) {
                    campo.setAccessible(true);
                    campo.set(dao, entityManager);
                    return dao;
                }
            }
            throw new IllegalArgumentException(tipo + " no tiene un campo @PersistenceContext");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Confirma lo hecho hasta ahora y abre otra transaccion. Limpia el
     * contexto de persistencia: lo que se lea despues sale de la base.
     */
    protected void confirmar() {
        em.getTransaction().commit();
        em.clear();
        em.getTransaction().begin();
    }

    /** Un EntityManager nuevo, sobre otra conexion. Lo cierra quien lo pide. */
    protected static EntityManager nuevaSesion() {
        return emf.createEntityManager();
    }

    /** Ejecuta la lectura en otra sesion y transaccion, ya confirmada. */
    protected static <R> R enOtraSesion(Function<EntityManager, R> lectura) {
        EntityManager otra = nuevaSesion();
        try {
            otra.getTransaction().begin();
            R resultado = lectura.apply(otra);
            otra.getTransaction().commit();
            return resultado;
        } finally {
            otra.close();
        }
    }

    /**
     * Lee un valor con SQL nativo en otra sesion: muestra lo que quedo
     * guardado de verdad (enums como texto, columnas nulas, discriminadores).
     */
    protected static Object valorEnLaBase(String sql, Object... parametros) {
        return enOtraSesion(otra -> {
            Query consulta = otra.createNativeQuery(sql);
            for (int i = 0; i < parametros.length; i++) {
                consulta.setParameter(i + 1, parametros[i]);
            }
            return consulta.getSingleResult();
        });
    }

    private static void vaciarTablas() {
        EntityManager limpieza = nuevaSesion();
        try {
            limpieza.getTransaction().begin();
            Object tablas = limpieza.createNativeQuery(
                    "SELECT string_agg(quote_ident(tablename), ', ') FROM pg_tables "
                            + "WHERE schemaname = 'public'")
                    .getSingleResult();
            limpieza.createNativeQuery("TRUNCATE " + tablas + " RESTART IDENTITY CASCADE")
                    .executeUpdate();
            limpieza.getTransaction().commit();
        } finally {
            limpieza.close();
        }
    }
}
