package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Métricas de atraso (base do alerta principal) e expurgo do que já foi publicado. */
@Component
public class OutboxManutencao {

    private static final Logger log = LoggerFactory.getLogger(OutboxManutencao.class);

    private final OutboxRepository outbox;
    private final int diasRetencao;
    private volatile OutboxRepository.Pendencia pendencia = new OutboxRepository.Pendencia(0, 0);

    public OutboxManutencao(OutboxRepository outbox, MeterRegistry metricas,
                            @Value("${app.outbox.dias-retencao}") int diasRetencao) {
        this.outbox = outbox;
        this.diasRetencao = diasRetencao;
        Gauge.builder("outbox.pendentes", this, o -> o.pendencia.quantidade())
                .description("Eventos ainda não publicados no Kafka").register(metricas);
        Gauge.builder("outbox.idade.segundos", this, o -> o.pendencia.idadeSegundos())
                .description("Idade do evento pendente mais antigo").register(metricas);
    }

    @Scheduled(fixedDelayString = "${app.outbox.intervalo-medicao}")
    public void medir() {
        pendencia = outbox.pendencia();
    }

    // Logo após a partida e depois a cada intervalo. Horário fixo não serve: a máquina pode estar desligada nele.
    @Scheduled(initialDelayString = "${app.outbox.espera-expurgo}", fixedDelayString = "${app.outbox.intervalo-expurgo}")
    public void expurgar() {
        log.info("Outbox: {} eventos publicados foram expurgados", outbox.expurgar(diasRetencao));
    }
}
