package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import br.com.fusionlf.ecm.metadata.api.validation.FieldViolation;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.List;
import java.util.Map;

/**
 * Valor de metadado invalido ({@code 406 METADATA_INVALID}, SPEC §3.7).
 *
 * <p>Carrega a lista de violacoes <b>copiada e imutavel</b> — nunca {@code null}: lista vazia e o
 * caso de JSON malformado, em que nao ha campo a nomear. A {@code message} e literal
 * ({@link #CODE}) e nao concatena campo, motivo nem valor do payload ({@code INV-F5}).</p>
 *
 * <p>O {@code code} do corpo vem do ramo unico de {@link CodedException} no handler; o status vem
 * de {@code resolveStatus} lendo o status desta excecao — nao existe ramo dedicado.</p>
 */
public class MetadataInvalidException extends BaseException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "METADATA_INVALID";

    private final List<FieldViolation> violations;

    public MetadataInvalidException(List<FieldViolation> violations) {
        super(CODE, HttpStatus.NOT_ACCEPTABLE);
        this.violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public List<FieldViolation> getViolations() {
        return violations;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public Map<String, Object> extraBody() {
        return Map.of("violations", violations);
    }
}
