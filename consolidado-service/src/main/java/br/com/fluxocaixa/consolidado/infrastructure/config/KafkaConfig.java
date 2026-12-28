package br.com.fluxocaixa.consolidado.infrastructure.config;

import br.com.fluxocaixa.consolidado.infrastructure.messaging.EventoInvalidoException;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.TransactionException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    @Bean
    NewTopic topicoLancamentos(@Value("${app.kafka.topico-lancamentos}") String nome,
                               @Value("${app.kafka.particoes}") int particoes) {
        return TopicBuilder.name(nome).partitions(particoes).build();
    }

    @Bean
    NewTopic topicoDlq(@Value("${app.kafka.topico-dlq}") String nome) {
        return TopicBuilder.name(nome).partitions(1).build();
    }

    /**
     * Três destinos conforme a causa:
     * mensagem fora do contrato -> DLQ imediata;
     * banco indisponível        -> insiste sem limite (o evento é bom, o ambiente é que não está);
     * erro inesperado           -> 3 novas tentativas e DLQ, para não travar a partição.
     */
    // O nome do bean não pode ser "tratadorDeErros": é o do TratadorDeErros da camada web.
    @Bean
    DefaultErrorHandler tratadorDeErrosDoKafka(KafkaTemplate<String, String> kafka, MeterRegistry metricas,
                                        @Value("${app.kafka.topico-dlq}") String dlq) {
        var recuperador = new DeadLetterPublishingRecoverer(kafka,
                (registro, erro) -> new TopicPartition(dlq, 0));
        // Um evento na DLQ é dinheiro fora do saldo: precisa virar alerta, não só uma mensagem guardada.
        var descartados = metricas.counter("consolidado.eventos", "resultado", "descartado");
        var tratador = new DefaultErrorHandler((registro, erro) -> {
            recuperador.accept(registro, erro);
            descartados.increment();
            log.error("Evento enviado à DLQ: partição {}, offset {}", registro.partition(), registro.offset());
        }, new FixedBackOff(1000, 3));
        tratador.addNotRetryableExceptions(EventoInvalidoException.class);
        tratador.setBackOffFunction((registro, erro) -> bancoIndisponivel(erro) ? semLimite() : null);
        return tratador;
    }

    static boolean bancoIndisponivel(Throwable erro) {
        for (Throwable causa = erro; causa != null; causa = causa.getCause()) {
            if (causa instanceof TransientDataAccessException
                    || causa instanceof DataAccessResourceFailureException
                    || causa instanceof TransactionException) {
                return true;
            }
        }
        return false;
    }

    private static BackOff semLimite() {
        var espera = new ExponentialBackOff(1000, 2);
        espera.setMaxInterval(30_000);
        return espera;
    }
}
