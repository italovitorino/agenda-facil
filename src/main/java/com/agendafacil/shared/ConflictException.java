package com.agendafacil.shared;

/** A operação conflita com o estado atual do recurso: horário ocupado ou agendamento já cancelado (HTTP 409). */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
