package br.com.fluxocaixa.consolidado.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.CannotCreateTransactionException;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaConfigTest {

    @Test
    void bancoForaEReconhecidoMesmoEncapsulado() {
        assertThat(KafkaConfig.bancoIndisponivel(
                new RuntimeException(new CannotCreateTransactionException("sem conexão")))).isTrue();
        assertThat(KafkaConfig.bancoIndisponivel(new DataAccessResourceFailureException("caiu"))).isTrue();
    }

    @Test
    void erroDeDadosNaoFicaEmTentativaInfinita() {
        assertThat(KafkaConfig.bancoIndisponivel(new DataIntegrityViolationException("dado ruim"))).isFalse();
        assertThat(KafkaConfig.bancoIndisponivel(new NullPointerException())).isFalse();
    }
}
