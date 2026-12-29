package br.com.fluxocaixa.consolidado.infrastructure.messaging;

import br.com.fluxocaixa.consolidado.application.ConsolidacaoService;
import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class LancamentoConsumer {

    private final TradutorDeEvento tradutor;
    private final ConsolidacaoService consolidacao;
    private final MetricasDeConsumo metricas;

    public LancamentoConsumer(TradutorDeEvento tradutor, ConsolidacaoService consolidacao,
                              MetricasDeConsumo metricas) {
        this.tradutor = tradutor;
        this.consolidacao = consolidacao;
        this.metricas = metricas;
    }

    @KafkaListener(topics = "${app.kafka.topico-lancamentos}")
    public void receber(String payload) {
        LancamentoRegistrado lancamento = tradutor.traduzir(payload);
        if (consolidacao.aplicar(lancamento)) {
            metricas.aplicado(lancamento.ocorridoEm());
        } else {
            metricas.repetido();
        }
    }
}
