package br.com.fluxocaixa.lancamentos;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.test.context.TestPropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Prova o requisito não funcional central com folga: o serviço de lançamentos funciona sem o Kafka
 * e, portanto, sem o consolidado, que só é alcançado através dele.
 */
@TestPropertySource(properties = "spring.kafka.bootstrap-servers=localhost:1")
class KafkaForaDoArIT extends TesteDeIntegracao {

    @LocalServerPort
    int porta;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    KafkaAdmin administracao;

    @Test
    void continuaRegistrandoEGuardaOsEventosParaDepois() {
        UUID loja = UUID.randomUUID();
        ApiLancamentos api = new ApiLancamentos(porta, token(loja, "lancamentos.escrita"));

        for (int i = 0; i < 10; i++) {
            assertThat(api.registrar("k" + i, """
                    {"tipo":"DEBITO","valor":10,"data":"2026-01-10"}""").statusCode()).isEqualTo(201);
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox WHERE chave = ? AND publicado_em IS NULL",
                Long.class, loja.toString())).isEqualTo(10);
    }

    /** O padrão do cliente Kafka 4 repete sem pausa: eram mais de mil linhas de log por segundo. */
    @Test
    void naoInsisteSemPausaAoCriarOsTopicos() {
        var registros = new ListAppender<ILoggingEvent>();
        var kafka = (Logger) LoggerFactory.getLogger("org.apache.kafka.clients");
        registros.start();
        kafka.addAppender(registros);
        administracao.setOperationTimeout(3);
        administracao.setCloseTimeout(1);
        try {
            assertThatThrownBy(administracao::initialize).hasMessageContaining("Could not configure topics");
        } finally {
            kafka.detachAppender(registros);
        }

        assertThat(registros.list).hasSizeBetween(1, 200);
    }
}
