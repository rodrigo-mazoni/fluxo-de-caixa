package br.com.fluxocaixa.lancamentos.infrastructure.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class AplicacaoConfig {

    /** "Hoje" é o dia do comerciante, não o do servidor (que roda em UTC). */
    @Bean
    Clock relogio(@Value("${app.fuso-horario}") String fuso) {
        return Clock.system(ZoneId.of(fuso));
    }

    @Bean
    NewTopic topicoLancamentos(@Value("${app.kafka.topico-lancamentos}") String nome,
                               @Value("${app.kafka.particoes}") int particoes) {
        return TopicBuilder.name(nome).partitions(particoes).build();
    }
}
