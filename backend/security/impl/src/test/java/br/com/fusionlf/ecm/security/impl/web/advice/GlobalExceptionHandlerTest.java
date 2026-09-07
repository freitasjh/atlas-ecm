package br.com.fusionlf.ecm.security.impl.web.advice;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    public static class ValidInput {
        @NotBlank(message = "name is required")
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    @RestController
    @RequestMapping("/test-errors")
    static class StubController {

        @PostMapping("/rate")
        public String rate() {
            throw new TooManyRequestsException("Too many registration attempts", 60);
        }

        @PostMapping("/locked")
        public String locked() {
            throw new AccountLockedException(900);
        }

        @PostMapping("/domain")
        public String domain() {
            throw new DomainException("Document is required");
        }

        @PostMapping("/not-found")
        public String notFound() {
            throw new ObjectNotFoundException("Company not found: x");
        }

        @PostMapping("/validated")
        public String validated(@Valid @RequestBody ValidInput input) {
            return "ok:" + input.getName();
        }
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(converter)
                .build();
    }

    @Test
    void whenTooManyRequests_then429WithRetryAfterHeaderAndBody() throws Exception {
        mockMvc.perform(post("/test-errors/rate"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.message").value("Too many registration attempts"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));
    }

    @Test
    void whenAccountLocked_then423WithRetryAfterHeaderAndBody() throws Exception {
        mockMvc.perform(post("/test-errors/locked"))
                .andExpect(status().isLocked())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.status").value(423))
                .andExpect(jsonPath("$.retryAfterSeconds").value(900));
    }

    @Test
    void whenDomainException_then400WithMessagePreserved() throws Exception {
        mockMvc.perform(post("/test-errors/domain"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Document is required"))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void whenNotFound_then404() throws Exception {
        mockMvc.perform(post("/test-errors/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Company not found: x"));
    }

    @Test
    void whenValidationFails_then400WithFieldMessage() throws Exception {
        mockMvc.perform(post("/test-errors/validated")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ValidInput())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }
}
