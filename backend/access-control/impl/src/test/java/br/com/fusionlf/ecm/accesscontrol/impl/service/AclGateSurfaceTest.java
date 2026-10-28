package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class AclGateSurfaceTest {

    /**
     * ADENDO-03 (element 1) adds exactly one operation to the frozen surface:
     * {@code loadIncludingDeletedTarget}. The contract stays closed — any further addition must
     * fail here.
     *
     * <p>F-2 (Batch 4 debt): the key is {@code name/arity}, not the bare name. ADENDO-03 §8.1(5)
     * forbids moving the inheritance decision out of the gate through a
     * {@code load(..., boolean targetInherits)} parameter, and a name-only key would let exactly
     * that overload pass as "load". The arity is part of the contract, so it is part of the key.</p>
     */
    private static final Set<String> CONTRACT_METHODS = Set.of(
            "load/4", "require/5", "resolvePage/4", "filter/4", "loadIncludingDeletedTarget/4");

    @Test
    void whenAclGateSurfaceEnumerated_thenOnlyDeclaredPublicOperationsExist() {
        Set<String> actual = surfaceKeys(AclGate.class);

        assertThat(actual).isEqualTo(CONTRACT_METHODS);
    }

    @Test
    void whenLegacySynonymAdded_thenSurfaceContractFails() {
        Set<String> synonyms = Set.of("resolve", "effective", "has", "resolveBatch", "effectiveLevels");
        Set<String> actual = surfaceKeys(AclGate.class);

        assertThat(actual).isEqualTo(CONTRACT_METHODS);
        assertThat(actual).noneMatch(key -> synonyms.contains(nameOf(key)));
    }

    @Test
    @DisplayName("F-2: the surface key carries the arity, so an overload cannot hide behind the name")
    void whenOverloadAdded_thenSurfaceKeyDistinguishesIt() {
        Set<String> keys = surfaceKeys(OverloadedSample.class);

        assertThat(keys).containsExactlyInAnyOrder("load/1", "load/2");
        assertThat(keys).doesNotContain("load");
    }

    @Test
    void whenImplementationSurfaceEnumerated_thenOnlyDeclaredPublicOperationsExist() {
        Set<String> actual = surfaceKeys(AclGateImpl.class);

        assertThat(actual).isEqualTo(CONTRACT_METHODS);
    }

    @Test
    void whenLegacyNodePermissionServiceIsLoaded_thenNoPublicOperationsExist() throws Exception {
        Class<?> legacy = Class.forName(
                "br.com.fusionlf.ecm.accesscontrol.api.service.NodePermissionService");

        Set<String> publicMethods = Arrays.stream(legacy.getMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertThat(publicMethods).isEmpty();
    }

    @Test
    void whenLegacyImplementationIsLoaded_thenNoPublicOperationsExist() {
        Set<String> actual = Arrays.stream(NodePermissionServiceImpl.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertThat(actual).isEmpty();
    }

    /**
     * Surface key: {@code name/arity}. Two overloads of the same name are two different entries,
     * so the closed set cannot be satisfied by a method that merely shares a name with a frozen one.
     */
    private static Set<String> surfaceKeys(Class<?> type) {
        return Arrays.stream(type.getMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> method.getDeclaringClass() != Object.class)
                .map(AclGateSurfaceTest::key)
                .collect(Collectors.toSet());
    }

    private static String key(Method method) {
        return method.getName() + "/" + method.getParameterCount();
    }

    private static String nameOf(String key) {
        return key.substring(0, key.indexOf('/'));
    }

    /**
     * Sample whose only purpose is to prove the key distinguishes overloads. ADENDO-03 §8.1(5)
     * forbids the {@code load(..., boolean)} shape on the real gate; the point here is that the
     * closed-set assertion would notice it.
     */
    private interface OverloadedSample {
        void load(int value);

        void load(int value, boolean inherit);
    }
}
