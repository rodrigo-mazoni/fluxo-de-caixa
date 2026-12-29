package br.com.fluxocaixa.consolidado.infrastructure.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpurgoDeEventos {

    private static final Logger log = LoggerFactory.getLogger(ExpurgoDeEventos.class);

    private final EventoProcessadoJdbcRepository eventos;
    private final int diasRetencao;

    public ExpurgoDeEventos(EventoProcessadoJdbcRepository eventos,
                            @Value("${app.eventos.dias-retencao}") int diasRetencao) {
        this.eventos = eventos;
        this.diasRetencao = diasRetencao;
    }

    // Horário fixo não serve: a máquina pode estar desligada nele. A espera inicial dá tempo de o Kafka apagar
    // o que venceu com a máquina desligada; esquecer a marca antes disso permitiria somar o evento de novo.
    @Scheduled(initialDelayString = "${app.eventos.espera-expurgo}", fixedDelayString = "${app.eventos.intervalo-expurgo}")
    public void expurgar() {
        log.info("{} marcas de evento processado foram expurgadas", eventos.expurgar(diasRetencao));
    }
}
