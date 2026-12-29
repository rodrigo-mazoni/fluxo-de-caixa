package br.com.fluxocaixa.consolidado.infrastructure.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/** O filtro de segurança responde antes dos controladores; sem isto, 401 e 403 sairiam sem corpo. */
@Component
public class ErrosDeSeguranca implements AuthenticationEntryPoint, AccessDeniedHandler {

    // Continuam responsáveis pelo status e pelo cabeçalho WWW-Authenticate.
    private final BearerTokenAuthenticationEntryPoint semToken = new BearerTokenAuthenticationEntryPoint();
    private final BearerTokenAccessDeniedHandler semPermissao = new BearerTokenAccessDeniedHandler();
    private final JsonMapper json;

    public ErrosDeSeguranca(JsonMapper json) {
        this.json = json;
    }

    @Override
    public void commence(HttpServletRequest requisicao, HttpServletResponse resposta, AuthenticationException e)
            throws IOException {
        semToken.commence(requisicao, resposta, e);
        escrever(resposta, "NAO_AUTENTICADO", "Token ausente, vencido ou inválido.");
    }

    @Override
    public void handle(HttpServletRequest requisicao, HttpServletResponse resposta, AccessDeniedException e)
            throws IOException {
        semPermissao.handle(requisicao, resposta, e);
        escrever(resposta, "ACESSO_NEGADO", "O token não dá acesso a esta operação.");
    }

    private void escrever(HttpServletResponse resposta, String codigo, String detalhe) throws IOException {
        resposta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        resposta.getOutputStream().write(json.writeValueAsBytes(
                Problemas.de(HttpStatus.valueOf(resposta.getStatus()), codigo, detalhe)));
    }
}
