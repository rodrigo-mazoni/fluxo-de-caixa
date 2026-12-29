package br.com.fluxocaixa.lancamentos;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.dialect.Dialects;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/** Compara o que o serviço faz com o que docs/contratos promete a quem integra. */
public final class Contrato {

    private static final Path PASTA = Path.of("..", "docs", "contratos");
    // BigDecimal: em ponto flutuante, 150.75 poderia não ser múltiplo de 0.01.
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private static final JsonNode API = new YAMLMapper().readTree(PASTA.resolve("openapi.yaml").toFile());
    private static final SchemaRegistry OPENAPI = SchemaRegistry.withDialect(Dialects.getOpenApi30());
    private static final JsonNode SCHEMA_EVENTO =
            JSON.readTree(PASTA.resolve("lancamento-registrado.v1.schema.json").toFile());
    private static final Schema EVENTO =
            SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(SCHEMA_EVENTO);

    private Contrato() {
    }

    /** O status precisa estar documentado para a rota, e o corpo precisa seguir o formato descrito. */
    static HttpResponse<String> conferir(HttpResponse<String> r) {
        String metodo = r.request().method();
        String caminho = r.request().uri().getPath();
        String rota = API.get("paths").propertyNames().stream()
                .filter(modelo -> caminho.matches(modelo.replaceAll("\\{[^}]+}", "[^/]+")))
                .findFirst().orElseThrow(() -> new AssertionError("Rota fora do contrato: " + caminho));
        String onde = metodo + " " + rota + " -> " + r.statusCode();

        JsonNode resposta = API.at("/paths/" + rota.replace("/", "~1") + "/" + metodo.toLowerCase()
                + "/responses/" + r.statusCode());
        assertThat(resposta.isMissingNode()).as("status fora do contrato: " + onde).isFalse();
        if (resposta.has("$ref")) {
            resposta = API.at(resposta.get("$ref").asString().substring(1));
        }
        String tipo = r.headers().firstValue("Content-Type").orElse("").split(";")[0];
        JsonNode conteudo = resposta.get("content").get(tipo);
        assertThat(conteudo).as("tipo de conteúdo \"" + tipo + "\" fora do contrato: " + onde).isNotNull();

        ObjectNode schema = (ObjectNode) conteudo.get("schema").deepCopy();
        schema.set("components", API.get("components")); // alvo dos $ref
        assertThat(OPENAPI.getSchema(schema).validate(JSON.readTree(r.body()),
                contexto -> contexto.executionConfig(c -> c.formatAssertionsEnabled(true))))
                .as("corpo fora do contrato: " + onde + " " + r.body()).isEmpty();
        return r;
    }

    public static void conferirEvento(String payload) {
        assertThat(EVENTO.validate(JSON.readTree(payload),
                contexto -> contexto.executionConfig(c -> c.formatAssertionsEnabled(true))))
                .as("evento fora do contrato: " + payload).isEmpty();
    }

    public static String exemploDeEvento() {
        return SCHEMA_EVENTO.get("examples").get(0).toString();
    }

    /** Rota nova sem documentação, ou documentada e inexistente, aparece como diferença. */
    static void conferirRotas(RequestMappingHandlerMapping rotas, String prefixo) {
        Set<String> implementadas = new TreeSet<>();
        rotas.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().stream()
                .filter(caminho -> caminho.startsWith(prefixo))
                .forEach(caminho -> info.getMethodsCondition().getMethods()
                        .forEach(metodo -> implementadas.add(metodo + " " + caminho))));
        Set<String> documentadas = new TreeSet<>();
        API.get("paths").propertyNames().stream().filter(caminho -> caminho.startsWith(prefixo))
                .forEach(caminho -> API.get("paths").get(caminho).propertyNames()
                        .forEach(metodo -> documentadas.add(metodo.toUpperCase() + " " + caminho)));
        assertThat(implementadas).isNotEmpty().isEqualTo(documentadas);
    }
}
