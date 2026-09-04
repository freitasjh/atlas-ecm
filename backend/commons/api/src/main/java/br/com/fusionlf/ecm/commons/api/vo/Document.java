package br.com.fusionlf.ecm.commons.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public record Document(
        @JsonProperty("value") String value,
        @JsonProperty("type") DocumentType type
) {

    @JsonCreator
    public Document(
            @JsonProperty("value") String value,
            @JsonProperty(value = "type", required = false) DocumentType type
    ) {
        if (value == null || value.isBlank()) {
            throw new DomainException("Documento não pode ser vazio");
        }

        // Remove pontuação e converte para maiúsculo
        String cleanValue = value.replaceAll("[^0-9A-Za-z]", "").toUpperCase();

        // Inferência do tipo pelo formato e tamanho
        DocumentType inferredType;
        if (cleanValue.length() == 11 && cleanValue.matches("\\d{11}")) {
            inferredType = DocumentType.CPF;
        } else if (cleanValue.length() == 14 && cleanValue.matches("[0-9A-Z]{12}\\d{2}")) {
            inferredType = DocumentType.CNPJ;
        } else {
            throw new DomainException(
                    "Documento inválido: não corresponde a um CPF numérico (11 dígitos) " +
                            "ou CNPJ alfanumérico (14 caracteres no formato [A-Z0-9]{12}[0-9]{2})"
            );
        }

        if (type != null && type != inferredType) {
            throw new DomainException(
                    "Tipo informado (" + type + ") é incompatível com o formato do documento (" + inferredType + ")"
            );
        }

        if (inferredType == DocumentType.CPF && !isValidCpf(cleanValue)) {
            throw new DomainException("CPF inválido");
        }
        if (inferredType == DocumentType.CNPJ && !isValidCnpjAlfanumerico(cleanValue)) {
            throw new DomainException("CNPJ inválido");
        }

        this.value = cleanValue;
        this.type = inferredType;
    }

    public Document(String value) {
        this(value, null);
    }

    public static Document of(String value) {
        return new Document(value);
    }

    public boolean isCpf() {
        return this.type == DocumentType.CPF;
    }

    public boolean isCnpj() {
        return this.type == DocumentType.CNPJ;
    }

    public String formatted() {
        if (isCpf()) {
            return value.replaceAll("(\\d{3})(\\d{3})(\\d{3})(\\d{2})", "$1.$2.$3-$4");
        }
        // Aplica a máscara tradicional mantendo as letras
        return value.replaceAll("(.{2})(.{3})(.{3})(.{4})(.{2})", "$1.$2.$3/$4-$5");
    }

    @Override
    public String toString() {
        return value;
    }

    // --- Validações ---

    private static boolean isValidCpf(String cpf) {
        if (cpf.matches("(\\d)\\1{10}")) return false;

        int sum1 = 0, sum2 = 0;
        for (int i = 0; i < 9; i++) {
            int digit = cpf.charAt(i) - '0';
            sum1 += digit * (10 - i);
            sum2 += digit * (11 - i);
        }

        int dv1 = 11 - (sum1 % 11);
        dv1 = (dv1 >= 10) ? 0 : dv1;
        if (dv1 != (cpf.charAt(9) - '0')) return false;

        sum2 += dv1 * 2;
        int dv2 = 11 - (sum2 % 11);
        dv2 = (dv2 >= 10) ? 0 : dv2;

        return dv2 == (cpf.charAt(10) - '0');
    }

    private static boolean isValidCnpjAlfanumerico(String cnpj) {
        // Bloqueia padrões repetidos idênticos (ex: "AAAAAAAAAAAA00")
        if (cnpj.matches("(.)\\1{13}")) return false;

        int[] weights1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] weights2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

        // Regra oficial da RFB: valor ASCII do caractere menos 48
        // Ex: '0' -> 48 - 48 = 0; '9' -> 57 - 48 = 9; 'A' -> 65 - 48 = 17; 'Z' -> 90 - 48 = 42
        int sum1 = 0, sum2 = 0;
        for (int i = 0; i < 12; i++) {
            int asciiVal = cnpj.charAt(i) - 48;
            sum1 += asciiVal * weights1[i];
            sum2 += asciiVal * weights2[i];
        }

        int dv1 = sum1 % 11 < 2 ? 0 : 11 - (sum1 % 11);
        if (dv1 != (cnpj.charAt(12) - '0')) return false;

        sum2 += dv1 * weights2[12];
        int dv2 = sum2 % 11 < 2 ? 0 : 11 - (sum2 % 11);

        return dv2 == (cnpj.charAt(13) - '0');
    }
}