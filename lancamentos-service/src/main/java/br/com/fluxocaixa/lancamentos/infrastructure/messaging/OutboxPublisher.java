package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import br.com.fluxocaixa.lancamentos.infrastructure.messaging.OutboxRepository.Mensagem;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Leva os eventos da outbox ao Kafka com garantia "pelo menos uma vez". Se o processo morrer entre
 * a confirmação do Kafka e o commit, o evento é reenviado; o consumidor descarta a repetição.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transacao;
    private final String topico;
    private final int tamanhoLote;

    public OutboxPublisher(OutboxRepository outbox, KafkaTemplate<String, String> kafka,
                           TransactionTemplate transacao,
                           @Value("${app.kafka.topico-lancamentos}") String topico,
                           @Value("${app.outbox.tamanho-lote}") int tamanhoLote) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.transacao = transacao;
        this.topico = topico;
        this.tamanhoLote = tamanhoLote;
    }

    @Scheduled(fixedDelayString = "${app.outbox.intervalo}")
    public void publicarPendentes() {
        try {
            int publicadas;
            do {
                publicadas = transacao.execute(status -> publicarLote());
            } while (publicadas == tamanhoLote);
        } catch (RuntimeException e) {
            // Nada se perde: as linhas continuam pendentes e o próximo ciclo tenta de novo.
            log.warn("Falha ao publicar a outbox; nova tentativa no próximo ciclo: {}", e.toString());
        }
    }

    private int publicarLote() {
        List<Mensagem> mensagens = outbox.reservar(tamanhoLote);
        List<CompletableFuture<?>> envios = new ArrayList<>(mensagens.size());
        for (Mensagem m : mensagens) {
            try {
                envios.add(kafka.send(registro(m)));
            } catch (RuntimeException e) {
                // Broker fora: não adianta insistir no restante do lote.
                log.warn("Kafka indisponível: {}", e.toString());
                break;
            }
        }
        List<Long> confirmadas = new ArrayList<>(envios.size());
        for (int i = 0; i < envios.size(); i++) {
            if (confirmado(envios.get(i))) {
                confirmadas.add(mensagens.get(i).sequencia());
            }
        }
        if (!confirmadas.isEmpty()) {
            outbox.marcarPublicadas(confirmadas);
        }
        return confirmadas.size();
    }

    /** Devolve ao evento o rastro da requisição que o originou, que se perderia ao passar pelo banco. */
    private ProducerRecord<String, String> registro(Mensagem m) {
        var registro = new ProducerRecord<>(topico, m.chave(), m.payload());
        if (m.traceparent() != null) {
            registro.headers().add("traceparent", m.traceparent().getBytes(StandardCharsets.UTF_8));
        }
        return registro;
    }

    /** O prazo real é o delivery.timeout.ms do produtor (10 s); este limite é só uma rede de proteção. */
    private boolean confirmado(CompletableFuture<?> envio) {
        try {
            envio.get(15, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            log.warn("Evento não confirmado pelo Kafka: {}", e.toString());
            return false;
        }
    }
}
