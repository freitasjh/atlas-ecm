package br.com.fusionlf.atlas.ecm.impl.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

class TenantResourceNotFoundExceptionTest {

    @Test
    void whenCreated_thenCarries404() {
        TenantResourceNotFoundException exception = new TenantResourceNotFoundException("not found");

        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exception.getMessage()).isEqualTo("not found");
    }

    @Test
    void whenCreatedWithoutMessage_thenDefaultMessage() {
        TenantResourceNotFoundException exception = new TenantResourceNotFoundException();

        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exception.getMessage()).isEqualTo("Resource not found");
    }
}
