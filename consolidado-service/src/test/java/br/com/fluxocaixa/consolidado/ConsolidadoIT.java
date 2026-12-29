package br.com.fluxocaixa.consolidado;

import br.com.fluxocaixa.consolidado.infrastructure.persistence.EventoProcessadoJdbcRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MeterRegistry metricas;
    @Autowired
    EventoProcessadoJdbcRepository eventosProcessados;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping rotas;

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
        double antes = descartados();
        String invalida = "invalida-" + UUID.randomUUID();
        publicar(invalida);
        publicar(evento("CREDITO", "1.00", "2026-01-10"));

        aguardarQuantidade("2026-01-10", 1);
        assertThat(chegouNaDlq(invalida)).isTrue();
        // A mensagem seguinte já foi consolidada, então o descarte anterior já foi contado.
        assertThat(descartados()).isEqualTo(antes + 1);
    }

    @Test
    void medeOAtrasoDoRegistroAteOSaldo() throws Exception {
        var atraso = metricas.get("consolidado.atraso").timer();
        long antes = atraso.count();
        publicar(evento("CREDITO", "1.00", "2026-01-10"));

        aguardarQuantidade("2026-01-10", 1);
        Instant limite = Instant.now().plusSeconds(5);
        while (atraso.count() == antes && Instant.now().isBefore(limite)) {
            Thread.sleep(50);
        }
        assertThat(atraso.count()).isGreaterThan(antes);
    }

    @Test
    void consultaTravadaEInterrompidaComoFalhaTransitoria() {
        assertThatThrownBy(() -> jdbc.execute("SELECT pg_sleep(30)"))
                .isInstanceOf(TransientDataAccessException.class);
    }

    @Test
    void expurgaSoAsMarcasAntigasMesmoAcimaDeUmLote() {
        jdbc.update("""
                INSERT INTO evento_processado (evento_id, processado_em)
                SELECT gen_random_uuid(), now() - interval '31 days' FROM generate_series(1, 10001)""");
        long recentes = jdbc.queryForObject(
                "SELECT count(*) FROM evento_processado WHERE processado_em > now() - interval '30 days'", Long.class);

        assertThat(eventosProcessados.expurgar(30)).isEqualTo(10001);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evento_processado", Long.class))
                .isGreaterThanOrEqualTo(recentes);
    }

    @Test
    void exigeTokenEEscopo() throws Exception {
        assertThat(get("/2026-01-10", null).statusCode()).isEqualTo(401);
        assertThat(get("/2026-01-10", "lancamentos.leitura").statusCode()).isEqualTo(403);
    }

    @Test
    void umaLojaNaoVeOSaldoDaOutra() throws Exception {
        publicar(evento("CREDITO", "10.00", "2026-01-10"));
        aguardarQuantidade("2026-01-10", 1);

        JsonNode outra = json.readTree(get(UUID.randomUUID(), "/2026-01-10", LEITURA).body());

        assertThat(outra.get("atualizadoEm").isNull()).isTrue();
        assertThat(outra.get("dias").get(0).get("quantidadeLancamentos").asLong()).isZero();
        assertThat(outra.get("dias").get(0).get("saldoFinal").decimalValue()).isZero();
    }

    @Test
    void asRotasSaoAsDoContrato() {
        Contrato.conferirRotas(rotas, "/api/v1/consolidados");
    }

    @Test
    void oErroApontaOParametroEOMotivo() throws Exception {
        JsonNode formato = json.readTree(get("?inicio=2026-01-01&fim=ontem", LEITURA).body());
        assertThat(formato.get("codigo").asString()).isEqualTo("REQUISICAO_INVALIDA");
        assertThat(formato.get("erros").get(0).get("campo").asString()).isEqualTo("fim");

        JsonNode ausente = json.readTree(get("?inicio=2026-01-01", LEITURA).body());
        assertThat(ausente.get("erros").get(0).get("campo").asString()).isEqualTo("fim");
    }

    @Test
    void validaOPeriodo() throws Exception {
        assertThat(get("?inicio=2026-01-02&fim=2026-01-01", LEITURA).statusCode()).isEqualTo(422);
        assertThat(get("/-999999999-01-01", LEITURA).statusCode()).isEqualTo(422);
        assertThat(get("/%2B999999999-12-31", LEITURA).statusCode()).isEqualTo(422);
        assertThat(get("/10-01-2026", LEITURA).statusCode()).isEqualTo(400);
    }

    private double descartados() {
        return metricas.get("consolidado.eventos").tag("resultado", "descartado").counter().count();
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
        return get(loja, caminho, escopos);
    }

    private HttpResponse<String> get(UUID comerciante, String caminho, String escopos) throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(
                URI.create("http://localhost:" + porta + "/api/v1/consolidados" + caminho)).GET();
        if (escopos != null) {
            r.header("Authorization", "Bearer " + token(comerciante, escopos));
        }
        return Contrato.conferir(HTTP.send(r.build(), HttpResponse.BodyHandlers.ofString()));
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
