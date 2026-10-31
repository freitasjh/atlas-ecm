package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.exception.FieldKeyExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeCodeExistsException;
import br.com.fusionlf.ecm.metadata.api.exception.TypeInUseException;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import br.com.fusionlf.ecm.metadata.web.internal.dto.DocumentTypeSaveDTO;
import br.com.fusionlf.ecm.metadata.web.internal.dto.FieldSaveDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-12): real context + filter chain.
 */
class DocumentTypeControllerIT extends AbstractIT {

    @MockitoBean
    private DocumentTypeService typeService;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private DocumentType fakeDomain(UUID id) {
        DocumentType type = new DocumentType();
        type.setId(id);
        type.setCompanyId(UUID.randomUUID());
        type.setCode("CONTRATO");
        type.setName("Contrato");
        type.setDescription("Tipo contrato");
        type.setStatus(DocumentTypeStatus.ACTIVE);
        type.setFieldCount(1L);
        type.setCreatedBy(UUID.randomUUID());
        type.setCreatedAt(LocalDateTime.now());
        return type;
    }

    private DocumentTypeSaveDTO validSave() {
        DocumentTypeSaveDTO dto = new DocumentTypeSaveDTO();
        dto.setCode("contrato");
        dto.setName("Contrato");
        dto.setDescription("Tipo contrato");
        return dto;
    }

    private FieldSaveDTO validField() {
        FieldSaveDTO dto = new FieldSaveDTO();
        dto.setKey("data-assinatura");
        dto.setLabel("Data assinatura");
        dto.setFieldType(MetadataFieldType.DATE);
        dto.setRequired(true);
        return dto;
    }

    private static final UUID LOOKUP_TYPE = UUID.fromString("66666666-6666-4666-8666-666666666666");

    private MetadataDefinition fakeRichField(UUID typeId) {
        MetadataDefinition field = fakeField(typeId);
        field.setFieldType(MetadataFieldType.TEXT);
        field.setMulti(true);
        field.setOrdinal(10);
        field.setGroupKey("IDENTIFICACAO");
        field.setSearchable(true);
        field.setLookupTypeId(LOOKUP_TYPE);
        field.setValueRules(java.util.Map.of("regex", "^[0-9]{11}$"));
        return field;
    }

    private MetadataDefinition fakeField(UUID typeId) {
        MetadataDefinition field = new MetadataDefinition();
        field.setId(UUID.randomUUID());
        field.setDocumentTypeId(typeId);
        field.setKey("DATA_ASSINATURA");
        field.setLabel("Data assinatura");
        field.setFieldType(MetadataFieldType.DATE);
        field.setRequired(true);
        field.setCreatedAt(LocalDateTime.now());
        return field;
    }

    @Test
    @DisplayName("POST /internal/types valid -> 201")
    void whenCreateValid_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(typeService).create(any(DocumentType.class));

