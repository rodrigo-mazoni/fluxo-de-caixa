package br.com.fluxocaixa.consolidado.infrastructure.web;

import br.com.fluxocaixa.consolidado.domain.PeriodoInvalidoException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Traduz os erros da aplicação e do ambiente. Os de protocolo e formato ficam na classe base. */
@RestControllerAdvice
public class TratadorDeErros extends ErrosDoSpringMvc {

    private static final Logger log = LoggerFactory.getLogger(TratadorDeErros.class);

    @ExceptionHandler(PeriodoInvalidoException.class)
    ProblemDetail periodo(PeriodoInvalidoException e) {
        return problema(HttpStatus.UNPROCESSABLE_CONTENT, "PERIODO_INVALIDO", e.getMessage());
    }

    @ExceptionHandler({CannotCreateTransactionException.class, DataAccessResourceFailureException.class,
            TransientDataAccessException.class})
    ResponseEntity<ProblemDetail> indisponivel(RuntimeException e) {
        log.error("Banco de dados indisponível", e);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "5")
                .body(problema(HttpStatus.SERVICE_UNAVAILABLE, "INDISPONIVEL",
                        "Serviço temporariamente indisponível. Tente novamente."));
    }

    /** Defeito nosso: o detalhe vai para o log, nunca para quem chamou. */
    @ExceptionHandler(Exception.class)
    ProblemDetail inesperado(Exception e) throws Exception {
        if (e instanceof AccessDeniedException || e instanceof AuthenticationException) {
            throw e; // quem responde é o filtro de segurança
        }
        log.error("Erro inesperado", e);
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "ERRO_INTERNO", "Erro inesperado. Tente novamente.");
    }

    private static ProblemDetail problema(HttpStatus status, String codigo, String detalhe) {
        return Problemas.de(status, codigo, detalhe);
    }
}
