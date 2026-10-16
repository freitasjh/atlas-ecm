package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * RF-07 / C5 (ADR-022 rev.3) — the personal folder ("Meus Documentos") cannot be moved.
 *
 * <p>Moving the personal folder would relocate the whole private area under a different parent (or
 * break its {@code parent_id = root} shape), so a move of the personal folder itself is refused with
 * {@code 422} and the machine code {@code PERSONAL_FOLDER_MOVE_FORBIDDEN}. Subfolders inside the
 * area are ordinary folders and may be reorganised; the veto is scoped to the personal folder.</p>
 */
public class PersonalFolderMoveForbiddenException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "PERSONAL_FOLDER_MOVE_FORBIDDEN";

    public PersonalFolderMoveForbiddenException() {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
