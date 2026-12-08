package com.agendafacil.shared;

/** O recurso identificado na URL não existe (HTTP 404). */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
