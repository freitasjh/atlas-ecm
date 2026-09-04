package br.com.fusionlf.ecm.company.api.converter;

import br.com.fusionlf.ecm.commons.api.vo.Address;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.util.HashMap;
import java.util.Map;

public final class AddressConverter {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private AddressConverter() {
    }

    /**
     * Pure converter Address ↔ Map/JSON. No HTML escaping here — escaping is the
     * responsibility of the web/DTO layer or frontend (Vue {{ }} auto-escapes).
     * Storage layer must preserve raw data to avoid corruption (&amp; etc).
     */
    public static Map<String, Object> toMap(Address address) {
        if (address == null) {
            return null;
        }
        Map<String, Object> map = new HashMap<>();
        map.put("street", address.street());
        map.put("number", address.number());
        map.put("complement", address.complement());
        map.put("neighborhood", address.neighborhood());
        map.put("city", address.city());
        map.put("state", address.state());
        map.put("zipCode", address.zipCode());
        return map;
    }

    public static Address fromMap(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return null;
        }
        String street = getString(map, "street");
        String city = getString(map, "city");
        String state = getString(map, "state");
        String zipCode = getString(map, "zipCode");
        if (street == null || city == null || state == null || zipCode == null) {
            return null;
        }
        return Address.of(
                street,
                getString(map, "number"),
                getString(map, "complement"),
                getString(map, "neighborhood"),
                city,
                state,
                zipCode
        );
    }

    public static String toJson(Address address) {
        if (address == null) {
            return null;
        }
        try {
            Map<String, Object> map = toMap(address);
            return OBJECT_MAPPER.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize Address to JSON", e);
        }
    }

    public static Address fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            Map<String, Object> map = OBJECT_MAPPER.readValue(json, MAP_TYPE);
            return fromMap(map);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize Address from JSON", e);
        }
    }

    public static Map<String, Object> jsonToMap(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.readValue(json, MAP_TYPE);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to parse Address JSON to Map", e);
        }
    }

    public static String mapToJson(Map<String, Object> map) {
        if (map == null) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize Address map to JSON", e);
        }
    }

    private static String getString(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value == null) {
            return null;
        }
        return value.toString();
    }
}
