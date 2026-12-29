package br.com.fluxocaixa.consolidado.infrastructure.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/** Em horário fixo a limpeza nunca rodaria em uma máquina desligada à noite. */
class ExpurgoDeEventosTest {

    @Configuration
    @EnableScheduling
    static class Agendamento {
    }

    @Test
    void limpaDepoisDaPartidaEContinuaLimpando() {
        EventoProcessadoJdbcRepository eventos = mock(EventoProcessadoJdbcRepository.class);
        new ApplicationContextRunner()
                .withPropertyValues("app.eventos.espera-expurgo=PT0.05S", "app.eventos.intervalo-expurgo=PT0.05S")
                .withUserConfiguration(Agendamento.class)
                .withBean(ExpurgoDeEventos.class, () -> new ExpurgoDeEventos(eventos, 30))
                .run(contexto -> verify(eventos, timeout(5_000).atLeast(2)).expurgar(anyInt()));
    }
}
