package br.com.fluxocaixa.lancamentos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** O alerta principal depende desta métrica: ela não pode parar enquanto o publicador está ocupado. */
@TestPropertySource(properties = {"spring.kafka.bootstrap-servers=localhost:1",
        "app.outbox.intervalo-medicao=PT0.2S"})
class MetricaDaOutboxIT extends TesteDeIntegracao {

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MeterRegistry metricas;
    @MockitoBean
    KafkaTemplate<String, String> kafka;

    @Test
    void continuaMedindoComOPublicadorOcupado() throws Exception {
        var semResposta = new CompletableFuture<SendResult<String, String>>();
        when(kafka.send(any(ProducerRecord.class))).thenReturn(semResposta);
        long antes = pendentes();
        inserir(1);
        verify(kafka, timeout(10_000).atLeastOnce()).send(any(ProducerRecord.class));
        try {
            inserir(5);
            Instant limite = Instant.now().plusSeconds(5);
            while (medido() < antes + 6 && Instant.now().isBefore(limite)) {
                Thread.sleep(100);
            }
            assertThat(medido()).isEqualTo(antes + 6);
        } finally {
            semResposta.complete(null);
        }
    }

    private void inserir(int quantidade) {
        jdbc.update("INSERT INTO outbox (evento_id, chave, payload) "
                + "SELECT gen_random_uuid(), 'x', '{}' FROM generate_series(1, ?)", quantidade);
    }

    private long pendentes() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox WHERE publicado_em IS NULL", Long.class);
    }

    private double medido() {
        return metricas.get("outbox.pendentes").gauge().value();
    }
}
