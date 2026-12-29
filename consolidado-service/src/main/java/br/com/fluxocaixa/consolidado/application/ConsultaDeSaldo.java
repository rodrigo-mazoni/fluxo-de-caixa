package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.Periodo;
import br.com.fluxocaixa.consolidado.domain.SaldoDiario;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Porta de leitura do saldo, usada só pelo relatório. */
public interface ConsultaDeSaldo {

    /** Um item por dia do período, inclusive dias sem movimento. */
    List<SaldoDiario> consultar(UUID comercianteId, Periodo periodo);

    Optional<Instant> ultimaAtualizacao(UUID comercianteId);
}
