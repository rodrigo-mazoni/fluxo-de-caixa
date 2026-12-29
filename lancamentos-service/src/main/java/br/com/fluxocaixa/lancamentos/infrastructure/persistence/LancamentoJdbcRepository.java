package br.com.fluxocaixa.lancamentos.infrastructure.persistence;

import br.com.fluxocaixa.lancamentos.application.LancamentoRepository;
import br.com.fluxocaixa.lancamentos.application.PaginaLancamentos;
import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class LancamentoJdbcRepository implements LancamentoRepository {

    private static final String COLUNAS =
            "sequencia, id, comerciante_id, tipo, valor, data, descricao, estorno_de, criado_em, registrado_por";

    private final JdbcTemplate jdbc;

    public LancamentoJdbcRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean inserir(Lancamento lancamento, String chaveIdempotencia) {
        return gravar(lancamento, chaveIdempotencia);
    }

    @Override
    public boolean inserirEstorno(Lancamento estorno) {
        return gravar(estorno, null);
    }

    /**
     * ON CONFLICT resolve a corrida entre duas requisições iguais: a segunda espera o commit da
     * primeira e recebe zero linhas, sem abortar a transação.
     */
    private boolean gravar(Lancamento l, String chaveIdempotencia) {
        int linhas = jdbc.update("""
                INSERT INTO lancamento
                    (id, comerciante_id, chave_idempotencia, tipo, valor, data, descricao, estorno_de, criado_em,
                     registrado_por)
                VALUES (?::uuid, ?::uuid, ?::varchar, ?, ?, ?, ?::varchar, ?::uuid, ?, ?)
                ON CONFLICT DO NOTHING
                """,
                l.id(), l.comercianteId(), chaveIdempotencia, l.tipo().name(), l.valor(), l.data(),
                l.descricao(), l.estornoDe(), OffsetDateTime.ofInstant(l.criadoEm(), ZoneOffset.UTC),
                l.registradoPor());
        return linhas == 1;
    }

    @Override
    public Optional<Lancamento> buscarPorChave(UUID comercianteId, String chaveIdempotencia) {
        return um("WHERE comerciante_id = ? AND chave_idempotencia = ?", comercianteId, chaveIdempotencia);
    }

    @Override
    public Optional<Lancamento> buscarPorId(UUID comercianteId, UUID id) {
        return um("WHERE comerciante_id = ? AND id = ?", comercianteId, id);
    }

    @Override
    public Optional<Lancamento> buscarEstornoDe(UUID comercianteId, UUID lancamentoId) {
        return um("WHERE comerciante_id = ? AND estorno_de = ?", comercianteId, lancamentoId);
    }

    @Override
    public PaginaLancamentos listar(UUID comercianteId, LocalDate data, long cursor, int limite) {
        // Busca um item a mais para saber se há próxima página sem um COUNT.
        List<Linha> linhas = jdbc.query("SELECT " + COLUNAS + """
                 FROM lancamento
                WHERE comerciante_id = ? AND data = ? AND sequencia > ?
                ORDER BY sequencia
                LIMIT ?
                """, LancamentoJdbcRepository::linha, comercianteId, data, cursor, limite + 1);
        boolean temMais = linhas.size() > limite;
        List<Linha> pagina = temMais ? linhas.subList(0, limite) : linhas;
        return new PaginaLancamentos(
                pagina.stream().map(Linha::lancamento).toList(),
                temMais ? pagina.get(limite - 1).sequencia() : null);
    }

    private Optional<Lancamento> um(String filtro, Object... parametros) {
        return jdbc.query("SELECT " + COLUNAS + " FROM lancamento " + filtro,
                        LancamentoJdbcRepository::linha, parametros)
                .stream().map(Linha::lancamento).findFirst();
    }

    private record Linha(long sequencia, Lancamento lancamento) {
    }

    private static Linha linha(ResultSet rs, int numero) throws SQLException {
        return new Linha(rs.getLong("sequencia"), new Lancamento(
                rs.getObject("id", UUID.class),
                rs.getObject("comerciante_id", UUID.class),
                TipoLancamento.valueOf(rs.getString("tipo")),
                rs.getBigDecimal("valor"),
                rs.getObject("data", LocalDate.class),
                rs.getString("descricao"),
                rs.getObject("estorno_de", UUID.class),
                rs.getObject("criado_em", OffsetDateTime.class).toInstant(),
                rs.getString("registrado_por")));
    }
}
