package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;

import org.junit.jupiter.api.Test;

/**
 * Cache de verificaciones de contrasena delante de PBKDF2 (SCRUM-152).
 *
 * PBKDF2 se reemplaza por un verificador que cuenta las llamadas: lo que se
 * prueba es cuando se lo vuelve a llamar y cuando no. El ultimo test usa el
 * PBKDF2 real para confirmar que el cableado por defecto sigue funcionando.
 */
class HashDeContrasenaTest {

    private static final String HASH = "120000:c2FsdA==:ZGVyaXZhZGE=";
    private static final String CORRECTA = "cambiar123";

    private final RelojAjustable reloj = new RelojAjustable(Instant.parse("2026-11-28T12:00:00Z"));
    private final CacheDeVerificaciones cache = new CacheDeVerificaciones(reloj);
    private final AtomicInteger llamadasAPbkdf2 = new AtomicInteger();

    /** PBKDF2 simulado: solo CORRECTA vale, y solo contra HASH. */
    private final BiPredicate<String, String> pbkdf2 = (contrasena, hash) -> {
        llamadasAPbkdf2.incrementAndGet();
        return CORRECTA.equals(contrasena) && HASH.equals(hash);
    };

    private final HashDeContrasena hash = new HashDeContrasena(cache, pbkdf2);

    @Test
    void laPrimeraVerificacionUsaPbkdf2YLasSiguientesLaCache() {
        assertTrue(hash.verify(CORRECTA.toCharArray(), HASH));
        assertTrue(hash.verify(CORRECTA.toCharArray(), HASH));
        assertTrue(hash.verify(CORRECTA.toCharArray(), HASH));

        assertEquals(1, llamadasAPbkdf2.get());
    }

    @Test
    void unaContrasenaIncorrectaNuncaSeRecuerdaYSiemprePagaPbkdf2() {
        // La fuerza bruta no se abarata: cada intento fallido corre PBKDF2.
        assertFalse(hash.verify("incorrecta".toCharArray(), HASH));
        assertFalse(hash.verify("incorrecta".toCharArray(), HASH));

        assertEquals(2, llamadasAPbkdf2.get());
        assertEquals(0, cache.cantidad());
    }

    @Test
    void otraContrasenaParaElMismoUsuarioNoSaleDeLaCache() {
        hash.verify(CORRECTA.toCharArray(), HASH);

        assertFalse(hash.verify("cambiar1234".toCharArray(), HASH));
        assertEquals(2, llamadasAPbkdf2.get());
    }

    @Test
    void siLaContrasenaCambioElHashNuevoNoCoincideConLaCache() {
        // El identity store relee el hash en cada pedido: con el hash nuevo, la
        // contrasena vieja vuelve a PBKDF2 y no pasa.
        hash.verify(CORRECTA.toCharArray(), HASH);

        assertFalse(hash.verify(CORRECTA.toCharArray(), "120000:b3RybyBzYWx0:b3RyYQ=="));
        assertEquals(2, llamadasAPbkdf2.get());
    }

    @Test
    void laVerificacionVenceALosCincoMinutos() {
        hash.verify(CORRECTA.toCharArray(), HASH);

        reloj.avanzar(CacheDeVerificaciones.VIDA.minusSeconds(1));
        assertTrue(hash.verify(CORRECTA.toCharArray(), HASH));
        assertEquals(1, llamadasAPbkdf2.get(), "a los 4:59 sigue en cache");

        reloj.avanzar(Duration.ofSeconds(1));
        assertTrue(hash.verify(CORRECTA.toCharArray(), HASH));
        assertEquals(2, llamadasAPbkdf2.get(), "a los 5:00 vuelve a PBKDF2");
    }

    @Test
    void laCacheNoGuardaNiLaContrasenaNiElHash() throws Exception {
        hash.verify(CORRECTA.toCharArray(), HASH);

        for (String clave : entradas().keySet()) {
            assertFalse(clave.contains(CORRECTA));
            assertFalse(clave.contains(HASH));
        }
    }

    @Test
    void dosArranquesNoCompartenLaMismaClaveDelHmac() throws Exception {
        // La clave del HMAC es aleatoria por instancia: la misma credencial da
        // otra entrada, y un mapa robado de una instancia no sirve para otra.
        CacheDeVerificaciones otra = new CacheDeVerificaciones(reloj);
        cache.registrar(CORRECTA, HASH);
        otra.registrar(CORRECTA, HASH);

        assertFalse(entradas(cache).keySet().equals(entradas(otra).keySet()));
    }

    @Test
    void conLaCacheLlenaNoCreceMasAllaDelTope() {
        for (int i = 0; i <= CacheDeVerificaciones.MAXIMO_DE_ENTRADAS; i++) {
            cache.registrar("contrasena-" + i, HASH);
        }

        assertTrue(cache.cantidad() <= CacheDeVerificaciones.MAXIMO_DE_ENTRADAS);
    }

    @Test
    void sinContrasenaOSinHashNoHayNadaQueBuscar() {
        assertFalse(cache.estaVerificada(null, HASH));
        assertFalse(cache.estaVerificada(CORRECTA, null));
    }

    @Test
    void sinContrasenaOSinHashGuardadoSeRechazaSinLlamarAPbkdf2() {
        assertFalse(hash.verify(null, HASH));
        assertFalse(hash.verify(CORRECTA.toCharArray(), null));

        assertEquals(0, llamadasAPbkdf2.get());
        assertEquals(0, cache.cantidad());
    }

    @Test
    void registrarSinContrasenaOSinHashNoGuardaNada() {
        // Defensa propia de la cache: no depende de que el que llama ya lo haya filtrado.
        cache.registrar(null, HASH);
        cache.registrar(CORRECTA, null);

        assertEquals(0, cache.cantidad());
    }

    @Test
    void conPbkdf2RealUnaContrasenaGeneradaSeVerificaSeRecuerdaYUnaIncorrectaNo() throws Exception {
        // El camino de produccion (constructor por defecto) tiene que usar la
        // cache: si no, cada pedido vuelve a pagar PBKDF2.
        HashDeContrasena real = new HashDeContrasena();
        String guardado = real.generate(CORRECTA.toCharArray());

        assertTrue(real.verify(CORRECTA.toCharArray(), guardado));
        assertEquals(1, cacheDe(real).cantidad(), "la verificacion exitosa queda en cache");
        assertTrue(real.verify(CORRECTA.toCharArray(), guardado));
        assertFalse(real.verify("incorrecta".toCharArray(), guardado));
        assertEquals(1, cacheDe(real).cantidad(), "la incorrecta no entra");
    }

    // ---- Ayudas -----------------------------------------------------------

    private static CacheDeVerificaciones cacheDe(HashDeContrasena hash) throws Exception {
        Field campo = HashDeContrasena.class.getDeclaredField("verificadas");
        campo.setAccessible(true);
        return (CacheDeVerificaciones) campo.get(hash);
    }

    private Map<String, Instant> entradas() throws Exception {
        return entradas(cache);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Instant> entradas(CacheDeVerificaciones cache) throws Exception {
        Field campo = CacheDeVerificaciones.class.getDeclaredField("verificadas");
        campo.setAccessible(true);
        return (Map<String, Instant>) campo.get(cache);
    }

    /** Reloj que avanza solo cuando el test lo pide. */
    private static final class RelojAjustable extends Clock {
        private Instant ahora;

        RelojAjustable(Instant inicio) {
            this.ahora = inicio;
        }

        void avanzar(Duration cuanto) {
            ahora = ahora.plus(cuanto);
        }

        @Override
        public Instant instant() {
            return ahora;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }
    }
}
