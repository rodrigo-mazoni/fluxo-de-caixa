package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import br.com.fluxocaixa.consolidado.domain.SaldoDiario;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RelatorioServiceTest {

    private static final LocalDate INICIO = LocalDate.of(2026, 1, 1);
    private final RelatorioService servico = new RelatorioService(new SemMovimento());

    @Test
    void recusaPeriodoInvertidoOuLongoDemais() {
        assertThatThrownBy(() -> servico.gerar(UUID.randomUUID(), INICIO, INICIO.minusDays(1)))
                .isInstanceOf(PeriodoInvalidoException.class);
        assertThatThrownBy(() -> servico.gerar(UUID.randomUUID(), INICIO, INICIO.plusDays(93)))
                .isInstanceOf(PeriodoInvalidoException.class);
    }

    @Test
    void recusaDataForaDosLimitesAntesDeChegarAoBanco() {
        for (LocalDate data : List.of(LocalDate.MIN, LocalDate.of(1999, 12, 31), LocalDate.of(2101, 1, 1),
                LocalDate.MAX)) {
            assertThatThrownBy(() -> servico.gerar(UUID.randomUUID(), data, data))
                    .as(data.toString()).isInstanceOf(PeriodoInvalidoException.class);
        }
    }

    @Test
    void aceitaOPeriodoMaximoEInformaQuandoNaoHaMovimento() {
        Relatorio relatorio = servico.gerar(UUID.randomUUID(), INICIO, INICIO.plusDays(92));

        assertThat(relatorio.atualizadoEm()).isNull();
    }

    private static class SemMovimento implements SaldoDiarioRepository {
        @Override
        public boolean marcarProcessado(UUID eventoId) {
            return true;
        }

        @Override
        public void somar(LancamentoRegistrado lancamento) {
        }

        @Override
        public List<SaldoDiario> consultar(UUID comercianteId, LocalDate inicio, LocalDate fim) {
            return List.of();
        }

        @Override
        public Optional<Instant> ultimaAtualizacao(UUID comercianteId) {
            return Optional.empty();
        }
    }
}
