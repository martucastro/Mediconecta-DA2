package ar.edu.uade.da2.mediconecta.ia.presentacion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

import org.junit.jupiter.api.Test;

/** El proxy del alcance de request necesita un constructor sin argumentos no privado. */
class IAResourceProxyTest {

    @Test
    void tieneElConstructorSinArgumentosQuePideElProxy() throws Exception {
        Constructor<IAResource> constructor = IAResource.class.getDeclaredConstructor();

        assertFalse(Modifier.isPrivate(constructor.getModifiers()));
        assertNotNull(constructor.newInstance());
    }
}
