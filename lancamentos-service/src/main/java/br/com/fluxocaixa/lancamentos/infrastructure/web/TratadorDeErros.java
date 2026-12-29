package br.com.fluxocaixa.lancamentos.infrastructure.web;

import br.com.fluxocaixa.lancamentos.application.ConflitoDeIdempotenciaException;
import br.com.fluxocaixa.lancamentos.application.LancamentoNaoEncontradoException;
import br.com.fluxocaixa.lancamentos.domain.RegraDeNegocioException;
import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;
import br.com.fluxocaixa.lancamentos.infrastructure.web.Problemas.ErroDeCampo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.exc.MismatchedInputException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException e, HttpHeaders cabecalhos, HttpStatusCode status, WebRequest requisicao) {
        List<ErroDeCampo> erros = new ArrayList<>();
        for (ParameterValidationResult resultado : e.getParameterValidationResults()) {
            for (MessageSourceResolvable erro : resultado.getResolvableErrors()) {
                String campo = erro instanceof FieldError f ? f.getField() : nome(resultado.getMethodParameter());
                erros.add(new ErroDeCampo(campo, erro.getDefaultMessage()));
            }
        }
        return handleExceptionInternal(e, Problemas.campos(status, erros), cabecalhos, status, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException e, HttpHeaders cabecalhos, HttpStatusCode status, WebRequest requisicao) {
        ProblemDetail problema = Problemas.de(status, "REQUISICAO_INVALIDA", "O corpo não é um JSON válido.");
        if (e.getCause() instanceof MismatchedInputException causa && !causa.getPath().isEmpty()) {
            problema = Problemas.campos(status, List.of(new ErroDeCampo(
                    causa.getPath().getLast().getPropertyName(), formatoEsperado(causa.getTargetType()))));
        }
        return handleExceptionInternal(e, problema, cabecalhos, status, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException e, HttpHeaders cabecalhos, HttpStatusCode status, WebRequest requisicao) {
        var erro = new ErroDeCampo(e.getPropertyName(), formatoEsperado(e.getRequiredType()));
        return handleExceptionInternal(e, Problemas.campos(status, List.of(erro)), cabecalhos, status, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleServletRequestBindingException(
            ServletRequestBindingException e, HttpHeaders cabecalhos, HttpStatusCode status, WebRequest requisicao) {
        if (e instanceof MissingRequestHeaderException ausente) {
            return handleExceptionInternal(e, Problemas.campos(status,
                    List.of(new ErroDeCampo(ausente.getHeaderName(), "Obrigatório."))), cabecalhos, status, requisicao);
        }
        return super.handleServletRequestBindingException(e, cabecalhos, status, requisicao);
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
        if (tipo == LocalDate.class) {
            return "Informe uma data no formato AAAA-MM-DD.";
        }
        if (tipo == TipoLancamento.class) {
            return "Informe CREDITO ou DEBITO.";
        }
        return tipo == UUID.class ? "Informe um UUID." : "Formato inválido.";
    }

    /** O nome que o cliente conhece: "Idempotency-Key", e não o da variável Java. */
    private static String nome(MethodParameter parametro) {
        RequestHeader cabecalho = parametro.getParameterAnnotation(RequestHeader.class);
        return cabecalho != null ? cabecalho.value() : parametro.getParameterName();
    }
}
