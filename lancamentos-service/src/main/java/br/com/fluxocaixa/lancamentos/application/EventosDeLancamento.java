package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;

/** Porta de saída de eventos. A implementação grava na mesma transação do lançamento (outbox). */
public interface EventosDeLancamento {

    void lancamentoRegistrado(Lancamento lancamento);
}
