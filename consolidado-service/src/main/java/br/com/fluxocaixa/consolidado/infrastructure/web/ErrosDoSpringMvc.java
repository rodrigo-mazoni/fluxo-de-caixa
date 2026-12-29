package br.com.fluxocaixa.consolidado.infrastructure.web;

import br.com.fluxocaixa.consolidado.infrastructure.web.Problemas.ErroDeCampo;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.LocalDate;
import java.util.List;

/** Requisições que nem chegam ao caso de uso: campo, parâmetro ou corpo fora do contrato HTTP. */
abstract class ErrosDoSpringMvc extends ResponseEntityExceptionHandler {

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

    private static String formatoEsperado(Class<?> tipo) {
        return tipo == LocalDate.class ? "Informe uma data no formato AAAA-MM-DD." : "Formato inválido.";
    }
}