        mockMvc.perform(post("/internal/types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSave())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.code").value("CONTRATO"));
    }

    @Test
    @DisplayName("POST /internal/types blank name -> 400")
    void whenCreateBlankName_thenReturn400() throws Exception {
        DocumentTypeSaveDTO dto = validSave();
        dto.setName(" ");

        mockMvc.perform(post("/internal/types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /internal/types duplicate code -> 409")
    void whenCreateDuplicateCode_thenReturn409() throws Exception {
        doThrow(new TypeCodeExistsException("Type code already exists: CONTRATO"))
                .when(typeService).create(any(DocumentType.class));

        mockMvc.perform(post("/internal/types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validSave())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("GET /internal/types/{id} found -> 200")
    void whenFindById_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(typeService).findById(id);

        mockMvc.perform(get("/internal/types/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    /**
     * RNF-MR-02(b) / SPEC §4.2 — contrato aditivo: cada item de {@code fields[]} carrega as 6
     * chaves novas, e as antigas continuam exatamente onde estavam.
     */
    @Test
    @DisplayName("GET /internal/types/{id} -> each fields[] item carries the 6 new keys (additive)")
    void whenFindById_thenFieldsCarryTheSixNewKeys() throws Exception {
        UUID id = UUID.randomUUID();
        DocumentType type = fakeDomain(id);
        type.setFields(List.of(fakeRichField(id)));
        doReturn(type).when(typeService).findById(id);

        mockMvc.perform(get("/internal/types/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields[0].key").value("DATA_ASSINATURA"))
                .andExpect(jsonPath("$.fields[0].required").value(true))
                .andExpect(jsonPath("$.fields[0].multi").value(true))
                .andExpect(jsonPath("$.fields[0].ordinal").value(10))
                .andExpect(jsonPath("$.fields[0].groupKey").value("IDENTIFICACAO"))
                .andExpect(jsonPath("$.fields[0].searchable").value(true))
                .andExpect(jsonPath("$.fields[0].lookupTypeId").value(LOOKUP_TYPE.toString()))
                .andExpect(jsonPath("$.fields[0].valueRules.regex").value("^[0-9]{11}$"));
    }

    @Test
    @DisplayName("PUT /internal/types/{id}/fields/{key} with the 4 new fields -> 200 + 6 keys")
    void whenPutFieldValid_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        MetadataDefinition updated = fakeRichField(id);
        doReturn(updated).when(typeService).updateField(any(), any(), any());

        String body = "{\"key\":\"data-assinatura\",\"label\":\"Data assinatura\","
                + "\"fieldType\":\"DATE\",\"required\":true,\"multi\":true,\"searchable\":true,"
                + "\"ordinal\":10,\"groupKey\":\"IDENTIFICACAO\",\"valueRules\":{}}";

        mockMvc.perform(put("/internal/types/" + id + "/fields/DATA_ASSINATURA")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value("DATA_ASSINATURA"))
                .andExpect(jsonPath("$.multi").value(true))
                .andExpect(jsonPath("$.ordinal").value(10))
                .andExpect(jsonPath("$.groupKey").value("IDENTIFICACAO"))
                .andExpect(jsonPath("$.searchable").value(true))
                .andExpect(jsonPath("$.valueRules").isMap());
    }

    /**
     * BE-28 failure mode: sem {@code @Validated(Update.class)} o {@code PUT} vira mutacao
     * silenciosa. A assercao que discrimina e {@code verifyNoInteractions} — a recusa acontece
     * <b>antes</b> de qualquer chamada ao servico.
     */
    @Test
    @DisplayName("PUT /internal/types/{id}/fields/{key} without multi -> 400 before the service")
    void whenPutFieldWithoutMulti_then400WithoutServiceInteraction() throws Exception {
        UUID id = UUID.randomUUID();

        String body = "{\"key\":\"DATA_ASSINATURA\",\"label\":\"Data assinatura\","
                + "\"fieldType\":\"DATE\",\"searchable\":true,\"ordinal\":10,\"valueRules\":{}}";

        mockMvc.perform(put("/internal/types/" + id + "/fields/DATA_ASSINATURA")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        org.mockito.Mockito.verifyNoInteractions(typeService);
    }

    @Test
    @DisplayName("GET /internal/types/{id} cross-tenant -> 404")
    void whenFindCrossTenant_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Document type not found: " + id))
                .when(typeService).findById(id);

        mockMvc.perform(get("/internal/types/" + id))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /internal/types/filter -> 200 paginated")
    void whenFilter_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        Page<DocumentType> page = new PageImpl<>(List.of(fakeDomain(id)));
        doReturn(page).when(typeService).filter(any(), any(Pageable.class));

        mockMvc.perform(get("/internal/types/filter").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()));
    }

    @Test
    @DisplayName("GET /internal/types/filter size=500 -> clamped 100")
    void whenFilterOversize_thenClamp100() throws Exception {
        Page<DocumentType> page = new PageImpl<>(List.of());
        doReturn(page).when(typeService).filter(any(), any(Pageable.class));

        mockMvc.perform(get("/internal/types/filter").param("size", "500"))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        org.mockito.Mockito.verify(typeService).filter(any(), captor.capture());
        assertThat(captor.getValue().getPageSize()).isEqualTo(100);
    }

    @Test
    @DisplayName("PUT /internal/types/{id} valid -> 200")
    void whenUpdateValid_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDomain(id)).when(typeService).update(any(UUID.class), any(DocumentType.class));

        mockMvc.perform(put("/internal/types/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Contrato Novo\",\"description\":\"upd\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    @DisplayName("PUT /internal/types/{id} with code -> 400 IMMUTABLE")
    void whenUpdateWithCode_thenReturn400() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(put("/internal/types/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Contrato\",\"code\":\"OUTRO\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PATCH /internal/types/{id}/status BLOCKED -> 200")
    void whenPatchStatus_thenReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        DocumentType blocked = fakeDomain(id);
        blocked.setStatus(DocumentTypeStatus.BLOCKED);
        doReturn(blocked).when(typeService).patchStatus(id, DocumentTypeStatus.BLOCKED);

        mockMvc.perform(patch("/internal/types/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
    }

    @Test
    @DisplayName("DELETE /internal/types/{id} free -> 204")
    void whenDeleteFree_thenReturn204() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/internal/types/" + id))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /internal/types/{id} in use -> 409 with documentCount")
    void whenDeleteInUse_thenReturn409WithCount() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new TypeInUseException("Type is in use by 4 document(s)", 4L))
                .when(typeService).delete(id);

        mockMvc.perform(delete("/internal/types/" + id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.documentCount").value(4));
    }

    @Test
    @DisplayName("POST /internal/types/{id}/fields valid -> 201")
    void whenAddFieldValid_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeField(id)).when(typeService).addField(any(UUID.class), any(MetadataDefinition.class));

        mockMvc.perform(post("/internal/types/" + id + "/fields")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validField())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("DATA_ASSINATURA"));
    }

    @Test
    @DisplayName("POST /internal/types/{id}/fields duplicate key -> 409")
    void whenAddFieldDuplicate_thenReturn409() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new FieldKeyExistsException("Field key already exists: DATA_ASSINATURA"))
                .when(typeService).addField(any(UUID.class), any(MetadataDefinition.class));

        mockMvc.perform(post("/internal/types/" + id + "/fields")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validField())))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("DELETE /internal/types/{id}/fields/{key} -> 204")
    void whenRemoveField_thenReturn204() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/internal/types/" + id + "/fields/DATA_ASSINATURA"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /internal/types/{id}/fields/{key} missing -> 404")
    void whenRemoveFieldMissing_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ObjectNotFoundException("Field not found: AUSENTE"))
                .when(typeService).removeField(id, "AUSENTE");

        mockMvc.perform(delete("/internal/types/" + id + "/fields/AUSENTE"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("B-005 GET /filter com tenant valido -> 200")
    void whenFilterValid_thenReturn200() throws Exception {
        doReturn(new PageImpl<>(List.of(fakeDomain(UUID.randomUUID()))))
                .when(typeService).filter(any(), any(Pageable.class));

        mockMvc.perform(get("/internal/types/filter"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("B-005 GET /filter?status=XXX -> 400 nunca 500")
    void whenFilterInvalidStatus_thenReturn400() throws Exception {
        mockMvc.perform(get("/internal/types/filter").param("status", "XXX"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("PUT /internal/types/{id}/fields/{key} FieldKeyImmutable -> 422")
    void whenPutFieldKeyImmutable_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new br.com.fusionlf.ecm.metadata.api.exception.FieldKeyImmutableException())
                .when(typeService).updateField(any(), any(), any());
        String body = "{\"key\":\"DATA_ASSINATURA\",\"label\":\"Data assinatura\",\"fieldType\":\"DATE\",\"required\":true,\"multi\":true,\"searchable\":true,\"ordinal\":10,\"valueRules\":{}}";
        mockMvc.perform(put("/internal/types/" + id + "/fields/DATA_ASSINATURA")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("FIELD_KEY_IMMUTABLE"));
    }

    @Test
    @DisplayName("PUT /internal/types/{id}/fields/{key} FieldImmutable -> 409")
    void whenPutFieldImmutable_thenReturn409() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new br.com.fusionlf.ecm.metadata.api.exception.FieldImmutableException())
                .when(typeService).updateField(any(), any(), any());
        String body = "{\"key\":\"DATA_ASSINATURA\",\"label\":\"Data assinatura\",\"fieldType\":\"DATE\",\"required\":true,\"multi\":true,\"searchable\":true,\"ordinal\":10,\"valueRules\":{}}";
        mockMvc.perform(put("/internal/types/" + id + "/fields/DATA_ASSINATURA")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FIELD_IMMUTABLE"));
    }

    @Test
    @DisplayName("PUT /internal/types/{id}/fields/{key} LookupTargetInUse -> 409")
    void whenPutLookupTargetInUse_thenReturn409() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new br.com.fusionlf.ecm.metadata.api.exception.LookupTargetInUseException())
                .when(typeService).updateField(any(), any(), any());
        String body = "{\"key\":\"DATA_ASSINATURA\",\"label\":\"Data assinatura\",\"fieldType\":\"DATE\",\"required\":true,\"multi\":true,\"searchable\":true,\"ordinal\":10,\"valueRules\":{}}";
        mockMvc.perform(put("/internal/types/" + id + "/fields/DATA_ASSINATURA")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOOKUP_TARGET_IN_USE"));
    }

    @Test
    @DisplayName("PUT /internal/types/{id}/fields/{key} MetadataSchema -> 422")
    void whenPutMetadataSchema_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new br.com.fusionlf.ecm.metadata.api.exception.MetadataSchemaException("metadata schema invalid"))
                .when(typeService).updateField(any(), any(), any());
        String body = "{\"key\":\"DATA_ASSINATURA\",\"label\":\"Data assinatura\",\"fieldType\":\"DATE\",\"required\":true,\"multi\":true,\"searchable\":true,\"ordinal\":10,\"valueRules\":{}}";
        mockMvc.perform(put("/internal/types/" + id + "/fields/DATA_ASSINATURA")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("PUT /internal/types/{id}/fields/{key} not found -> 404")
    void whenPutFieldNotFound_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException("Document type not found: " + id))
                .when(typeService).updateField(any(), any(), any());
        String body = "{\"key\":\"DATA_ASSINATURA\",\"label\":\"Data assinatura\",\"fieldType\":\"DATE\",\"required\":true,\"multi\":true,\"searchable\":true,\"ordinal\":10,\"valueRules\":{}}";
        mockMvc.perform(put("/internal/types/" + id + "/fields/DATA_ASSINATURA")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("B-005 GET /filter?status=ACTIVE -> 200")
    void whenFilterActiveStatus_thenReturn200() throws Exception {
        doReturn(new PageImpl<>(List.of(fakeDomain(UUID.randomUUID()))))
                .when(typeService).filter(any(), any(Pageable.class));

        mockMvc.perform(get("/internal/types/filter").param("status", "ACTIVE"))
                .andExpect(status().isOk());
    }
}
