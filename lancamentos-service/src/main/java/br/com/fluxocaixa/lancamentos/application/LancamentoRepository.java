package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** Porta de persistência. Toda leitura exige o comerciante: não existe busca sem dono. */
public interface LancamentoRepository {

    /** @return falso se a chave de idempotência ou o estorno já existirem */
    boolean inserir(Lancamento lancamento, String chaveIdempotencia);

    Optional<Lancamento> buscarPorChave(UUID comercianteId, String chaveIdempotencia);

    Optional<Lancamento> buscarPorId(UUID comercianteId, UUID id);

    Optional<Lancamento> buscarEstornoDe(UUID comercianteId, UUID lancamentoId);

    PaginaLancamentos listar(UUID comercianteId, LocalDate data, long cursor, int limite);
}
