package br.com.fluxocaixa.lancamentos.infrastructure.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Sem uma loja válida no token não há acesso: nunca se assume um dono. */
class ComercianteDoTokenTest {

    private final ComercianteDoToken comerciante = new ComercianteDoToken();

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void usaALojaDoToken() {
        UUID loja = UUID.randomUUID();
        autenticar(token("comerciante_id", loja.toString()));

        assertThat(comerciante.id()).isEqualTo(loja);
    }

    @Test
    void recusaTokenSemLojaValida() {
        recusa(token("outra", "x"));
        recusa(token("comerciante_id", "nao-e-uuid"));
        recusa(new TestingAuthenticationToken("alguem", "senha"));
        recusa(null);
    }

    private void recusa(Authentication autenticacao) {
        autenticar(autenticacao);
        assertThatThrownBy(comerciante::id).isInstanceOf(AccessDeniedException.class);
    }

    private static void autenticar(Authentication autenticacao) {
        SecurityContextHolder.getContext().setAuthentication(autenticacao);
    }

    private static Authentication token(String claim, String valor) {
        return new JwtAuthenticationToken(Jwt.withTokenValue("t").header("alg", "none").claim(claim, valor).build());
    }
}
