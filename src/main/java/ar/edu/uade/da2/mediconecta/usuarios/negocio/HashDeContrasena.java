package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import java.util.Map;
import java.util.function.BiPredicate;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.security.enterprise.identitystore.PasswordHash;

/**
 * Adaptador entre el esquema de hash de MediConecta (PasswordUtil, PBKDF2 con
 * salt por usuario) y el contrato PasswordHash que espera Jakarta Security.
 *
 * Sin esta clase el identity store validaria con su implementacion Pbkdf2 por
 * defecto, que usa un formato de almacenamiento propio y distinto del nuestro,
 * asi que ninguna de las contrasenas ya guardadas en la tabla usuarios podria
 * verificarse. Delegar en PasswordUtil deja un unico lugar donde se decide como
 * se derivan y comparan las contrasenas: si manana sube el costo de iteraciones
 * o cambia el algoritmo, no hay una segunda copia de esa regla que actualizar.
 *
 * El identity store llama a verify en cada pedido con Basic. Las verificaciones
 * exitosas se recuerdan unos minutos en CacheDeVerificaciones (SCRUM-152), asi
 * PBKDF2 corre una vez por usuario cada tanto y no en cada pedido.
 */
@ApplicationScoped
public class HashDeContrasena implements PasswordHash {

    private final CacheDeVerificaciones verificadas;
    private final BiPredicate<String, String> pbkdf2;

    public HashDeContrasena() {
        this(new CacheDeVerificaciones(), PasswordUtil::verificar);
    }

    // Los tests reemplazan PBKDF2 por un verificador que cuenta las llamadas.
    HashDeContrasena(CacheDeVerificaciones verificadas, BiPredicate<String, String> pbkdf2) {
        this.verificadas = verificadas;
        this.pbkdf2 = pbkdf2;
    }

    @Override
    public void initialize(Map<String, String> parameters) {
        // Sin parametros configurables: el algoritmo lo define PasswordUtil.
    }

    @Override
    public String generate(char[] contrasena) {
        return PasswordUtil.hash(new String(contrasena));
    }

    @Override
    public boolean verify(char[] contrasena, String hashGuardado) {
        // Sin contrasena o sin hash guardado no hay nada que verificar: se
        // rechaza sin pasar por PBKDF2 ni por la cache.
        if (contrasena == null || hashGuardado == null) {
            return false;
        }
        String plana = new String(contrasena);
        if (verificadas.estaVerificada(plana, hashGuardado)) {
            return true;
        }
        boolean valida = pbkdf2.test(plana, hashGuardado);
        // Solo las exitosas: un intento fallido tiene que pagar PBKDF2 siempre.
        if (valida) {
            verificadas.registrar(plana, hashGuardado);
        }
        return valida;
    }
}
