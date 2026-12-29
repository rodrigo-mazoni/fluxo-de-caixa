package br.com.fluxocaixa.consolidado.infrastructure.messaging;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** O que aconteceu com cada evento recebido e quanto tempo ele levou para entrar no saldo. */
@Component
public class MetricasDeConsumo {

    private final Counter aplicados;
    private final Counter repetidos;
    private final Timer atraso;

    public MetricasDeConsumo(MeterRegistry metricas) {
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

    void aplicado(Instant ocorridoEm) {
        aplicados.increment();
        atraso.record(Duration.between(ocorridoEm, Instant.now()));
    }

    void repetido() {
        repetidos.increment();
    }
}
