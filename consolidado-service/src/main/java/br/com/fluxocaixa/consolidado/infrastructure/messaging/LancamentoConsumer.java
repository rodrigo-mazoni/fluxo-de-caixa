package br.com.fluxocaixa.consolidado.infrastructure.messaging;

import br.com.fluxocaixa.consolidado.application.ConsolidacaoService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class LancamentoConsumer {

    private final TradutorDeEvento tradutor;
    private final ConsolidacaoService consolidacao;
    private final Counter aplicados;
    private final Counter repetidos;

    public LancamentoConsumer(TradutorDeEvento tradutor, ConsolidacaoService consolidacao, MeterRegistry metricas) {
        this.tradutor = tradutor;
        this.consolidacao = consolidacao;
        this.aplicados = metricas.counter("consolidado.eventos", "resultado", "aplicado");
        this.repetidos = metricas.counter("consolidado.eventos", "resultado", "repetido");
    }

    @KafkaListener(topics = "${app.kafka.topico-lancamentos}")
    public void receber(String payload) {
        boolean aplicado = consolidacao.aplicar(tradutor.traduzir(payload));
        (aplicado ? aplicados : repetidos).increment();
    }
}
