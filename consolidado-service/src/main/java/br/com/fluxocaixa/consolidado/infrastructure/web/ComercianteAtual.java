package br.com.fluxocaixa.consolidado.infrastructure.web;

import java.util.UUID;

/** Identidade do comerciante da requisição. Vem sempre do token, nunca da URL ou do corpo. */
public interface ComercianteAtual {

    UUID id();
}
