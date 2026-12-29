package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** Porta de persistência. Toda leitura exige o comerciante: não existe busca sem dono. */
public interface LancamentoRepository {

    /** @return falso se o comerciante já usou a chave de idempotência */
    boolean inserir(Lancamento lancamento, String chaveIdempotencia);

    /** @return falso se o lançamento original já tiver sido estornado */
    boolean inserirEstorno(Lancamento estorno);

    Optional<Lancamento> buscarPorChave(UUID comercianteId, String chaveIdempotencia);

    Optional<Lancamento> buscarPorId(UUID comercianteId, UUID id);

    Optional<Lancamento> buscarEstornoDe(UUID comercianteId, UUID lancamentoId);

    PaginaLancamentos listar(UUID comercianteId, LocalDate data, long cursor, int limite);
}
