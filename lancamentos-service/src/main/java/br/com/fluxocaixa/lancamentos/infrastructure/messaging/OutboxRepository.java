package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class OutboxRepository {

    public record Mensagem(long sequencia, String chave, String payload, String traceparent) {
    }

    public record Pendencia(long quantidade, double idadeSegundos) {
    }

    private static final int LOTE_EXPURGO = 10_000;

    private final JdbcTemplate jdbc;

    public OutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void acrescentar(UUID eventoId, String chave, String payload, String traceparent) {
        jdbc.update("INSERT INTO outbox (evento_id, chave, payload, traceparent) VALUES (?, ?, ?, ?::varchar)",
                eventoId, chave, payload, traceparent);
    }

    /** SKIP LOCKED permite várias réplicas publicando em paralelo sem pegar a mesma linha. */
    public List<Mensagem> reservar(int limite) {
        return jdbc.query("""
                SELECT sequencia, chave, payload, traceparent
                  FROM outbox
                 WHERE publicado_em IS NULL
                 ORDER BY sequencia
                 LIMIT ?
                   FOR UPDATE SKIP LOCKED
                """,
                (rs, n) -> new Mensagem(rs.getLong("sequencia"), rs.getString("chave"), rs.getString("payload"),
                        rs.getString("traceparent")),
                limite);
    }

    public void marcarPublicadas(List<Long> sequencias) {
        jdbc.batchUpdate("UPDATE outbox SET publicado_em = now() WHERE sequencia = ?",
                sequencias.stream().map(s -> new Object[]{s}).toList());
    }

    public Pendencia pendencia() {
        return jdbc.queryForObject("""
                SELECT count(*) AS quantidade,
                       coalesce(extract(epoch FROM now() - min(criado_em)), 0) AS idade
                  FROM outbox
                 WHERE publicado_em IS NULL
                """, (rs, n) -> new Pendencia(rs.getLong("quantidade"), rs.getDouble("idade")));
    }

    /** Em lotes, para cada instrução caber no tempo limite e segurar poucas linhas por vez. */
    public int expurgar(int diasRetencao) {
        int total = 0;
        int removidos;
        do {
            removidos = jdbc.update("""
                    DELETE FROM outbox WHERE sequencia IN (
                        SELECT sequencia FROM outbox
                         WHERE publicado_em < now() - make_interval(days => ?) LIMIT ?)
                    """, diasRetencao, LOTE_EXPURGO);
            total += removidos;
        } while (removidos == LOTE_EXPURGO);
        return total;
    }
}
