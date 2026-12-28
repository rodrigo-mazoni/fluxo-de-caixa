package br.com.fluxocaixa.lancamentos;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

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
}
