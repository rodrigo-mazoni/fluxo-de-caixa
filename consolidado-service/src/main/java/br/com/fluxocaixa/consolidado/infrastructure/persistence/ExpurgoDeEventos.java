package br.com.fluxocaixa.consolidado.infrastructure.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpurgoDeEventos {

    private static final Logger log = LoggerFactory.getLogger(ExpurgoDeEventos.class);

    private final SaldoDiarioJdbcRepository saldos;
    private final int diasRetencao;

    public ExpurgoDeEventos(SaldoDiarioJdbcRepository saldos,
                            @Value("${app.eventos.dias-retencao}") int diasRetencao) {
        this.saldos = saldos;
        this.diasRetencao = diasRetencao;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "America/Sao_Paulo")
    public void expurgar() {
        log.info("{} marcas de evento processado foram expurgadas", saldos.expurgarEventos(diasRetencao));
    }
}
