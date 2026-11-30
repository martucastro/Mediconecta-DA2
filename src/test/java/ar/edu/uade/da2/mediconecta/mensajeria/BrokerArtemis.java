package ar.edu.uade.da2.mediconecta.mensajeria;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.MapMessage;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.MessageListener;
import jakarta.jms.Session;
import jakarta.jms.Topic;

/**
 * Soporte de los *IntegracionTest de mensajeria: un Artemis real en
 * contenedor (Testcontainers) con la politica de redelivery de
 * deploy/mediconecta-setup.cli, mas un "contenedor de MDB" minimo.
 *
 * Sin WildFly, el contenedor de MDB lo emula {@link Suscripcion}: sesion
 * transaccionada, commit si onMessage vuelve y rollback si sale una
 * RuntimeException. Es lo que hace el resource adapter de WildFly con un MDB
 * de transaccion CMT (el rollback hace que el broker reentregue y cuente el
 * intento). Lo que se prueba contra el broker real es entonces el
 * comportamiento de cada MDB, su idempotencia y la politica de DLQ. No cubre
 * la activacion por @ActivationConfigProperty, que sigue siendo del smoke test
 * sobre WildFly.
 */
public final class BrokerArtemis {

    public static final String TOPICO_TURNO_CONFIRMADO = "TurnoConfirmado";
    public static final String COLA_RECLAMOS = "ReclamosFacturacion";
    public static final String COLA_RECLAMOS_DLQ = "ReclamosFacturacionDLQ";
    /** DLQ general de Artemis, destino de los mensajes de TurnoConfirmado. */
    public static final String DLQ_GENERAL = "DLQ";

    private static final int PUERTO = 61616;

    private final ConnectionFactory fabrica;

    private BrokerArtemis(GenericContainer<?> contenedor) {
        this.fabrica = new ActiveMQConnectionFactory(
                "tcp://" + contenedor.getHost() + ":" + contenedor.getMappedPort(PUERTO),
                "artemis", "artemis");
    }

    /** Crea el contenedor sin arrancarlo (lo arranca @Container). */
    public static GenericContainer<?> nuevoContenedor() {
        return new GenericContainer<>("apache/activemq-artemis:2.40.0-alpine")
                .withEnv("ARTEMIS_USER", "artemis")
                .withEnv("ARTEMIS_PASSWORD", "artemis")
                .withCopyFileToContainer(MountableFile.forClasspathResource("artemis-broker-test.xml"),
                        "/var/lib/artemis-instance/etc-override/broker.xml")
                .withExposedPorts(PUERTO)
                .waitingFor(Wait.forLogMessage(".*Server is now active.*", 1))
                .withStartupTimeout(Duration.ofMinutes(2));
    }

    public static BrokerArtemis de(GenericContainer<?> contenedor) {
        return new BrokerArtemis(contenedor);
    }

    /** Inyecta un campo privado, como lo haria el contenedor con @Inject. */
    public static void inyectar(Object destino, String campo, Object valor) {
        try {
            Field f = destino.getClass().getDeclaredField(campo);
            f.setAccessible(true);
            f.set(destino, valor);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("No se pudo inyectar " + campo, e);
        }
    }

    public ConnectionFactory fabrica() {
        return fabrica;
    }

    /** Publica un MapMessage (claves y valores alternados; Long o String) en el topico. */
    public void publicarEnTopico(String topico, Object... clavesYValores) throws JMSException {
        try (JMSContext ctx = fabrica.createContext()) {
            MapMessage m = ctx.createMapMessage();
            rellenar(m, clavesYValores);
            ctx.createProducer().send(ctx.createTopic(topico), m);
        }
    }

    public void publicarEnCola(String cola, Object... clavesYValores) throws JMSException {
        try (JMSContext ctx = fabrica.createContext()) {
            MapMessage m = ctx.createMapMessage();
            rellenar(m, clavesYValores);
            ctx.createProducer().send(ctx.createQueue(cola), m);
        }
    }

    public void publicarTextoEnTopico(String topico, String texto) {
        try (JMSContext ctx = fabrica.createContext()) {
            ctx.createProducer().send(ctx.createTopic(topico), ctx.createTextMessage(texto));
        }
    }

    private static void rellenar(MapMessage m, Object... clavesYValores) throws JMSException {
        for (int i = 0; i < clavesYValores.length; i += 2) {
            String clave = (String) clavesYValores[i];
            Object valor = clavesYValores[i + 1];
            if (valor instanceof Long l) {
                m.setLong(clave, l);
            } else {
                m.setString(clave, (String) valor);
            }
        }
    }

    /** Consume todo lo que haya en la cola: para dejarla vacia o para inspeccionarla. */
    public List<Message> drenar(String cola) throws JMSException {
        List<Message> leidos = new ArrayList<>();
        try (Connection c = fabrica.createConnection()) {
            c.start();
            Session s = c.createSession(false, Session.AUTO_ACKNOWLEDGE);
            try (MessageConsumer consumidor = s.createConsumer(s.createQueue(cola))) {
                Message m;
                while ((m = consumidor.receive(500)) != null) {
                    leidos.add(m);
                }
            }
        }
        return leidos;
    }

    /** Suscribe el MDB a un topico con suscripcion durable, como las @MessageDriven reales. */
    public Suscripcion suscribirATopico(String topico, String clientId, String nombreSuscripcion,
            MessageListener mdb) throws JMSException {
        Connection c = fabrica.createConnection();
        c.setClientID(clientId);
        Session s = c.createSession(true, Session.SESSION_TRANSACTED);
        Topic t = s.createTopic(topico);
        MessageConsumer consumidor = s.createDurableConsumer(t, nombreSuscripcion);
        return new Suscripcion(c, s, consumidor, nombreSuscripcion, mdb);
    }

    public Suscripcion suscribirACola(String cola, MessageListener mdb) throws JMSException {
        Connection c = fabrica.createConnection();
        Session s = c.createSession(true, Session.SESSION_TRANSACTED);
        MessageConsumer consumidor = s.createConsumer(s.createQueue(cola));
        return new Suscripcion(c, s, consumidor, null, mdb);
    }

    /** Contenedor de MDB minimo: commit si onMessage vuelve, rollback si lanza. */
    public static final class Suscripcion implements AutoCloseable {

        private final Connection conexion;
        private final Session sesion;
        private final MessageConsumer consumidor;
        private final String nombreSuscripcion;

        private Suscripcion(Connection conexion, Session sesion, MessageConsumer consumidor,
                String nombreSuscripcion, MessageListener mdb) throws JMSException {
            this.conexion = conexion;
            this.sesion = sesion;
            this.consumidor = consumidor;
            this.nombreSuscripcion = nombreSuscripcion;
            consumidor.setMessageListener(mensaje -> {
                try {
                    mdb.onMessage(mensaje);
                    sesion.commit();
                } catch (RuntimeException e) {
                    rollback();
                } catch (JMSException e) {
                    throw new IllegalStateException(e);
                }
            });
            conexion.start();
        }

        private void rollback() {
            try {
                sesion.rollback();
            } catch (JMSException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void close() throws JMSException {
            consumidor.close();
            if (nombreSuscripcion != null) {
                sesion.unsubscribe(nombreSuscripcion);
            }
            conexion.close();
        }
    }
}
