package br.com.fluxocaixa.consolidado.infrastructure.messaging;

import br.com.fluxocaixa.consolidado.application.ConsolidacaoService;
import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
public class LancamentoConsumer {

    private final TradutorDeEvento tradutor;
    private final ConsolidacaoService consolidacao;
    private final Counter aplicados;
    private final Counter repetidos;
    private final Timer atraso;

    public LancamentoConsumer(TradutorDeEvento tradutor, ConsolidacaoService consolidacao, MeterRegistry metricas) {
        this.tradutor = tradutor;
        this.consolidacao = consolidacao;
        this.aplicados = metricas.counter("consolidado.eventos", "resultado", "aplicado");
        this.repetidos = metricas.counter("consolidado.eventos", "resultado", "repetido");
        this.atraso = Timer.builder("consolidado.atraso")
                .description("Do registro do lançamento até a entrada no saldo")
                .publishPercentileHistogram()
                .serviceLevelObjectives(Duration.ofSeconds(5))
                .minimumExpectedValue(Duration.ofMillis(10))
                .maximumExpectedValue(Duration.ofMinutes(10))
                .register(metricas);
    }

    @KafkaListener(topics = "${app.kafka.topico-lancamentos}")
    public void receber(String payload) {
        LancamentoRegistrado lancamento = tradutor.traduzir(payload);
        if (consolidacao.aplicar(lancamento)) {
            aplicados.increment();
            atraso.record(Duration.between(lancamento.ocorridoEm(), Instant.now()));
        } else {
            repetidos.increment();
        }
    }
}
