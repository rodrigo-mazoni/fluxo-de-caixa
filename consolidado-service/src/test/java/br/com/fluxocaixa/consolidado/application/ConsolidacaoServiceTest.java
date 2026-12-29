package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ConsolidacaoServiceTest {

    @Test
    void eventoRepetidoNaoSomaDeNovo() {
        List<LancamentoRegistrado> somados = new ArrayList<>();
        var servico = new ConsolidacaoService(new HashSet<UUID>()::add, somados::add);
        var evento = new LancamentoRegistrado(UUID.randomUUID(), UUID.randomUUID(), true, BigDecimal.TEN,
                LocalDate.of(2026, 1, 10), Instant.EPOCH);

        assertThat(servico.aplicar(evento)).isTrue();
        assertThat(servico.aplicar(evento)).isFalse();
        assertThat(somados).containsExactly(evento);
    }
}
