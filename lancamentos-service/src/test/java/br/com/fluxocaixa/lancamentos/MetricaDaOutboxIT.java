package br.com.fluxocaixa.lancamentos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;

/** O alerta principal depende desta métrica: ela não pode parar enquanto o publicador está ocupado. */
@TestPropertySource(properties = {"spring.kafka.bootstrap-servers=localhost:1",
        "app.outbox.intervalo-medicao=PT0.2S"})
class MetricaDaOutboxIT extends TesteDeIntegracao {

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MeterRegistry metricas;
    @TestBean
    KafkaTemplate<String, String> kafka;

    private static final CountDownLatch OCUPADO = new CountDownLatch(1);
    private static final CompletableFuture<SendResult<String, String>> SEM_RESPOSTA = new CompletableFuture<>();

    /** Nasce pronto: o publicador começa junto com o serviço, e configurar o simulado depois seria uma corrida. */
    @SuppressWarnings("unchecked")
    static KafkaTemplate<String, String> kafka() {
        return mock(KafkaTemplate.class, chamada -> {
            if (!chamada.getMethod().getName().equals("send")) {
                return RETURNS_DEFAULTS.answer(chamada);
            }
            OCUPADO.countDown();
            return SEM_RESPOSTA;
        });
    }

    @Test
    void continuaMedindoComOPublicadorOcupado() throws Exception {
        inserir(1);
        try {
            assertThat(OCUPADO.await(10, TimeUnit.SECONDS)).as("publicador ocupado").isTrue();
            // Outra classe pode ter deixado eventos no banco; sem resposta do Kafka, nenhum sai da fila.
            long esperado = pendentes() + 5;
            inserir(5);
            Instant limite = Instant.now().plusSeconds(5);
            while (medido() != esperado && Instant.now().isBefore(limite)) {
                Thread.sleep(100);
            }
            assertThat(medido()).isEqualTo(esperado);
        } finally {
            SEM_RESPOSTA.complete(null);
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
