package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;

/** {@code novo} é falso quando a requisição repetiu uma operação já efetivada. */
public record ResultadoRegistro(Lancamento lancamento, boolean novo) {

    static ResultadoRegistro efetivado(Lancamento lancamento) {
        return new ResultadoRegistro(lancamento, true);
    }

    static ResultadoRegistro repetido(Lancamento existente) {
        return new ResultadoRegistro(existente, false);
    }
}
