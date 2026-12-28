package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import br.com.fluxocaixa.lancamentos.application.EventosDeLancamento;
import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OutboxEventos implements EventosDeLancamento {

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final RastroAtual rastro;

    public OutboxEventos(JdbcTemplate jdbc, JsonMapper json, RastroAtual rastro) {
        this.jdbc = jdbc;
        this.json = json;
        this.rastro = rastro;
    }

    /** MANDATORY: gravar o evento fora da transação do lançamento é erro de programação. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lancamentoRegistrado(Lancamento lancamento) {
        jdbc.update("INSERT INTO outbox (evento_id, chave, payload, traceparent) VALUES (?, ?, ?, ?::varchar)",
                lancamento.id(), lancamento.comercianteId().toString(),
                json.writeValueAsString(LancamentoRegistradoEvento.de(lancamento)),
                rastro.traceparent());
    }
}
