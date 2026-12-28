package br.com.fluxocaixa.lancamentos.application;

public class ConflitoDeIdempotenciaException extends RuntimeException {

    public ConflitoDeIdempotenciaException() {
        super("A Idempotency-Key informada já foi usada com outro conteúdo.");
    }
}
