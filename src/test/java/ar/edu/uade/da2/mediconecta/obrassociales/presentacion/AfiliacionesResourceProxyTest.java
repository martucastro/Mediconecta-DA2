package ar.edu.uade.da2.mediconecta.obrassociales.presentacion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

import org.junit.jupiter.api.Test;

/** El proxy del alcance de request necesita un constructor sin argumentos no privado. */
class AfiliacionesResourceProxyTest {

    @Test
    void tieneElConstructorSinArgumentosQuePideElProxy() throws Exception {
        Constructor<AfiliacionesResource> constructor = AfiliacionesResource.class.getDeclaredConstructor();

        assertFalse(Modifier.isPrivate(constructor.getModifiers()));
        assertNotNull(constructor.newInstance());
    }
}
