package br.com.fluxocaixa.lancamentos.infrastructure.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Sem saber quem registra, nada entra no livro. */
class AutorDoTokenTest {

    private final AutorDoToken autor = new AutorDoToken();

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void usaQuemOTokenIdentifica() {
        autenticar(token("ana-id"));

        assertThat(autor.id()).isEqualTo("ana-id");
    }

    @Test
    void recusaTokenSemAutorValido() {
        recusa(token(null));
        recusa(token(" "));
        recusa(token("x".repeat(256)));
        recusa(new TestingAuthenticationToken("alguem", "senha"));
        recusa(null);
    }

    private void recusa(Authentication autenticacao) {
        autenticar(autenticacao);
        assertThatThrownBy(autor::id).isInstanceOf(AccessDeniedException.class);
    }

    private static void autenticar(Authentication autenticacao) {
        SecurityContextHolder.getContext().setAuthentication(autenticacao);
    }

    private static Authentication token(String sub) {
        Jwt.Builder jwt = Jwt.withTokenValue("t").header("alg", "none").claim("scope", "x");
        return new JwtAuthenticationToken((sub == null ? jwt : jwt.subject(sub)).build());
    }
}
