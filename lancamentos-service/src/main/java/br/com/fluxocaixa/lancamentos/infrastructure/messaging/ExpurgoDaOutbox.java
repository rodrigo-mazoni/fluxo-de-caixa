package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Apaga da outbox o que já foi publicado há mais tempo que a retenção. */
@Component
public class ExpurgoDaOutbox {

    private static final Logger log = LoggerFactory.getLogger(ExpurgoDaOutbox.class);

    private final OutboxRepository outbox;
    private final int diasRetencao;

    public ExpurgoDaOutbox(OutboxRepository outbox, @Value("${app.outbox.dias-retencao}") int diasRetencao) {
        this.outbox = outbox;
        this.diasRetencao = diasRetencao;
    }

    // Logo após a partida e depois a cada intervalo. Horário fixo não serve: a máquina pode estar desligada nele.
    @Scheduled(initialDelayString = "${app.outbox.espera-expurgo}", fixedDelayString = "${app.outbox.intervalo-expurgo}")
    public void expurgar() {
        log.info("Outbox: {} eventos publicados foram expurgados", outbox.expurgar(diasRetencao));
    }
}
