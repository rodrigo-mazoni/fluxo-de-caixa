package br.com.fluxocaixa.lancamentos.infrastructure.web;

import br.com.fluxocaixa.lancamentos.application.ConflitoDeIdempotenciaException;
import br.com.fluxocaixa.lancamentos.application.LancamentoNaoEncontradoException;
import br.com.fluxocaixa.lancamentos.domain.RegraDeNegocioException;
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

    @ExceptionHandler(RegraDeNegocioException.class)
    ProblemDetail regra(RegraDeNegocioException e) {
        return problema(HttpStatus.UNPROCESSABLE_CONTENT, e.codigo(), e.getMessage());
    }

    @ExceptionHandler(ConflitoDeIdempotenciaException.class)
    ProblemDetail conflito(ConflitoDeIdempotenciaException e) {
        return problema(HttpStatus.CONFLICT, "CONFLITO_IDEMPOTENCIA", e.getMessage());
    }

    @ExceptionHandler(LancamentoNaoEncontradoException.class)
    ProblemDetail naoEncontrado(LancamentoNaoEncontradoException e) {
        return problema(HttpStatus.NOT_FOUND, "NAO_ENCONTRADO", e.getMessage());
    }

    /** Banco fora: 503 com Retry-After. Repetir é seguro por causa da Idempotency-Key. */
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
