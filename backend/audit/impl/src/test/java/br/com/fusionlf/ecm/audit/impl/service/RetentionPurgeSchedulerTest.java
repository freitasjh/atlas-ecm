package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;

/**
 * Unit gate for {@link RetentionPurgeScheduler} (RT-007, SPEC section 8.1
 * RF-10): the {@code enabled} gate plus the frozen {@code fixedDelayString}.
 * The service is exercised directly in ITS tests — never a clock wait here.
 */
@ExtendWith(MockitoExtension.class)
class RetentionPurgeSchedulerTest {

    @Mock
    private RetentionPurgeService purgeService;

    @Test
    @DisplayName("disabled scheduler never delegates")
    void disabledNeverDelegates() {
        new RetentionPurgeScheduler(purgeService, false).runScheduled();
        verifyNoInteractions(purgeService);
    }

    @Test
    @DisplayName("enabled scheduler delegates exactly once per tick")
    void enabledDelegates() {
        new RetentionPurgeScheduler(purgeService, true).runScheduled();
        verify(purgeService).runScheduledOnce();
    }

    @Test
    @DisplayName("tick carries the frozen fixedDelayString")
    void fixedDelayFrozen() throws Exception {
        Method method = RetentionPurgeScheduler.class.getDeclaredMethod("runScheduled");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.fixedDelayString()).isEqualTo("${atlas.retention.poll-interval-ms:3600000}");
    }
}
