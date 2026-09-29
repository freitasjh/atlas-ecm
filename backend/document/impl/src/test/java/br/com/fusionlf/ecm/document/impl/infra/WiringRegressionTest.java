package br.com.fusionlf.ecm.document.impl.infra;

import br.com.fusionlf.ecm.document.impl.infra.storage.LocalFileSystemContentStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.lang.reflect.Constructor;

import static org.assertj.core.api.Assertions.assertThat;

class WiringRegressionTest {

    @Test
    @DisplayName("BUG-002 storage primary ctor is @Autowired (2 ctors present)")
    void whenStorageHasTwoCtors_thenPrimaryIsAutowired() {
        Constructor<?>[] ctors = LocalFileSystemContentStorage.class.getDeclaredConstructors();
        assertThat(ctors.length).isGreaterThanOrEqualTo(2);
        boolean primaryAutowired = false;
        for (Constructor<?> c : ctors) {
            if (c.isAnnotationPresent(Autowired.class)) {
                primaryAutowired = true;
            }
        }
        assertThat(primaryAutowired).isTrue();
    }
}
