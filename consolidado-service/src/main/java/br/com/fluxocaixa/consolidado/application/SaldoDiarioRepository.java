package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;

/** Porta de gravação do saldo, usada só por quem consome eventos. */
public interface SaldoDiarioRepository {

    void somar(LancamentoRegistrado lancamento);
}
