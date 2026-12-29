package br.com.fluxocaixa.lancamentos.infrastructure.web;

import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record LancamentoRequest(
        @NotNull(message = "Informe CREDITO ou DEBITO.") TipoLancamento tipo,
        @NotNull(message = "Informe o valor.")
        @Positive(message = "Deve ser maior que zero; o sinal é dado pelo tipo.")
        @Digits(integer = 13, fraction = 2, message = "Aceita até 13 dígitos inteiros e 2 casas decimais.")
        BigDecimal valor,
        @NotNull(message = "Informe a data, no formato AAAA-MM-DD.") LocalDate data,
        @Size(max = 255, message = "Aceita no máximo 255 caracteres.") String descricao) {
}
