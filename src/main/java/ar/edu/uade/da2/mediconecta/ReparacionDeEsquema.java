package ar.edu.uade.da2.mediconecta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import ar.edu.uade.da2.mediconecta.facturacion.datos.EstadoReclamo;
import ar.edu.uade.da2.mediconecta.pagos.datos.EstadoPago;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.EstadoSesionVideo;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.ejb.TransactionManagement;
import jakarta.ejb.TransactionManagementType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.UserTransaction;

/**
 * Repara el esquema al desplegar: quita los CHECK de las columnas estado que quedaron
 * desactualizados.
 *
 * Hibernate crea ese CHECK con los valores del enum cuando crea la tabla, y
 * hbm2ddl.auto=update nunca lo vuelve a tocar. En una base creada antes de que
 * el enum sumara un valor, la primera fila con ese valor falla al commit. Paso
 * con ANULADO en reclamos: cancelar un turno confirmado reembolsaba en la
 * pasarela y despues fallaba por la restriccion. Pasaria igual con
 * COMPENSACION_PENDIENTE en pagos y CANCELADA en sesiones_video. Se borra solo
 * el CHECK sobre estado al que le falta algun valor del enum: en una base nueva
 * no hay ninguno y no hace nada.
 *
 * Ademas crea, si falta, el indice unico de notificaciones.turnoid (SCRUM-136):
 * hbm2ddl.auto=update tampoco agrega un UNIQUE a una columna ya existente.
 *
 * Vive en el paquete raiz y no en un componente porque es infraestructura de
 * despliegue que atraviesa a varios, igual que los ExceptionMapper.
 *
 * Transaccion manejada por el bean y no por el contenedor: si el ALTER falla,
 * con CMT la transaccion de @PostConstruct queda marcada para rollback y el
 * despliegue entero falla. Aca se deshace, se registra un WARNING y la
 * aplicacion arranca igual.
 */
@Singleton
@Startup
@TransactionManagement(TransactionManagementType.BEAN)
public class ReparacionDeEsquema {

    private static final Logger LOGGER = Logger.getLogger(ReparacionDeEsquema.class.getName());

    // Tabla y enum de su columna estado.
    private static final Map<String, Class<? extends Enum<?>>> ESTADOS = Map.of(
            "reclamos", EstadoReclamo.class,
            "pagos", EstadoPago.class,
            "sesiones_video", EstadoSesionVideo.class);

    // SQL literal por tabla (DEF-20, java:S2077): el DDL no admite parametros enlazados para
    // identificadores, asi que las tablas y el nombre de la restriccion quedan fijos aca en vez de
    // concatenarse. El nombre es el que PostgreSQL le da al CHECK que genera Hibernate.
    private static final Map<String, String> CHECKS_DE_LA_TABLA = Map.of(
            "reclamos", "SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint "
                    + "WHERE conrelid = to_regclass('reclamos') AND contype = 'c'",
            "pagos", "SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint "
                    + "WHERE conrelid = to_regclass('pagos') AND contype = 'c'",
            "sesiones_video", "SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint "
                    + "WHERE conrelid = to_regclass('sesiones_video') AND contype = 'c'");
    private static final Map<String, String> QUITAR_CHECK_DE_ESTADO = Map.of(
            "reclamos", "ALTER TABLE reclamos DROP CONSTRAINT IF EXISTS \"reclamos_estado_check\"",
            "pagos", "ALTER TABLE pagos DROP CONSTRAINT IF EXISTS \"pagos_estado_check\"",
            "sesiones_video",
            "ALTER TABLE sesiones_video DROP CONSTRAINT IF EXISTS \"sesiones_video_estado_check\"");

    // 1 si no hay nada que hacer (la tabla no existe todavia, o ya hay un indice
    // unico solo sobre turnoid, el que crea Hibernate en una base nueva o el
    // propio de este bean); 0 si hay que crearlo.
    private static final String FALTA_UNICO_NOTIFICACIONES =
            "SELECT CASE WHEN to_regclass('notificaciones') IS NULL THEN 1 "
            + "WHEN EXISTS (SELECT 1 FROM pg_index i JOIN pg_attribute a "
            + "ON a.attrelid = i.indrelid AND a.attnum = i.indkey[0] "
            + "WHERE i.indrelid = to_regclass('notificaciones') AND i.indisunique "
            + "AND i.indnatts = 1 AND a.attname = 'turnoid') THEN 1 ELSE 0 END";

    @PersistenceContext(unitName = "mediconectaPU")
    private EntityManager em;

    @Resource
    private UserTransaction transaccion;

    @PostConstruct
    public void repararEsquema() {
        quitarRestriccionesDesactualizadas();
        asegurarUnicoPorTurnoEnNotificaciones();
        permitirSesionesDeVideoSinSala();
    }

