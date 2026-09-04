package br.com.fusionlf.ecm.commons.api.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.net.URI;

public abstract class AbstractController {

    protected <T> ResponseEntity<T> buildSuccessResponse(T body) {
        return ResponseEntity.ok(body);
    }

    protected ResponseEntity<Void> buildSuccessResponseNoContent() {
        return ResponseEntity.noContent().build();
    }

    protected <T> ResponseEntity<T> buildSuccessResponseCreated(T body, URI location) {
        return ResponseEntity.created(location).body(body);
    }

    protected <T> ResponseEntity<T> buildSuccessResponseCreated(T body, String location) {
        return ResponseEntity.created(URI.create(location)).body(body);
    }

    protected <T> ResponseEntity<T> buildSuccessResponse(T body, HttpStatus status) {
        return ResponseEntity.status(status).body(body);
    }
}
