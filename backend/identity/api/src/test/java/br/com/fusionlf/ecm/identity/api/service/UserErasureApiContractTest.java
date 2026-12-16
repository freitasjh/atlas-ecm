package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.identity.api.exception.ErasureHashMismatchException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureIpPartialException;
import br.com.fusionlf.ecm.identity.api.exception.ErasureRunNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.SameAdminException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LG-002 contract pin (SPEC §6.2/§6.4.1): the port's return records carry no
 * original PII, {@code execute} never takes a userId, and the typed exceptions
 * map to the frozen HTTP statuses/codes.
 */
class UserErasureApiContractTest {

    @Test
    @DisplayName("return records expose no original email/name/username/password")
    void whenReturnRecordsInspected_thenNoPiiComponents() {
        assertNoPii(ErasurePreview.class.getRecordComponents());
        assertNoPii(ErasureResult.class.getRecordComponents());
    }

    @Test
    @DisplayName("requestErasure(userId, requestedBy) and execute(runId, confirmedBy)")
    void whenPortMethodsInspected_thenFrozenSignatures() throws Exception {
        assertThat(UserErasureService.class.getMethod("requestErasure", UUID.class, UUID.class))
                .isNotNull();
        assertThat(UserErasureService.class.getMethod("execute", UUID.class, UUID.class))
                .isNotNull();
        assertThat(Arrays.stream(UserErasureService.class.getMethod("execute", UUID.class, UUID.class)
                        .getParameterTypes()))
                .containsExactly(UUID.class, UUID.class);
    }

    @Test
    @DisplayName("typed exceptions carry frozen HTTP status and code")
    void whenExceptionsInspected_thenFrozenStatusAndCode() {
        assertThat(new ErasureRunNotFoundException().getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(new SameAdminException().getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(new SameAdminException().getCode()).isEqualTo("SAME_ADMIN");
        assertThat(new ErasureHashMismatchException().getHttpStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(new ErasureHashMismatchException().getCode()).isEqualTo("HASH_MISMATCH");
        assertThat(new ErasureIpPartialException(4L).getHttpStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(new ErasureIpPartialException(4L).getCode()).isEqualTo("ERASURE_IP_PARTIAL");
        assertThat(new ErasureIpPartialException(4L).getErasedSoFar()).isEqualTo(4L);
    }

    private static void assertNoPii(RecordComponent[] components) {
        assertThat(components).isNotEmpty();
        assertThat(Arrays.stream(components).map(RecordComponent::getName))
                .noneMatch(name -> name.toLowerCase().matches(".*(email|username|password|name).*"));
    }
}
