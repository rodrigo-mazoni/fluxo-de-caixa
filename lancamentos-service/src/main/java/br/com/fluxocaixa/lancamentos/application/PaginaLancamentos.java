package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;

import java.util.List;

/** {@code proximoCursor} é nulo na última página. */
public record PaginaLancamentos(List<Lancamento> itens, Long proximoCursor) {
}
