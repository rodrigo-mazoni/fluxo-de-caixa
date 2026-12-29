package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import br.com.fluxocaixa.lancamentos.application.EventosDeLancamento;
import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OutboxEventos implements EventosDeLancamento {

    private final OutboxRepository outbox;
    private final JsonMapper json;
    private final RastroAtual rastro;

    public OutboxEventos(OutboxRepository outbox, JsonMapper json, RastroAtual rastro) {
        this.outbox = outbox;
        this.json = json;
        this.rastro = rastro;
    }

    /** MANDATORY: gravar o evento fora da transação do lançamento é erro de programação. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lancamentoRegistrado(Lancamento lancamento) {
        outbox.acrescentar(lancamento.id(), lancamento.comercianteId().toString(),
                json.writeValueAsString(LancamentoRegistradoEvento.de(lancamento)), rastro.traceparent());
    }
}
