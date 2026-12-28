package br.com.fluxocaixa.lancamentos.application;

import java.util.UUID;

public class LancamentoNaoEncontradoException extends RuntimeException {

    public LancamentoNaoEncontradoException(UUID id) {
        super("Lançamento " + id + " não encontrado.");
    }
}
