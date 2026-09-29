package br.com.fusionlf.ecm.organization.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CountedConflict;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TooManyMembersException extends BaseException implements CountedConflict {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long memberCount;

    public TooManyMembersException(String message, long memberCount) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
        this.memberCount = memberCount;
    }

    public long getMemberCount() {
        return memberCount;
    }

    @Override
    public String countField() {
        return "memberCount";
    }

    @Override
    public long countValue() {
        return memberCount;
    }
}
