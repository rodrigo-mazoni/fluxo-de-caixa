package br.com.fluxocaixa.consolidado.infrastructure.persistence;

import br.com.fluxocaixa.consolidado.application.EventosProcessados;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class EventoProcessadoJdbcRepository implements EventosProcessados {

    private static final int LOTE_EXPURGO = 10_000;

    private final JdbcTemplate jdbc;

    public EventoProcessadoJdbcRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean marcar(UUID eventoId) {
        return jdbc.update("INSERT INTO evento_processado (evento_id) VALUES (?) ON CONFLICT DO NOTHING",
                eventoId) == 1;
    }

    /**
     * A retenção (30 dias) é maior que a do tópico (7 dias): o Kafka não reentrega algo já esquecido.
     * Em lotes, para cada instrução caber no tempo limite.
     */
    public int expurgar(int diasRetencao) {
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
