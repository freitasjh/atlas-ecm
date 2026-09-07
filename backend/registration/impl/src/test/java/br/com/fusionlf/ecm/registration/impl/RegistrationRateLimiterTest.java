package br.com.fusionlf.ecm.registration.impl;

import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RegistrationRateLimiterTest {

    private RegistrationRateLimiter limiter;

    @BeforeEach
    void setUp() {
        limiter = new RegistrationRateLimiter();
    }

    @Test
    void whenCheckAllowed_withinLimit_thenOk() {
        for (int i = 0; i < 5; i++) {
            limiter.checkAllowed("10.0.0.1");
        }
        assertThat(limiter.allow("10.0.0.2")).isTrue();
    }

    @Test
    void whenCheckAllowed_sixthInWindow_thenThrow429WithRetryAfter60() {
        for (int i = 0; i < 5; i++) {
            limiter.checkAllowed("10.0.0.1");
        }
        assertThatThrownBy(() -> limiter.checkAllowed("10.0.0.1"))
                .isInstanceOf(TooManyRequestsException.class)
                .satisfies(e -> assertThat(((TooManyRequestsException) e).getRetryAfterSeconds()).isEqualTo(60L));
    }

    @Test
    void whenAllow_exceeded_thenReturnFalse() {
        for (int i = 0; i < 5; i++) {
            limiter.checkAllowed("10.0.0.9");
        }
        assertThat(limiter.allow("10.0.0.9")).isFalse();
    }

    @Test
    void whenClear_thenWindowResets() {
        for (int i = 0; i < 5; i++) {
            limiter.checkAllowed("10.0.0.7");
        }
        limiter.clear();
        limiter.checkAllowed("10.0.0.7");
        assertThat(limiter.allow("10.0.0.7")).isTrue();
    }

    @Test
    void whenCheckAllowed_differentIps_thenIsolatedBuckets() {
        for (int i = 0; i < 5; i++) {
            limiter.checkAllowed("10.0.0.1");
        }
        limiter.checkAllowed("10.0.0.2");
        assertThat(limiter.allow("10.0.0.2")).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void whenEvictExpired_withStaleWindow_thenRemoved() throws Exception {
        limiter.checkAllowed("10.0.0.99");
        java.lang.reflect.Field bucketsField = RegistrationRateLimiter.class.getDeclaredField("buckets");
        bucketsField.setAccessible(true);
        java.util.concurrent.ConcurrentHashMap<String, Object> buckets =
                (java.util.concurrent.ConcurrentHashMap<String, Object>) bucketsField.get(limiter);
        java.lang.reflect.Constructor<?> ctor =
                Class.forName("br.com.fusionlf.ecm.registration.impl.RegistrationRateLimiter$Window")
                        .getDeclaredConstructor(long.class);
        ctor.setAccessible(true);
        Object stale = ctor.newInstance(System.currentTimeMillis() - 120_000L);
        buckets.put("spoofed-ip", stale);
        int before = limiter.size();

        limiter.evictExpired();

        assertThat(limiter.size()).isLessThan(before);
        assertThat(buckets).doesNotContainKey("spoofed-ip");
    }

    @Test
    void whenEvictExpired_withFreshWindow_thenKept() {
        limiter.checkAllowed("10.0.0.50");

        limiter.evictExpired();

        assertThat(limiter.size()).isEqualTo(1);
    }
}
