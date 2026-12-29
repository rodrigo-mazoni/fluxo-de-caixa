package br.com.fluxocaixa.lancamentos.infrastructure.config;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Os testes de integração simulam o token; aqui vale o application.yml, com chaves e assinaturas de verdade. */
class ValidacaoDoTokenTest {

    private static final String EMISSOR = "http://localhost:8180/realms/fluxo-caixa";
    private static final String AUDIENCIA = "fluxo-caixa-api";
    private static RSAKey chave;
    private static HttpServer provedor;

    @BeforeAll
    static void publicarChaves() throws Exception {
        chave = new RSAKeyGenerator(2048).keyID("k1").generate();
        byte[] chaves = new JWKSet(chave.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        provedor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        provedor.createContext("/certs", troca -> {
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, chaves.length);
            try (var corpo = troca.getResponseBody()) {
                corpo.write(chaves);
            }
        });
        provedor.start();
    }

    @AfterAll
    static void parar() {
        provedor.stop(0);
    }

    @Test
    void aceitaOTokenDoEmissorConfigurado() {
        validar(decodificador -> assertThat(decodificador.decode(assinado(chave, EMISSOR, AUDIENCIA, 300))
                .getClaimAsString("comerciante_id")).isEqualTo("loja"));
    }

    @Test
    void recusaAssinaturaDeOutraChave() {
        recusa(assinado(novaChave(), EMISSOR, AUDIENCIA, 300));
    }

    @Test
    void recusaTokenSemAssinatura() {
        recusa(new PlainJWT(claims(EMISSOR, AUDIENCIA, 300)).serialize());
    }

    @Test
    void recusaOutroEmissor() {
        recusa(assinado(chave, "http://localhost:8180/realms/outro", AUDIENCIA, 300));
    }

    @Test
    void recusaTokenEmitidoParaOutraApi() {
        recusa(assinado(chave, EMISSOR, "outra-api", 300));
    }

    @Test
    void recusaTokenVencido() {
        recusa(assinado(chave, EMISSOR, AUDIENCIA, -120)); // além da tolerância de 60 s entre relógios
    }

    private static void recusa(String token) {
        validar(decodificador -> assertThatThrownBy(() -> decodificador.decode(token))
                .isInstanceOf(JwtException.class));
    }

    private static void validar(java.util.function.Consumer<JwtDecoder> verificacao) {
        new WebApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:"
                        + provedor.getAddress().getPort() + "/certs")
                .withConfiguration(AutoConfigurations.of(OAuth2ResourceServerAutoConfiguration.class))
                .run(contexto -> verificacao.accept(contexto.getBean(JwtDecoder.class)));
    }

    private static JWTClaimsSet claims(String emissor, String audiencia, long validade) {
        Instant agora = Instant.now();
        return new JWTClaimsSet.Builder().issuer(emissor).audience(audiencia).claim("comerciante_id", "loja")
                .issueTime(Date.from(agora.minusSeconds(600))).expirationTime(Date.from(agora.plusSeconds(validade)))
                .build();
    }

    private static String assinado(RSAKey com, String emissor, String audiencia, long validade) {
        try {
            var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(),
                    claims(emissor, audiencia, validade));
            token.sign(new RSASSASigner(com));
            return token.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static RSAKey novaChave() {
        try {
            return new RSAKeyGenerator(2048).keyID("k1").generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
