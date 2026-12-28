package br.com.fluxocaixa.consolidado.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class SaldoDiarioTest {

    @Test
    void saldoFinalSomaOResultadoDoDiaAoSaldoInicial() {
        SaldoDiario dia = new SaldoDiario(LocalDate.of(2026, 1, 10), new BigDecimal("100.00"),
                new BigDecimal("50.00"), new BigDecimal("180.30"), 3);

        assertThat(dia.resultadoDoDia()).isEqualTo(new BigDecimal("-130.30"));
        assertThat(dia.saldoFinal()).isEqualTo(new BigDecimal("-30.30"));
    }
}
