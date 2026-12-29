package br.com.fluxocaixa.consolidado.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PeriodoTest {

    private static final LocalDate INICIO = LocalDate.of(2026, 1, 1);

    @Test
    void recusaPeriodoInvertidoOuLongoDemais() {
        assertThatThrownBy(() -> new Periodo(INICIO, INICIO.minusDays(1)))
                .isInstanceOf(PeriodoInvalidoException.class);
        assertThatThrownBy(() -> new Periodo(INICIO, INICIO.plusDays(93)))
                .isInstanceOf(PeriodoInvalidoException.class);
    }

    @Test
    void recusaDataForaDosLimitesAntesDeChegarAoBanco() {
        for (LocalDate data : List.of(LocalDate.MIN, LocalDate.of(1999, 12, 31), LocalDate.of(2101, 1, 1),
                LocalDate.MAX)) {
            assertThatThrownBy(() -> Periodo.de(data))
                    .as(data.toString()).isInstanceOf(PeriodoInvalidoException.class);
        }
    }

    @Test
    void aceitaDeUmDiaAte93() {
        assertThat(Periodo.de(INICIO)).isEqualTo(new Periodo(INICIO, INICIO));
        assertThat(new Periodo(INICIO, INICIO.plusDays(92)).fim()).isEqualTo(INICIO.plusDays(92));
    }
}
