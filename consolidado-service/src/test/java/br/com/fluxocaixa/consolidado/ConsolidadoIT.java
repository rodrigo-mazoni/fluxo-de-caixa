package br.com.fluxocaixa.consolidado;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ConsolidadoIT extends TesteDeIntegracao {

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");

    static {
        KAFKA.start();
    }

    private static final String TOPICO = "lancamentos.registrados.v1";
    private static final String LEITURA = "consolidado.leitura";
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @LocalServerPort
    int porta;
    @Autowired
    KafkaTemplate<String, String> kafka;
    @Autowired
    JsonMapper json;

    private final UUID loja = UUID.randomUUID();

    @Test
    void consolidaIgnorandoRepeticoesEAcumulaEntreDias() throws Exception {
        String credito = evento("CREDITO", "100.10", "2026-01-10");
        publicar(credito);
        publicar(credito);
        publicar(evento("DEBITO", "30.05", "2026-01-12"));
        publicar(evento("CREDITO", "5.00", "2026-01-10")); // retroativo, chega depois

        aguardarQuantidade("2026-01-10", 2);
        aguardarQuantidade("2026-01-12", 1);

        JsonNode dias = json.readTree(get("?inicio=2026-01-10&fim=2026-01-12", LEITURA).body()).get("dias");
        assertThat(dias.size()).isEqualTo(3);
        conferir(dias.get(0), "0.00", "105.10");
        conferir(dias.get(1), "105.10", "105.10");
        conferir(dias.get(2), "105.10", "75.05");
    }

    @Test
    void mensagemInvalidaVaiParaADlqSemTravarAFila() throws Exception {
        String invalida = "invalida-" + UUID.randomUUID();
        publicar(invalida);
        publicar(evento("CREDITO", "1.00", "2026-01-10"));

        aguardarQuantidade("2026-01-10", 1);
        assertThat(chegouNaDlq(invalida)).isTrue();
    }

    @Test
    void exigeTokenEEscopo() throws Exception {
        assertThat(get("/2026-01-10", null).statusCode()).isEqualTo(401);
        assertThat(get("/2026-01-10", "lancamentos.leitura").statusCode()).isEqualTo(403);
    }

    @Test
    void validaOPeriodo() throws Exception {
        assertThat(get("?inicio=2026-01-02&fim=2026-01-01", LEITURA).statusCode()).isEqualTo(422);
        assertThat(get("/-999999999-01-01", LEITURA).statusCode()).isEqualTo(422);
        assertThat(get("/%2B999999999-12-31", LEITURA).statusCode()).isEqualTo(422);
        assertThat(get("/10-01-2026", LEITURA).statusCode()).isEqualTo(400);
    }

    private String evento(String tipo, String valor, String data) {
        String id = UUID.randomUUID().toString();
        return json.writeValueAsString(Map.of("eventoId", id, "versao", 1, "ocorridoEm", Instant.now().toString(),
                "lancamentoId", id, "comercianteId", loja.toString(), "tipo", tipo, "valor", valor, "data", data));
    }

    private void publicar(String payload) {
        kafka.send(TOPICO, loja.toString(), payload).join();
    }

    private void aguardarQuantidade(String data, int esperado) throws Exception {
        Instant limite = Instant.now().plusSeconds(30);
        long atual = -1;
        while (Instant.now().isBefore(limite)) {
            JsonNode dia = json.readTree(get("/" + data, LEITURA).body()).get("dias").get(0);
            atual = dia.get("quantidadeLancamentos").asLong();
            if (atual == esperado) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Esperava " + esperado + " lançamentos em " + data + ", havia " + atual);
    }

    private static void conferir(JsonNode dia, String saldoInicial, String saldoFinal) {
        assertThat(dia.get("saldoInicial").decimalValue()).isEqualByComparingTo(saldoInicial);
        assertThat(dia.get("saldoFinal").decimalValue()).isEqualByComparingTo(saldoFinal);
    }

    private HttpResponse<String> get(String caminho, String escopos) throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(
                URI.create("http://localhost:" + porta + "/api/v1/consolidados" + caminho)).GET();
        if (escopos != null) {
            r.header("Authorization", "Bearer " + token(loja, escopos));
        }
        return HTTP.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static boolean chegouNaDlq(String esperado) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, UUID.randomUUID().toString(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (var consumidor = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumidor.subscribe(List.of(TOPICO + ".dlq"));
            Instant limite = Instant.now().plusSeconds(30);
            while (Instant.now().isBefore(limite)) {
                for (var registro : consumidor.poll(Duration.ofMillis(500))) {
                    if (esperado.equals(registro.value())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
