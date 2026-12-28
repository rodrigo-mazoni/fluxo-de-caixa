package br.com.fluxocaixa.lancamentos;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.UUID;

/** Base com PostgreSQL real, iniciado uma vez por execução. O Kafka é declarado por quem precisa dele. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
// Fecha o contexto ao fim de cada classe: um publicador esquecido em segundo plano mexeria no banco da próxima.
@DirtiesContext
@Import(TesteDeIntegracao.Tokens.class)
abstract class TesteDeIntegracao {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    /**
     * Substitui a validação de assinatura: nos testes o token é "comerciante~escopos".
     * As regras de escopo e de isolamento entre comerciantes continuam sendo as de produção.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class Tokens {
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> {
                String[] partes = token.split("~");
                return Jwt.withTokenValue(token).header("alg", "none")
                        .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60))
                        .claim("comerciante_id", partes[0])
                        .claim("scope", partes[1].replace("+", " "))
                        .build();
            };
        }
    }

    static String token(UUID comerciante, String escopos) {
        return comerciante + "~" + escopos;
    }
}
