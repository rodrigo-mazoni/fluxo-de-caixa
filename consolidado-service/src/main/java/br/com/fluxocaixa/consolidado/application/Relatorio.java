package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.SaldoDiario;

import java.time.Instant;
import java.util.List;

/** {@code atualizadoEm} expõe a consistência eventual a quem consome; é nulo sem movimento algum. */
public record Relatorio(Instant atualizadoEm, List<SaldoDiario> dias) {
}
