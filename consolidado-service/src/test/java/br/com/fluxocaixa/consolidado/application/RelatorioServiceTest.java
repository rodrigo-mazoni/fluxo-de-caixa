package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.Periodo;
import br.com.fluxocaixa.consolidado.domain.SaldoDiario;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RelatorioServiceTest {

    @Test
    void informaQuandoNaoHaMovimento() {
        var servico = new RelatorioService(new SemMovimento());

        Relatorio relatorio = servico.gerar(UUID.randomUUID(), Periodo.de(LocalDate.of(2026, 1, 1)));

        assertThat(relatorio.atualizadoEm()).isNull();
    }

    private static class SemMovimento implements ConsultaDeSaldo {
        @Override
        public List<SaldoDiario> consultar(UUID comercianteId, Periodo periodo) {
            return List.of();
        }

        @Override
        public Optional<Instant> ultimaAtualizacao(UUID comercianteId) {
            return Optional.empty();
        }
    }
}
