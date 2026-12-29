package br.com.fluxocaixa.lancamentos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
        var ocupado = new CountDownLatch(1);
        when(kafka.send(any(ProducerRecord.class))).thenAnswer(envio -> {
            ocupado.countDown();
            return semResposta;
        });
        inserir(1);
        try {
            assertThat(ocupado.await(10, TimeUnit.SECONDS)).as("publicador ocupado").isTrue();
            // Só agora a contagem é estável: outra classe pode ter deixado eventos, publicados até aqui.
            long esperado = pendentes() + 5;
            inserir(5);
            Instant limite = Instant.now().plusSeconds(5);
            while (medido() != esperado && Instant.now().isBefore(limite)) {
                Thread.sleep(100);
            }
            assertThat(medido()).isEqualTo(esperado);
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
