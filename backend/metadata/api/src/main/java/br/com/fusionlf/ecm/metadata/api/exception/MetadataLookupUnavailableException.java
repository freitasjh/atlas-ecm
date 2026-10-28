package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Infraestrutura de lookup indisponivel ({@code 503}) com corpo neutro: mensagem literal, sem
 * {@code code}, sem subsistema, nome de excecao, tabela ou dependencia.
 *
 * <p>Nao implementa {@code CodedException} por contrato: o {@code 503} nao revela a origem da
 * falha.</p>
 */
public class MetadataLookupUnavailableException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public MetadataLookupUnavailableException() {
        super("Service temporarily unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
