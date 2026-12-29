package br.com.fluxocaixa.lancamentos.infrastructure.web;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** Usa a claim "sub", que não muda se o nome mudar e não expõe dado pessoal no livro. */
@Component
public class AutorDoToken implements AutorAtual {

    private static final int TAMANHO_MAXIMO = 255;

    @Override
    public String id() {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacao instanceof JwtAuthenticationToken jwt) {
            String autor = jwt.getToken().getSubject();
            if (autor != null && !autor.isBlank() && autor.length() <= TAMANHO_MAXIMO) {
                return autor;
            }
        }
        throw new AccessDeniedException("Token sem a claim sub");
    }
}
