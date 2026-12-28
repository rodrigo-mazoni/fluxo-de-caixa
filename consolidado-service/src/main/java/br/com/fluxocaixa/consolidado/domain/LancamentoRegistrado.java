package br.com.fluxocaixa.consolidado.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** O fato de lançamentos na linguagem deste contexto: só o que interessa ao saldo. */
public record LancamentoRegistrado(UUID eventoId, UUID comercianteId, boolean credito,
                                   BigDecimal valor, LocalDate data, Instant ocorridoEm) {

    public BigDecimal valorCredito() {
        return credito ? valor : BigDecimal.ZERO;
    }

    public BigDecimal valorDebito() {
        return credito ? BigDecimal.ZERO : valor;
    }
}
