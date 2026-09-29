package br.com.fusionlf.ecm.commons.api.enumeration;

public enum ErrorCode {

    TENANT_SUSPENDED("TENANT_SUSPENDED");

    private final String code;

    ErrorCode(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
