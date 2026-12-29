package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/** Em horário fixo a limpeza nunca rodaria em uma máquina desligada à noite. */
class ExpurgoDaOutboxTest {

    @Configuration
    @EnableScheduling
    static class Agendamento {
    }

    @Test
    void limpaDepoisDaPartidaEContinuaLimpando() {
        OutboxRepository outbox = mock(OutboxRepository.class);
        new ApplicationContextRunner()
                .withPropertyValues("app.outbox.espera-expurgo=PT0.05S", "app.outbox.intervalo-expurgo=PT0.05S")
                .withUserConfiguration(Agendamento.class)
                .withBean(ExpurgoDaOutbox.class, () -> new ExpurgoDaOutbox(outbox, 7))
                .run(contexto -> verify(outbox, timeout(5_000).atLeast(2)).expurgar(anyInt()));
    }
}
