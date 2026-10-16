package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * F-03 (ADR-022 rev.3) — the personal area cannot reopen inheritance.
 *
 * <p>The personal folder is created with {@code inherit_permissions = FALSE}: the corporate tree
 * above it (including the root baseline) must never reach inside it. Reopening inheritance would let
 * the root's {@code EVERYONE} grant (or any ancestor grant) propagate into the private area, so a
 * {@code inherit=true} request on any node of the area is refused with {@code 422} and the machine
 * code {@code PERSONAL_FOLDER_INHERITANCE_FORBIDDEN}. The point of veto is
 * {@code NodeGrantServiceImpl.setInheritance} (SPEC §13.2), because that route does not pass through
 * {@code replaceAll}.</p>
 */
public class PersonalFolderInheritanceForbiddenException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "PERSONAL_FOLDER_INHERITANCE_FORBIDDEN";

    public PersonalFolderInheritanceForbiddenException() {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
