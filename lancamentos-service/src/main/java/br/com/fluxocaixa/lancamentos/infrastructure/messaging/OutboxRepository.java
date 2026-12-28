package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class OutboxRepository {

    public record Mensagem(long sequencia, String chave, String payload, String traceparent) {
    }

    public record Pendencia(long quantidade, double idadeSegundos) {
    }

    private final JdbcTemplate jdbc;

    public OutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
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

    public int expurgar(int diasRetencao) {
        return jdbc.update("DELETE FROM outbox WHERE publicado_em < now() - make_interval(days => ?)", diasRetencao);
    }
}
