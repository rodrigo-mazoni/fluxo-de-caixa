package br.com.fluxocaixa.consolidado.infrastructure.web;

import br.com.fluxocaixa.consolidado.application.PeriodoInvalidoException;
import br.com.fluxocaixa.consolidado.infrastructure.web.Problemas.ErroDeCampo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.LocalDate;
import java.util.List;

/** Erros no formato Problem Details (RFC 9457). A classe base já cobre os erros do Spring MVC. */
@RestControllerAdvice
public class TratadorDeErros extends ResponseEntityExceptionHandler {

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

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException e, HttpHeaders cabecalhos, HttpStatusCode status, WebRequest requisicao) {
        var erro = new ErroDeCampo(e.getPropertyName(), formatoEsperado(e.getRequiredType()));
        return handleExceptionInternal(e, Problemas.campos(status, List.of(erro)), cabecalhos, status, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException e, HttpHeaders cabecalhos, HttpStatusCode status,
            WebRequest requisicao) {
        var erro = new ErroDeCampo(e.getParameterName(), "Obrigatório.");
        return handleExceptionInternal(e, Problemas.campos(status, List.of(erro)), cabecalhos, status, requisicao);
    }

    /** Último passo de todos os erros do Spring MVC: garante o código também nos que não têm tratamento próprio. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object corpo, HttpHeaders cabecalhos, HttpStatusCode status, WebRequest requisicao) {
        if (corpo instanceof ProblemDetail problema
                && (problema.getProperties() == null || !problema.getProperties().containsKey("codigo"))) {
            problema.setProperty("codigo", Problemas.codigoPadrao(status));
        }
        return super.createResponseEntity(corpo, cabecalhos, status, requisicao);
    }

    private static ProblemDetail problema(HttpStatus status, String codigo, String detalhe) {
        return Problemas.de(status, codigo, detalhe);
    }

    private static String formatoEsperado(Class<?> tipo) {
        return tipo == LocalDate.class ? "Informe uma data no formato AAAA-MM-DD." : "Formato inválido.";
    }
}
