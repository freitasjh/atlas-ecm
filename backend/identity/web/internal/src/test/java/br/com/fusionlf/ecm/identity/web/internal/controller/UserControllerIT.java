package br.com.fusionlf.ecm.identity.web.internal.controller;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.UserService;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserSaveDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserUpdateDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UserControllerIT {

    @Mock
    private UserService userService;

    private MockMvc mockMvc;

    private ObjectMapper objectMapper;

    @RestControllerAdvice
    static class GlobalExceptionHandler {

        @ExceptionHandler(BaseException.class)
        public ResponseEntity<?> handleBase(BaseException ex) {
            HttpStatus status = ex.getHttpStatus() != null ? ex.getHttpStatus() : HttpStatus.INTERNAL_SERVER_ERROR;
            return ResponseEntity.status(status).body(java.util.Map.of("message", ex.getMessage(), "status", status.value()));
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        public ResponseEntity<?> handleValidation(MethodArgumentNotValidException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(java.util.Map.of("message", "validation error"));
        }

        @ExceptionHandler(ConstraintViolationException.class)
        public ResponseEntity<?> handleConstraint(ConstraintViolationException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(java.util.Map.of("message", ex.getMessage()));
        }
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        objectMapper.disable(com.fasterxml.jackson.databind.SerializationFeature.FAIL_ON_EMPTY_BEANS);
        com.fasterxml.jackson.databind.module.SimpleModule pageModule = new com.fasterxml.jackson.databind.module.SimpleModule();
        pageModule.addSerializer(Page.class, new com.fasterxml.jackson.databind.JsonSerializer<Page>() {
            @Override
            public void serialize(Page value, com.fasterxml.jackson.core.JsonGenerator gen,
                                  com.fasterxml.jackson.databind.SerializerProvider serializers) throws java.io.IOException {
                gen.writeStartObject();
                gen.writeObjectField("content", value.getContent());
                gen.writeNumberField("totalElements", value.getTotalElements());
                gen.writeEndObject();
            }
        });
        objectMapper.registerModule(pageModule);

        UserController controller = new UserController(userService);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(converter)
                .setCustomArgumentResolvers(new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .build();
    }

    private UserSaveDTO validSaveDTO() {
        UserSaveDTO dto = new UserSaveDTO();
        dto.setName("Foo Bar");
        dto.setEmail("foo@example.com");
        dto.setUsername("foobar");
        dto.setPassword("Secret123");
        return dto;
    }

    private UserUpdateDTO validUpdateDTO() {
        UserUpdateDTO dto = new UserUpdateDTO();
        dto.setName("Foo Bar");
        dto.setUsername("foobar");
        return dto;
    }

    private User fakeDomain(UUID id) {
        User user = new User();
        user.setId(id);
        user.setEmail(Email.of("foo@example.com"));
        user.setName("Foo Bar");
        user.setUsername("foobar");
        user.setGlobalStatus(UserStatus.ACTIVE);
        return user;
    }

    @Test
    @DisplayName("POST /internal/users -> 201 created")
    void whenCreate_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(userService).create(any(User.class), any(String.class));

        mockMvc.perform(post("/internal/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSaveDTO())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.email").value("foo@example.com"));
    }

    @Test
    @DisplayName("POST /internal/users duplicate -> 409")
    void whenCreateDuplicate_thenReturn409() throws Exception {
        UserController dupController = new UserController(new UserService() {
            public User create(User u, String p) {
                throw new UserAlreadyExistsException("foo@example.com", null);
            }

            public User findById(UUID x) {
                throw new br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException();
            }

            public User findByEmail(String e) {
                throw new br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException();
            }

            public org.springframework.data.domain.Page<User> findAll(String s, UserStatus st, org.springframework.data.domain.Pageable p) {
                return org.springframework.data.domain.Page.empty();
            }

            public User update(UUID x, String n, String u) {
                return null;
            }

            public void blockGlobal(UUID x, String r) {
            }

            public void unblockGlobal(UUID x) {
            }
        });
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);
        MockMvc dupMvc = MockMvcBuilders.standaloneSetup(dupController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(converter)
                .build();

        dupMvc.perform(post("/internal/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSaveDTO())))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("POST /internal/users invalid email -> 400")
    void whenCreateInvalid_thenReturn400() throws Exception {
        UserSaveDTO dto = validSaveDTO();
        dto.setEmail("not-an-email");

        mockMvc.perform(post("/internal/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /internal/users/{id} -> 200")
    void whenFindById_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(userService).findById(id);

        mockMvc.perform(get("/internal/users/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    @DisplayName("GET /internal/users/{id} missing -> 404")
    void whenFindByIdMissing_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();

        UserController missing = new UserController(new UserService() {
            public User create(User u, String p) {
                return null;
            }

            public User findById(UUID x) {
                throw new UserNotFoundException();
            }

            public User findByEmail(String e) {
                throw new UserNotFoundException();
            }

            public org.springframework.data.domain.Page<User> findAll(String s, UserStatus st, org.springframework.data.domain.Pageable p) {
                return org.springframework.data.domain.Page.empty();
            }

            public User update(UUID x, String n, String u) {
                return null;
            }

            public void blockGlobal(UUID x, String r) {
            }

            public void unblockGlobal(UUID x) {
            }
        });
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);
        MockMvc missingMvc = MockMvcBuilders.standaloneSetup(missing)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(converter)
                .build();

        missingMvc.perform(get("/internal/users/" + id))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /internal/users/filter -> 200 paginated")
    void whenFilter_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Page<User> page = new PageImpl<>(List.of(fakeDomain(id)));
        doReturn(page).when(userService).findAll(any(), any(), any());

        mockMvc.perform(get("/internal/users/filter").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()));
    }

    @Test
    @DisplayName("PUT /internal/users/{id} -> 200")
    void whenUpdate_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(userService).update(any(), any(), any());

        mockMvc.perform(put("/internal/users/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validUpdateDTO())))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /internal/users/{id}/block-global -> 204")
    void whenBlockGlobal_thenReturn204() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(post("/internal/users/" + id + "/block-global")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());
    }
}
