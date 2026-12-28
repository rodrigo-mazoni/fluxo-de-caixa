package br.com.fluxocaixa.lancamentos.infrastructure.web;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class ComercianteDoToken implements ComercianteAtual {

    private static final String CLAIM = "comerciante_id";

    @Override
    public UUID id() {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacao instanceof JwtAuthenticationToken jwt) {
            String valor = jwt.getToken().getClaimAsString(CLAIM);
            if (valor != null) {
                try {
                    return UUID.fromString(valor);
                } catch (IllegalArgumentException e) {
                    throw new AccessDeniedException("Claim " + CLAIM + " inválida");
                }
            }
        }
        throw new AccessDeniedException("Token sem a claim " + CLAIM);
    }
}
