package br.com.fluxocaixa.lancamentos.infrastructure.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.kafka.support.ProducerListener;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class AplicacaoConfig {

    /** "Hoje" é o dia do comerciante, não o do servidor (que roda em UTC). */
    @Bean
    Clock relogio(@Value("${app.fuso-horario}") String fuso) {
        return Clock.system(ZoneId.of(fuso));
    }

    /**
     * Uma thread por tarefa agendada (publicar, medir, expurgar). O agendador padrão com threads virtuais
     * roda as tarefas de intervalo fixo em uma só: a métrica de atraso pararia justo enquanto há fila.
     */
    @Bean
    ThreadPoolTaskScheduler taskScheduler() {
        var agendador = new ThreadPoolTaskScheduler();
        agendador.setPoolSize(3);
        agendador.setThreadNamePrefix("agendador-");
        return agendador;
    }

    /** O registro de falha padrão copia o evento inteiro, com valor e loja, para o log. */
    @Bean
    ProducerListener<Object, Object> falhasDePublicacao() {
        var registro = new LoggingProducerListener<>();
        registro.setIncludeContents(false);
        return registro;
    }

    @Bean
    NewTopic topicoLancamentos(@Value("${app.kafka.topico-lancamentos}") String nome,
                               @Value("${app.kafka.particoes}") int particoes) {
        return TopicBuilder.name(nome).partitions(particoes).build();
    }
}
