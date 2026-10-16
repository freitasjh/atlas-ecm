package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * C4 (ADR-022 rev.3) — a node of a personal area cannot be shared with a subject that is not its
 * owner.
 *
 * <p>{@code 403}, not {@code 404}: the caller reached the write path, which means {@code requireManage}
 * already confirmed they are the owner (a third party is answered {@code 404} by that guard, before
 * this one runs). The refusal is a policy of the target — "this area is not shareable" — distinct
 * from the anti-oracle family. The literal is machine-coded so the client branches on the field.</p>
 */
public class PersonalFolderNotShareableException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "PERSONAL_FOLDER_NOT_SHAREABLE";

    public PersonalFolderNotShareableException() {
        super(CODE, HttpStatus.FORBIDDEN);
    }
}
