package br.com.fluxocaixa.lancamentos.domain;

public enum TipoLancamento {
    CREDITO, DEBITO;

    public TipoLancamento oposto() {
        return this == CREDITO ? DEBITO : CREDITO;
    }
}
