package br.com.fluxocaixa.lancamentos;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import br.com.fluxocaixa.lancamentos.infrastructure.messaging.OutboxRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LancamentosIT extends TesteDeIntegracao {

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");

    static {
        KAFKA.start();
    }

    private static final String TODOS = "lancamentos.escrita+lancamentos.leitura";
    private static final String VENDA = """
            {"tipo":"CREDITO","valor":150.75,"data":"2026-01-10","descricao":"Venda balcão"}""";

    @LocalServerPort
    int porta;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    JsonMapper json;
    @Autowired
    OutboxRepository outbox;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping rotas;

    private final UUID loja = UUID.randomUUID();

    private ApiLancamentos api(UUID comerciante, String escopos) {
        return new ApiLancamentos(porta, token(comerciante, escopos));
    }

    private JsonNode corpo(HttpResponse<String> r) {
        return json.readTree(r.body());
    }

    @Test
    void registraEPublicaOEventoNoKafka() {
        HttpResponse<String> r = api(loja, TODOS).registrar("k1", VENDA);

        assertThat(r.statusCode()).isEqualTo(201);
        String id = corpo(r).get("id").asString();
        assertThat(r.headers().firstValue("Location")).contains("/api/v1/lancamentos/" + id);

        ConsumerRecord<String, String> registro = aguardarEvento(loja);
        assertThat(new String(registro.headers().lastHeader("traceparent").value(), StandardCharsets.UTF_8))
                .matches("00-[0-9a-f]{32}-[0-9a-f]{16}-0[01]");
        Contrato.conferirEvento(registro.value());
        JsonNode evento = json.readTree(registro.value());
        assertThat(evento.get("lancamentoId").asString()).isEqualTo(id);
        assertThat(evento.get("valor").asString()).isEqualTo("150.75");
        assertThat(evento.has("descricao")).isFalse();
    }

    @Test
    void vinteRequisicoesSimultaneasComAMesmaChaveGeramUmLancamento() {
        ApiLancamentos api = api(loja, TODOS);
        List<HttpResponse<String>> respostas;
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            respostas = IntStream.range(0, 20)
                    .mapToObj(i -> CompletableFuture.supplyAsync(() -> api.registrar("corrida", VENDA), executor))
                    .toList().stream().map(CompletableFuture::join).toList();
        }

        assertThat(respostas.stream().filter(r -> r.statusCode() == 201)).hasSize(1);
        assertThat(respostas.stream().filter(r -> r.statusCode() == 200)).hasSize(19);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lancamento WHERE comerciante_id = ?",
                Long.class, loja)).isEqualTo(1);
    }

    @Test
    void mesmaChaveComOutroValorRetorna409() {
        api(loja, TODOS).registrar("k1", VENDA);

        HttpResponse<String> r = api(loja, TODOS).registrar("k1", VENDA.replace("150.75", "1.00"));

        assertThat(r.statusCode()).isEqualTo(409);
        assertThat(corpo(r).get("codigo").asString()).isEqualTo("CONFLITO_IDEMPOTENCIA");
    }

    @Test
    void validaAEntrada() {
        ApiLancamentos api = api(loja, TODOS);

        assertThat(api.registrar(null, VENDA).statusCode()).as("sem chave").isEqualTo(400);
        assertThat(api.registrar("k", VENDA.replace("150.75", "-1")).statusCode()).as("negativo").isEqualTo(400);
        assertThat(api.registrar("k", VENDA.replace("CREDITO", "PIX")).statusCode()).as("tipo").isEqualTo(400);
        assertThat(api.registrar("k", VENDA.replace("2026-01-10", "2999-01-01")).statusCode())
                .as("data futura").isEqualTo(422);
        assertThat(api.registrar("k", VENDA.replace("2026-01-10", "0202-01-10")).statusCode())
                .as("ano digitado errado").isEqualTo(422);
        assertThat(api.registrar("k", VENDA.replace("Venda", "a\\u0000b")).statusCode())
                .as("caractere nulo").isEqualTo(422);
        assertThat(api.registrar("k", VENDA.replace("Venda", "a\\ud800b")).statusCode())
                .as("metade de um par Unicode").isEqualTo(422);
        assertThat(api.obter("?data=%2B999999999-01-01").statusCode()).as("extrato").isEqualTo(422);
    }

    @Test
    void oErroApontaOCampoEOMotivo() {
        ApiLancamentos api = api(loja, TODOS);

        assertThat(erros(api.registrar("k", "{\"valor\":-1}")))
                .containsOnlyKeys("tipo", "valor", "data").containsEntry("tipo", "Informe CREDITO ou DEBITO.");
        assertThat(erros(api.registrar("k", VENDA.replace("CREDITO", "PIX")))).containsOnlyKeys("tipo");
        assertThat(erros(api.registrar("k", VENDA.replace("2026-01-10", "10/01/2026")))).containsOnlyKeys("data");
        assertThat(erros(api.registrar(null, VENDA))).containsOnlyKeys("Idempotency-Key");
        assertThat(erros(api.registrar("k".repeat(101), VENDA))).containsOnlyKeys("Idempotency-Key");
        assertThat(erros(api.obter(""))).containsOnlyKeys("data");
        assertThat(erros(api.obter("?data=2026-01-10&limite=201"))).containsOnlyKeys("limite");
        assertThat(erros(api.obter("/nao-e-uuid"))).containsOnlyKeys("id");
        assertThat(corpo(api.registrar("k", "{")).get("codigo").asString()).isEqualTo("REQUISICAO_INVALIDA");
    }

    private Map<String, String> erros(HttpResponse<String> r) {
        assertThat(r.statusCode()).isEqualTo(400);
        return corpo(r).get("erros").valueStream()
                .collect(Collectors.toMap(e -> e.get("campo").asString(), e -> e.get("mensagem").asString()));
    }

    @Test
    void asRotasSaoAsDoContrato() {
        Contrato.conferirRotas(rotas, "/api/v1/lancamentos");
    }

    /** A reconstrução do saldo monta o evento em SQL: precisa ser o mesmo que o serviço publica. */
    @Test
    void republicarOHistoricoGeraOMesmoEvento() throws Exception {
        UUID id = UUID.fromString(corpo(api(loja, TODOS).registrar("k1", VENDA)).get("id").asString());
        JsonNode original = json.readTree(payload(id));
        jdbc.update("DELETE FROM outbox WHERE evento_id = ?", id);

        jdbc.execute(Files.readString(Path.of("..", "scripts", "republicar-historico.sql")));

        String republicado = payload(id);
        Contrato.conferirEvento(republicado);
        JsonNode novo = json.readTree(republicado);
        assertThat(novo.propertyNames()).containsExactlyInAnyOrderElementsOf(original.propertyNames());
        original.propertyNames().stream().filter(campo -> !campo.equals("ocorridoEm"))
                .forEach(campo -> assertThat(novo.get(campo)).as(campo).isEqualTo(original.get(campo)));
        assertThat(Instant.parse(novo.get("ocorridoEm").asString()))
                .isEqualTo(Instant.parse(original.get("ocorridoEm").asString()));
    }

    private String payload(UUID evento) {
        return jdbc.queryForObject("SELECT payload FROM outbox WHERE evento_id = ?", String.class, evento);
    }

    @Test
    void exigeTokenEscopoEDono() {
        String id = corpo(api(loja, TODOS).registrar("k1", VENDA)).get("id").asString();

        assertThat(new ApiLancamentos(porta, null).obter("/" + id).statusCode()).isEqualTo(401);
        assertThat(api(loja, "lancamentos.leitura").registrar("k2", VENDA).statusCode()).isEqualTo(403);
        assertThat(api(UUID.randomUUID(), TODOS).obter("/" + id).statusCode()).as("outra loja").isEqualTo(404);
    }

    @Test
    void estornoEIdempotente() {
        String id = corpo(api(loja, TODOS).registrar("k1", VENDA)).get("id").asString();

        HttpResponse<String> primeiro = api(loja, TODOS).estornar(id);
        HttpResponse<String> segundo = api(loja, TODOS).estornar(id);

        assertThat(primeiro.statusCode()).isEqualTo(201);
        assertThat(corpo(primeiro).get("tipo").asString()).isEqualTo("DEBITO");
        assertThat(segundo.statusCode()).isEqualTo(200);
        assertThat(corpo(segundo).get("id")).isEqualTo(corpo(primeiro).get("id"));
    }

    @Test
    void listaPorCursorSemRepetirNemPular() {
        ApiLancamentos api = api(loja, TODOS);
        for (int i = 0; i < 5; i++) {
            api.registrar("k" + i, VENDA);
        }
        List<String> ids = new ArrayList<>();
        String cursor = "0";
        do {
            JsonNode pagina = corpo(api.obter("?data=2026-01-10&limite=2&cursor=" + cursor));
            pagina.get("itens").forEach(item -> ids.add(item.get("id").asString()));
            cursor = pagina.get("proximoCursor").isNull() ? null : pagina.get("proximoCursor").asString();
        } while (cursor != null);

        assertThat(ids).hasSize(5).doesNotHaveDuplicates();
    }

    @Test
    void guardaQuemRegistrouEQuemEstornou() {
        JsonNode registro = corpo(api(loja, TODOS).registrar("k1", VENDA));
        JsonNode estorno = corpo(api(loja, TODOS).estornar(registro.get("id").asString()));

        assertThat(registro.get("registradoPor").asString()).isEqualTo(AUTOR);
        assertThat(estorno.get("registradoPor").asString()).isEqualTo(AUTOR);
    }

    /** Nem um defeito no serviço alcança o livro: o usuário dele no banco só lê e acrescenta. */
    @Test
    void oServicoNaoTemPermissaoParaMexerNoLivro() {
        for (String comando : List.of("UPDATE lancamento SET valor = 1", "DELETE FROM lancamento",
                "TRUNCATE lancamento CASCADE", "ALTER TABLE lancamento DISABLE TRIGGER ALL", "DROP TABLE lancamento",
                "SELECT * FROM flyway_schema_history")) {
            assertThatThrownBy(() -> jdbc.execute(comando)).as(comando)
                    .hasRootCauseInstanceOf(SQLException.class).rootCause()
                    .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("42501");
        }
    }

    @Test
    void oBancoRecusaMudancaAteDoDono() {
        api(loja, TODOS).registrar("k1", VENDA);

        for (String comando : List.of("UPDATE lancamento SET valor = 1", "DELETE FROM lancamento",
                "TRUNCATE lancamento CASCADE")) {
            assertThatThrownBy(() -> comoDono().execute(comando)).as(comando).hasMessageContaining("imutável");
        }
        assertThatThrownBy(() -> comoDono().update("""
                INSERT INTO lancamento (id, comerciante_id, tipo, valor, data, criado_em)
                VALUES (gen_random_uuid(), ?, 'CREDITO', 1, '2026-01-10', now())""", loja))
                .as("sem autor").hasMessageContaining("ck_lancamento_autor");
    }

    @Test
    void consultaTravadaEInterrompidaComoFalhaTransitoria() {
        assertThatThrownBy(() -> jdbc.execute("SELECT pg_sleep(30)"))
                .isInstanceOf(TransientDataAccessException.class);
    }

    @Test
    void expurgaSoOPublicadoAntigoMesmoAcimaDeUmLote() {
        jdbc.update("""
                INSERT INTO outbox (evento_id, chave, payload, publicado_em)
                SELECT gen_random_uuid(), ?, '{}', now() - make_interval(days => CASE WHEN n <= 10001 THEN 8 ELSE 1 END)
                  FROM generate_series(1, 10003) n""", loja.toString());

        assertThat(outbox.expurgar(7)).isEqualTo(10001);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox WHERE chave = ?", Long.class, loja.toString()))
                .isEqualTo(2);
    }

    private static ConsumerRecord<String, String> aguardarEvento(UUID comerciante) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, UUID.randomUUID().toString(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (var consumidor = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumidor.subscribe(List.of("lancamentos.registrados.v1"));
            Instant limite = Instant.now().plusSeconds(30);
            while (Instant.now().isBefore(limite)) {
                for (var registro : consumidor.poll(Duration.ofMillis(500))) {
                    if (comerciante.toString().equals(registro.key())) {
                        return registro;
                    }
                }
            }
        }
        throw new AssertionError("O evento não chegou ao Kafka em 30 s");
    }
}
