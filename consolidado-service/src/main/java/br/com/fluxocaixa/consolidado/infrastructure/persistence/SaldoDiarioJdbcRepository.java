package br.com.fluxocaixa.consolidado.infrastructure.persistence;

import br.com.fluxocaixa.consolidado.application.SaldoDiarioRepository;
import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import br.com.fluxocaixa.consolidado.domain.SaldoDiario;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class SaldoDiarioJdbcRepository implements SaldoDiarioRepository {

    private static final int LOTE_EXPURGO = 10_000;

    private final JdbcTemplate jdbc;

    public SaldoDiarioJdbcRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean marcarProcessado(UUID eventoId) {
        return jdbc.update("INSERT INTO evento_processado (evento_id) VALUES (?) ON CONFLICT DO NOTHING",
                eventoId) == 1;
    }

    /** Soma feita pelo banco, em uma instrução: réplicas concorrentes não perdem atualização. */
    @Override
    public void somar(LancamentoRegistrado l) {
        jdbc.update("""
                INSERT INTO saldo_diario AS s
                    (comerciante_id, data, total_creditos, total_debitos, quantidade, atualizado_em)
                VALUES (?, ?, ?, ?, 1, clock_timestamp())
                ON CONFLICT (comerciante_id, data) DO UPDATE
                   SET total_creditos = s.total_creditos + excluded.total_creditos,
                       total_debitos  = s.total_debitos  + excluded.total_debitos,
                       quantidade     = s.quantidade + 1,
                       atualizado_em  = excluded.atualizado_em
                """, l.comercianteId(), l.data(), l.valorCredito(), l.valorDebito());
    }

    /**
     * O acumulado é calculado na leitura, não gravado. Assim um lançamento retroativo altera uma
     * única linha, em vez de forçar a reescrita do saldo de todos os dias seguintes.
     */
    @Override
    public List<SaldoDiario> consultar(UUID comercianteId, LocalDate inicio, LocalDate fim) {
        return jdbc.query("""
                WITH anterior AS (
                    SELECT coalesce(sum(total_creditos - total_debitos), 0) AS saldo
                      FROM saldo_diario
                     WHERE comerciante_id = ? AND data < ?
                ), dias AS (
                    SELECT d::date AS data,
                           coalesce(s.total_creditos, 0) AS creditos,
                           coalesce(s.total_debitos, 0)  AS debitos,
                           coalesce(s.quantidade, 0)     AS quantidade
                      FROM generate_series(?::date, ?::date, interval '1 day') AS d
                      LEFT JOIN saldo_diario s ON s.comerciante_id = ? AND s.data = d::date
                )
                SELECT dias.data, creditos, debitos, quantidade,
                       anterior.saldo + coalesce(sum(creditos - debitos) OVER (
                           ORDER BY dias.data ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING), 0) AS saldo_inicial
                  FROM dias CROSS JOIN anterior
                 ORDER BY dias.data
                """,
                (rs, n) -> new SaldoDiario(
                        rs.getObject("data", LocalDate.class),
                        rs.getBigDecimal("saldo_inicial").setScale(2),
                        rs.getBigDecimal("creditos").setScale(2),
                        rs.getBigDecimal("debitos").setScale(2),
                        rs.getLong("quantidade")),
                comercianteId, inicio, inicio, fim, comercianteId);
    }

    @Override
    public Optional<Instant> ultimaAtualizacao(UUID comercianteId) {
        OffsetDateTime maximo = jdbc.queryForObject(
                "SELECT max(atualizado_em) AS maximo FROM saldo_diario WHERE comerciante_id = ?",
                (rs, n) -> rs.getObject("maximo", OffsetDateTime.class), comercianteId);
        return Optional.ofNullable(maximo).map(OffsetDateTime::toInstant);
    }

    /** A retenção (30 dias) é maior que a do tópico (7 dias): o Kafka não reentrega algo já esquecido. */
    // Em lotes, para cada instrução caber no tempo limite.
    public int expurgarEventos(int diasRetencao) {
        int total = 0;
        int removidos;
        do {
            removidos = jdbc.update("""
                    DELETE FROM evento_processado WHERE evento_id IN (
                        SELECT evento_id FROM evento_processado
                         WHERE processado_em < now() - make_interval(days => ?) LIMIT ?)
                    """, diasRetencao, LOTE_EXPURGO);
            total += removidos;
        } while (removidos == LOTE_EXPURGO);
        return total;
    }
}
