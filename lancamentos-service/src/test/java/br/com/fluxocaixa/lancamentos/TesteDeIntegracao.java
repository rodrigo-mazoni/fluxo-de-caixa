package br.com.fluxocaixa.lancamentos;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.UUID;

/** Base com PostgreSQL real, iniciado uma vez por execução. O Kafka é declarado por quem precisa dele. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"management.server.port=0",
                "spring.kafka.properties.security.protocol=PLAINTEXT"})
// Fecha o contexto ao fim de cada classe: um publicador esquecido em segundo plano mexeria no banco da próxima.
@DirtiesContext
@Import(TesteDeIntegracao.Tokens.class)
abstract class TesteDeIntegracao {

    static final String AUTOR = "autor-do-teste";

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    /** Como em execução: o dono do banco só migra; o serviço usa o usuário restrito que a migração cria. */
    @DynamicPropertySource
    static void banco(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        propriedades.add("spring.flyway.user", POSTGRES::getUsername);
        propriedades.add("spring.flyway.password", POSTGRES::getPassword);
    }

    static JdbcTemplate comoDono() {
        return new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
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
                        .subject(AUTOR)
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
