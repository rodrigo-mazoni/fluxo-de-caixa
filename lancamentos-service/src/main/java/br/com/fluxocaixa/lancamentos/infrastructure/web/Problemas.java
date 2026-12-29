package br.com.fluxocaixa.lancamentos.infrastructure.web;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

import java.util.List;

/** Problem Details (RFC 9457) com um {@code codigo} estável em toda resposta de erro. */
public final class Problemas {

    /** {@code campo} usa o nome do contrato: o do JSON, do parâmetro ou do cabeçalho. */
    public record ErroDeCampo(String campo, String mensagem) {
    }

    private Problemas() {
    }

    public static ProblemDetail de(HttpStatusCode status, String codigo, String detalhe) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
        problema.setProperty("codigo", codigo);
        return problema;
    }

    static ProblemDetail campos(HttpStatusCode status, List<ErroDeCampo> erros) {
        ProblemDetail problema = de(status, "REQUISICAO_INVALIDA", "Há campos ausentes ou inválidos; veja \"erros\".");
        problema.setProperty("erros", erros);
        return problema;
    }

    static String codigoPadrao(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> "NAO_ENCONTRADO";
            case 405 -> "METODO_NAO_PERMITIDO";
            case 406, 415 -> "FORMATO_NAO_SUPORTADO";
            default -> status.is5xxServerError() ? "ERRO_INTERNO" : "REQUISICAO_INVALIDA";
        };
    }
}
