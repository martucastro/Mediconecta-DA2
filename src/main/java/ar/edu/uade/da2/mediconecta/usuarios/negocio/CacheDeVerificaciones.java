package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Credenciales que ya pasaron PBKDF2, recordadas unos minutos (SCRUM-152).
 *
 * Sin sesion ni token, cada pedido con Basic verificaba la contrasena con
 * PBKDF2 de 120.000 iteraciones: es lo que limitaba la prueba de carga (p95 de
 * 1074 ms con 50 usuarios en un nodo). Con esta cache, PBKDF2 corre una vez por
 * usuario cada VIDA y los demas pedidos cuestan un HMAC.
 *
 * Que se guarda y por que es seguro:
 * - Solo verificaciones EXITOSAS. Un intento fallido nunca entra, asi que la
 *   fuerza bruta sigue pagando PBKDF2 completo, y el LimitadorDeIntentos sigue
 *   contando los fallos igual que antes.
 * - Ni la contrasena ni el hash: la clave es un HMAC-SHA-256 del hash guardado
 *   y la contrasena, con una clave aleatoria que existe solo en memoria y
 *   cambia en cada arranque. Si alguien obtuviera el mapa, no puede probar
 *   contrasenas contra el sin esa clave.
 * - El hash guardado es parte de la clave: al cambiar la contrasena cambia el
 *   hash, y la entrada vieja ya no coincide con nada. No hace falta invalidar.
 * - Vence a los VIDA minutos de verificar, aunque se siga usando: cada tanto la
 *   contrasena vuelve a pasar por PBKDF2. Una contrasena cambiada no sigue
 *   valiendo mientras tanto: el identity store relee el hash en cada pedido, y
 *   con el hash nuevo la entrada vieja no coincide.
 *
 * Por instancia y en memoria: con varios nodos, cada uno verifica una vez por
 * usuario.
 */
final class CacheDeVerificaciones {

    static final Duration VIDA = Duration.ofMinutes(5);
    static final int MAXIMO_DE_ENTRADAS = 10_000;

    private static final String HMAC = "HmacSHA256";

    private final Map<String, Instant> verificadas = new ConcurrentHashMap<>();
    private final SecretKeySpec clave;
    private final Clock reloj;

    CacheDeVerificaciones() {
        this(Clock.systemUTC());
    }

    CacheDeVerificaciones(Clock reloj) {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        this.clave = new SecretKeySpec(bytes, HMAC);
        this.reloj = reloj;
    }

    /** true si esta contrasena ya se verifico contra este hash y no vencio. */
    boolean estaVerificada(String contrasena, String hashGuardado) {
        if (contrasena == null || hashGuardado == null) {
            return false;
        }
        String huella = huella(contrasena, hashGuardado);
        Instant vence = verificadas.get(huella);
        if (vence == null) {
            return false;
        }
        if (vence.isAfter(reloj.instant())) {
            return true;
        }
        verificadas.remove(huella, vence);
        return false;
    }

    /** Registra una verificacion exitosa con PBKDF2. Nunca llamarlo con una fallida. */
    void registrar(String contrasena, String hashGuardado) {
        if (contrasena == null || hashGuardado == null) {
            return;
        }
        if (verificadas.size() >= MAXIMO_DE_ENTRADAS) {
            Instant ahora = reloj.instant();
            verificadas.values().removeIf(vence -> !vence.isAfter(ahora));
            // Si todas siguen vigentes, se empieza de cero: el costo es volver a
            // verificar con PBKDF2, nunca aceptar algo que no se verifico.
            if (verificadas.size() >= MAXIMO_DE_ENTRADAS) {
                verificadas.clear();
            }
        }
        verificadas.put(huella(contrasena, hashGuardado), reloj.instant().plus(VIDA));
    }

    int cantidad() {
        return verificadas.size();
    }

    // Mac no es thread-safe: una instancia por llamada (cuesta microsegundos).
    private String huella(String contrasena, String hashGuardado) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(clave);
            mac.update(hashGuardado.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0);
            return Base64.getEncoder().encodeToString(mac.doFinal(contrasena.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            // Toda JVM trae HmacSHA256.
            throw new IllegalStateException(e);
        }
    }
}
