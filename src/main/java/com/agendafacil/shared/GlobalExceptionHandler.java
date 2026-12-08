package com.agendafacil.shared;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Traduz exceções em respostas HTTP no formato ProblemDetail (RFC 7807).
 * <ul>
 *   <li>Erros de negócio: 400 / 404 / 409 / 422, com mensagem explicativa.</li>
 *   <li>Falhas de infraestrutura (banco indisponível, timeout): 503 genérico, sem expor detalhes internos (RC03).</li>
 *   <li>Qualquer outra falha inesperada: 500 genérico.</li>
 * </ul>
 * Os demais erros de requisição (parâmetro ausente ou inválido, método não suportado) ficam a cargo de
 * {@link ResponseEntityExceptionHandler}. O corpo ilegível (JSON malformado, data em formato inválido)
 * recebe uma mensagem própria, em português.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    public static final String UNAVAILABLE_MESSAGE =
            "Serviço temporariamente indisponível. Nenhuma alteração foi realizada; tente novamente em instantes.";
    public static final String UNEXPECTED_MESSAGE =
            "Erro interno inesperado. Nenhuma alteração foi realizada.";
    public static final String UNREADABLE_BODY_MESSAGE =
            "O corpo da requisição não pôde ser lido. Verifique o JSON e os formatos: datas e horários em ISO-8601, "
                    + "sem fuso horário, no fuso do estabelecimento (por exemplo, 2030-03-11T10:00:00).";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail handleNotFound(NotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Recurso não encontrado", ex.getMessage());
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail handleBusinessRule(BusinessRuleException ex) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Regra de negócio violada", ex.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail handleConflict(ConflictException ex) {
        return problem(HttpStatus.CONFLICT, "Conflito", ex.getMessage());
    }

    @ExceptionHandler({
            DataAccessResourceFailureException.class,
            TransientDataAccessException.class,
            CannotCreateTransactionException.class,
            TransactionTimedOutException.class})
    ProblemDetail handleInfrastructureFailure(Exception ex) {
        log.error("Falha de infraestrutura ao processar a requisição", ex);
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Serviço indisponível", UNAVAILABLE_MESSAGE);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("Erro inesperado ao processar a requisição", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno", UNEXPECTED_MESSAGE);
    }

    /** RN01 e demais validações de entrada: 400 com a lista de campos inválidos. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Dados inválidos",
                "Um ou mais campos da requisição são inválidos.");
        body.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(body);
    }

    /** JSON malformado ou valor em formato inválido (por exemplo, data com fuso horário): 400 com orientação em português. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, "Requisição malformada", UNREADABLE_BODY_MESSAGE));
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
