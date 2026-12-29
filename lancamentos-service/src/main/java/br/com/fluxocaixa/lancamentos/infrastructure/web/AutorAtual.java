package br.com.fluxocaixa.lancamentos.infrastructure.web;

/** Quem fez a requisição: a pessoa ou o sistema, e não a loja. Vem sempre do token. */
public interface AutorAtual {

    String id();
}
