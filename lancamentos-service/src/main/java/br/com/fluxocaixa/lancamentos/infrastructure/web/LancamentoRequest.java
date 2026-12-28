package br.com.fluxocaixa.lancamentos.infrastructure.web;

import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record LancamentoRequest(
        @NotNull TipoLancamento tipo,
        @NotNull @Positive @Digits(integer = 13, fraction = 2) BigDecimal valor,
        @NotNull LocalDate data,
        @Size(max = 255) String descricao) {
}
