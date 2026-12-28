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
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Erros no formato Problem Details (RFC 9457). A classe base já cobre os erros do Spring MVC. */
@RestControllerAdvice
public class TratadorDeErros extends ResponseEntityExceptionHandler {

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

    private static ProblemDetail problema(HttpStatus status, String codigo, String detalhe) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
        problema.setProperty("codigo", codigo);
        return problema;
    }
}
