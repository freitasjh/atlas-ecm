package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Tipo de documento ainda referenciado como alvo de lookup por algum campo ({@code 409}).
 *
 * <p>Nao estende {@code TypeInUseException} de proposito: aquela excecao carrega a contagem de
 * documentos e reusa-la aqui com {@code 0} mentiria no contrato.</p>
 */
public class LookupTargetInUseException extends BaseException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public LookupTargetInUseException() {
        super("LOOKUP_TARGET_IN_USE", HttpStatus.CONFLICT);
    }

    @Override
    public String code() {
        return "LOOKUP_TARGET_IN_USE";
    }
}
