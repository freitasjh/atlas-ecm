package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * RF-07 / C5 (ADR-022 rev.3) — the personal folder ("Meus Documentos") is immutable.
 *
 * <p>The owner cannot rename or delete their own personal area: it is a materialised row whose
 * identity (owner + unique name) is what the invariants rest on, and a rename would detach the fixed
 * label while a delete would strand the intent. Subfolders inside the area are ordinary folders and
 * stay mutable — the immutability is scoped to the personal folder itself. {@code 422}, machine
 * coded so the client branches on the literal.</p>
 */
public class PersonalFolderImmutableException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "PERSONAL_FOLDER_IMMUTABLE";

    public PersonalFolderImmutableException() {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
