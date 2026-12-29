package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record NovoLancamento(
        UUID comercianteId,
        String chaveIdempotencia,
        TipoLancamento tipo,
        BigDecimal valor,
        LocalDate data,
        String descricao,
        String registradoPor) {
}
