package br.com.fusionlf.ecm.company.api.converter;

import br.com.fusionlf.ecm.commons.api.vo.Address;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AddressConverterTest {

    @Test
    void whenToMap_thenReturnMap() {
        Address address = Address.of("Rua Teste", "123", "Apto 1", "Centro", "Sao Paulo", "SP", "01310-100");

        Map<String, Object> map = AddressConverter.toMap(address);

        assertThat(map).containsEntry("street", "Rua Teste");
        assertThat(map).containsEntry("number", "123");
        assertThat(map).containsEntry("complement", "Apto 1");
        assertThat(map).containsEntry("neighborhood", "Centro");
        assertThat(map).containsEntry("city", "Sao Paulo");
        assertThat(map).containsEntry("state", "SP");
        assertThat(map).containsEntry("zipCode", "01310-100");
    }

    @Test
    void whenToMap_thenReturnNull_whenNull() {
        assertThat(AddressConverter.toMap(null)).isNull();
    }

    @Test
    void whenFromMap_thenReturnAddress() {
        Map<String, Object> map = new HashMap<>();
        map.put("street", "Rua Teste");
        map.put("number", "123");
        map.put("city", "Sao Paulo");
        map.put("state", "SP");
        map.put("zipCode", "01310-100");
        map.put("neighborhood", "Centro");

        Address address = AddressConverter.fromMap(map);

        assertThat(address).isNotNull();
        assertThat(address.street()).isEqualTo("Rua Teste");
        assertThat(address.city()).isEqualTo("Sao Paulo");
    }

    @Test
    void whenFromMap_thenReturnNull_whenNull() {
        assertThat(AddressConverter.fromMap(null)).isNull();
    }

    @Test
    void whenFromMap_thenReturnNull_whenEmpty() {
        assertThat(AddressConverter.fromMap(new HashMap<>())).isNull();
    }

    @Test
    void whenFromMap_thenReturnNull_whenMissingRequired() {
        Map<String, Object> map = new HashMap<>();
        map.put("street", "Rua Teste");
        map.put("city", "Sao Paulo");
        // missing state and zipCode

        assertThat(AddressConverter.fromMap(map)).isNull();
    }

    @Test
    void whenToJson_thenRoundTrip() {
        Address original = Address.of("Rua Teste", "123", null, "Centro", "Sao Paulo", "SP", "01310-100");

        String json = AddressConverter.toJson(original);
        Address restored = AddressConverter.fromJson(json);

        assertThat(restored).isNotNull();
        assertThat(restored.street()).isEqualTo(original.street());
        assertThat(restored.city()).isEqualTo(original.city());
        assertThat(restored.state()).isEqualTo(original.state());
        assertThat(restored.zipCode()).isEqualTo(original.zipCode());
    }

    @Test
    void whenToJson_thenReturnNull_whenNull() {
        assertThat(AddressConverter.toJson(null)).isNull();
    }

    @Test
    void whenFromJson_thenReturnNull_whenNull() {
        assertThat(AddressConverter.fromJson(null)).isNull();
    }

    @Test
    void whenFromJson_thenReturnNull_whenBlank() {
        assertThat(AddressConverter.fromJson("   ")).isNull();
    }

    @Test
    void whenJsonToMap_thenRoundTrip() {
        String json = "{\"street\":\"Rua Teste\",\"city\":\"Sao Paulo\",\"state\":\"SP\",\"zipCode\":\"01310-100\"}";

        Map<String, Object> map = AddressConverter.jsonToMap(json);

        assertThat(map).containsEntry("street", "Rua Teste");
        assertThat(map).containsEntry("city", "Sao Paulo");
    }

    @Test
    void whenJsonToMap_thenReturnNull_whenBlank() {
        assertThat(AddressConverter.jsonToMap("")).isNull();
        assertThat(AddressConverter.jsonToMap(null)).isNull();
    }

    @Test
    void whenMapToJson_thenReturnJson() {
        Map<String, Object> map = new HashMap<>();
        map.put("street", "Rua Teste");
        map.put("city", "Sao Paulo");

        String json = AddressConverter.mapToJson(map);

        assertThat(json).contains("Rua Teste");
    }

    @Test
    void whenMapToJson_thenReturnNull_whenNull() {
        assertThat(AddressConverter.mapToJson(null)).isNull();
    }

    @Test
    void whenToJson_thenPreserveRawCharacters_noHtmlEscape() {
        Address address = Address.of("Rua A & B", "10", "<b>bold</b>", "Centro", "Sao Paulo", "SP", "01310-100");

        String json = AddressConverter.toJson(address);
        Address restored = AddressConverter.fromJson(json);

        assertThat(restored.street()).isEqualTo("Rua A & B");
        assertThat(restored.complement()).isEqualTo("<b>bold</b>");
        assertThat(json).contains("Rua A & B");
        assertThat(json).doesNotContain("&amp;");
        assertThat(json).doesNotContain("&lt;");
    }

    @Test
    void whenToJson_thenPreserveSpecialCharacters() {
        Address address = Address.of("Rua \"Teste\" '123'", "10", null, "Centro", "Sao Paulo", "SP", "01310-100");

        String json = AddressConverter.toJson(address);
        Address restored = AddressConverter.fromJson(json);

        assertThat(restored.street()).isEqualTo("Rua \"Teste\" '123'");
    }
}
