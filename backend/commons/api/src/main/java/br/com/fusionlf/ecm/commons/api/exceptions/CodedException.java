package br.com.fusionlf.ecm.commons.api.exceptions;

import java.util.Map;

/**
 * Contrato de erro que carrega um {@code code} estavel no corpo da resposta.
 *
 * <p>Existe para que o handler generico acrescente {@code code} e chaves extras sem conhecer
 * os tipos de dominio que os produzem: este pacote e o shared kernel e nao pode depender de
 * {@code metadata}, {@code document} nem {@code security}.</p>
 */
public interface CodedException {

    String code();

    default Map<String, Object> extraBody() {
        return Map.of();
    }
}
