package com.agendafacil.shared;

/** A requisição é sintaticamente válida, mas viola uma regra de negócio (HTTP 422). */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
