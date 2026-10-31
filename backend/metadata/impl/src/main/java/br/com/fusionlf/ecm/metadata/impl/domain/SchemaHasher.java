package br.com.fusionlf.ecm.metadata.impl.domain;

import br.com.fusionlf.ecm.metadata.api.domain.SchemaFieldSnapshot;
import br.com.fusionlf.ecm.metadata.api.domain.SchemaSnapshot;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class SchemaHasher {

    private SchemaHasher() {
    }

    public static String hash(SchemaSnapshot snapshot) {
        StringBuilder sb = new StringBuilder();
        if (snapshot == null || snapshot.fields() == null) {
            return sha256("");
        }
        List<SchemaFieldSnapshot> fields = new ArrayList<>(snapshot.fields());
        fields.sort((a, b) -> {
            int c = Integer.compare(a.ordinal(), b.ordinal());
            if (c != 0) return c;
            return a.fieldKey().compareTo(b.fieldKey());
        });
        boolean first = true;
        for (SchemaFieldSnapshot f : fields) {
            if (!first) {
                sb.append('\n');
            }
            first = false;
            sb.append(nullText(f.fieldKey())).append('|')
                    .append(nullText(f.fieldType() == null ? null : f.fieldType().name())).append('|')
                    .append(f.isMulti()).append('|')
                    .append(f.isRequired()).append('|')
                    .append(f.ordinal()).append('|')
                    .append(nullText(f.groupKey())).append('|')
                    .append(f.searchable()).append('|')
                    .append(nullText(f.lookupTypeId())).append('|')
                    .append(nullText(f.options())).append('|')
                    .append(canonicalValueRules(f.valueRules()));
        }
        return sha256(sb.toString());
    }

    private static String nullText(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String canonicalValueRules(Map<String, Object> rules) {
        if (rules == null || rules.isEmpty()) {
            return "";
        }
        return canonicalMap(rules);
    }

    @SuppressWarnings("unchecked")
    private static String canonicalMap(Map<String, Object> map) {
        Map<String, Object> sorted = new TreeMap<>(map);
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : sorted.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(escape(e.getKey())).append('"').append(':').append(canonicalValue(e.getValue()));
        }
        sb.append('}');
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static String canonicalValue(Object v) {
        if (v == null) return "null";
        if (v instanceof Map) return canonicalMap((Map<String, Object>) v);
        if (v instanceof String s) return "\"" + escape(s) + "\"";
        if (v instanceof Boolean || v instanceof Number) return String.valueOf(v);
        if (v instanceof Iterable<?> it) {
            StringBuilder sb = new StringBuilder("[");
            boolean first = true;
            for (Object o : it) {
                if (!first) sb.append(',');
                first = false;
                sb.append(canonicalValue(o));
            }
            sb.append(']');
            return sb.toString();
        }
        return "\"" + escape(String.valueOf(v)) + "\"";
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}