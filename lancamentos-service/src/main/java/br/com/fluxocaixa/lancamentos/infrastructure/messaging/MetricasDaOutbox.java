package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import br.com.fluxocaixa.lancamentos.infrastructure.messaging.OutboxRepository.Pendencia;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Quanto falta publicar e há quanto tempo: a base do alerta principal. */
@Component
public class MetricasDaOutbox {

    private final OutboxRepository outbox;
    private volatile Pendencia pendencia = new Pendencia(0, 0);

    public MetricasDaOutbox(OutboxRepository outbox, MeterRegistry metricas) {
        this.outbox = outbox;
        Gauge.builder("outbox.pendentes", this, m -> m.pendencia.quantidade())
                .description("Eventos ainda não publicados no Kafka").register(metricas);
        Gauge.builder("outbox.idade.segundos", this, m -> m.pendencia.idadeSegundos())
                .description("Idade do evento pendente mais antigo").register(metricas);
    }

    @Scheduled(fixedDelayString = "${app.outbox.intervalo-medicao}")
    public void medir() {
        pendencia = outbox.pendencia();
    }
}
