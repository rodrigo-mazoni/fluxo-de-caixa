package br.com.fluxocaixa.consolidado.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Posição de um dia: o que entrou, o que saiu e o saldo acumulado antes e depois. */
public record SaldoDiario(LocalDate data, BigDecimal saldoInicial, BigDecimal totalCreditos,
                          BigDecimal totalDebitos, long quantidadeLancamentos) {

    public BigDecimal resultadoDoDia() {
        return totalCreditos.subtract(totalDebitos);
    }

    public BigDecimal saldoFinal() {
        return saldoInicial.add(resultadoDoDia());
    }
}
