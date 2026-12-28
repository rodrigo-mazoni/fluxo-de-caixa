package br.com.fluxocaixa.consolidado.infrastructure.messaging;

/** Mensagem que nunca será processável. Vai direto para a DLQ, sem novas tentativas. */
public class EventoInvalidoException extends RuntimeException {

    public EventoInvalidoException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
