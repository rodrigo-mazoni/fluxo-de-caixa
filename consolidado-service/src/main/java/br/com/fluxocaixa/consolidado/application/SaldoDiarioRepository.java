package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import br.com.fluxocaixa.consolidado.domain.SaldoDiario;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SaldoDiarioRepository {

    /** @return falso se o evento já tinha sido aplicado */
    boolean marcarProcessado(UUID eventoId);

    void somar(LancamentoRegistrado lancamento);

    /** Um item por dia do período, inclusive dias sem movimento. */
    List<SaldoDiario> consultar(UUID comercianteId, LocalDate inicio, LocalDate fim);

    Optional<Instant> ultimaAtualizacao(UUID comercianteId);
}
