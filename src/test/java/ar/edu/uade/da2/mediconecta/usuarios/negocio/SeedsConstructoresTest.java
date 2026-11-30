package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

import org.junit.jupiter.api.Test;

/** La vista sin interfaz del EJB es un proxy: necesita un constructor sin argumentos no privado. */
class SeedsConstructoresTest {

    @Test
    void elSeedTieneElConstructorSinArgumentosQuePideElProxy() throws Exception {
        Constructor<SeedDeUsuariosIniciales> constructor = SeedDeUsuariosIniciales.class.getDeclaredConstructor();

        assertFalse(Modifier.isPrivate(constructor.getModifiers()));
        assertNotNull(constructor.newInstance());
    }
}