    /**
     * SCRUM-146: una sesion de video PENDIENTE todavia no tiene sala ni enlaces,
     * asi que salaid, enlaceprofesional y enlacepaciente pueden ser nulos.
     * Hibernate crea esas columnas NOT NULL y hbm2ddl.auto=update nunca quita un
     * NOT NULL de una tabla que ya existe; en una base nueva ya nacen nullables
     * y el DROP NOT NULL no hace nada. Idempotente.
     */
    public void permitirSesionesDeVideoSinSala() {
        try {
            transaccion.begin();
            // Sentencias literales, no armadas con concatenacion: no hay dato
            // variable que pueda inyectarse (java:S2077).
            em.createNativeQuery("ALTER TABLE IF EXISTS sesiones_video "
                    + "ALTER COLUMN salaid DROP NOT NULL").executeUpdate();
            em.createNativeQuery("ALTER TABLE IF EXISTS sesiones_video "
                    + "ALTER COLUMN enlaceprofesional DROP NOT NULL").executeUpdate();
            em.createNativeQuery("ALTER TABLE IF EXISTS sesiones_video "
                    + "ALTER COLUMN enlacepaciente DROP NOT NULL").executeUpdate();
            transaccion.commit();
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Esquema: no se pudo permitir sesiones de video sin sala; "
                    + "la aplicacion sigue arrancando.", e);
            try {
                transaccion.rollback();
            } catch (Exception yaTerminada) {
                // Fallo el begin o el commit: no queda transaccion que deshacer.
            }
        }
    }

    public void quitarRestriccionesDesactualizadas() {
        try {
            transaccion.begin();
            List<String> quitadas = new ArrayList<>();
            for (Map.Entry<String, Class<? extends Enum<?>>> estado : ESTADOS.entrySet()) {
                String tabla = estado.getKey();
                for (Object fila : em.createNativeQuery(CHECKS_DE_LA_TABLA.get(tabla)).getResultList()) {
                    Object[] columnas = (Object[]) fila;
                    String nombre = (String) columnas[0];
                    if (!desactualizada((String) columnas[1], estado.getValue())) {
                        continue;
                    }
                    if ((tabla + "_estado_check").equals(nombre)) {
                        em.createNativeQuery(QUITAR_CHECK_DE_ESTADO.get(tabla)).executeUpdate();
                        quitadas.add(tabla + "." + nombre);
                    } else {
                        LOGGER.warning("Esquema: la restriccion desactualizada " + tabla + "." + nombre
                                + " no tiene el nombre esperado; quitarla a mano.");
                    }
                }
            }
            transaccion.commit();
            LOGGER.info(quitadas.isEmpty()
                    ? "Esquema: sin restricciones de estado desactualizadas."
                    : "Esquema: se quitaron las restricciones desactualizadas " + quitadas + ".");
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Esquema: no se pudieron revisar los CHECK de estado; "
                    + "la aplicacion sigue arrancando.", e);
            try {
                transaccion.rollback();
            } catch (Exception yaTerminada) {
                // Fallo el begin o el commit: no queda transaccion que deshacer.
            }
        }
    }

    /**
     * SCRUM-136: notificaciones.turnoid tiene que ser UNIQUE. En una base nueva
     * Hibernate crea la restriccion con la tabla; en una base existente
     * hbm2ddl.auto=update no agrega un UNIQUE a una columna que ya existe, asi
     * que se crea aca el indice unico, una sola vez. En su propia transaccion:
     * si la base ya tiene dos notificaciones para un mismo turno el CREATE falla
     * (no se borra nada solo) y eso no tiene que deshacer la reparacion de los
     * CHECK. Mientras falte, el servicio sigue siendo idempotente con
     * existePorTurno, pero sin garantia ante dos entregas simultaneas.
     */
    public void asegurarUnicoPorTurnoEnNotificaciones() {
        try {
            transaccion.begin();
            Number listo = (Number) em.createNativeQuery(FALTA_UNICO_NOTIFICACIONES).getSingleResult();
            boolean creado = listo.intValue() == 0;
            if (creado) {
                em.createNativeQuery("CREATE UNIQUE INDEX uk_notificaciones_turnoid "
                        + "ON notificaciones (turnoid)").executeUpdate();
            }
            transaccion.commit();
            if (creado) {
                LOGGER.info("Esquema: se creo el indice unico uk_notificaciones_turnoid.");
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Esquema: no se pudo crear el UNIQUE de notificaciones.turnoid "
                    + "(si hay turnos con mas de una notificacion, borrar los duplicados y redesplegar); "
                    + "la aplicacion sigue arrancando.", e);
            try {
                transaccion.rollback();
            } catch (Exception yaTerminada) {
                // Fallo el begin o el commit: no queda transaccion que deshacer.
            }
        }
    }

    // to_regclass devuelve null si la tabla todavia no existe: cero filas. La
    // tabla sale de ESTADOS, nunca de un dato externo.
    private static boolean desactualizada(String definicion, Class<? extends Enum<?>> estados) {
        return definicion.contains("estado") && !Arrays.stream(estados.getEnumConstants())
                .allMatch(valor -> definicion.contains("'" + valor.name() + "'"));
    }
}
