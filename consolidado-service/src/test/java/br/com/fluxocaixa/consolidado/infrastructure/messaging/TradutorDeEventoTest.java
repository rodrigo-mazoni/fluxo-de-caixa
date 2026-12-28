package br.com.fluxocaixa.consolidado.infrastructure.messaging;

import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Teste de contrato do lado consumidor: o exemplo é o mesmo publicado em docs/contratos. */
class TradutorDeEventoTest {

    private static final String EXEMPLO = """
            {"eventoId":"7b0c7f0e-3c39-4a0e-9d0a-0f6f1f6b2a11","versao":1,"ocorridoEm":"2026-01-10T13:45:00Z",
             "lancamentoId":"7b0c7f0e-3c39-4a0e-9d0a-0f6f1f6b2a11",
             "comercianteId":"11111111-1111-4111-8111-111111111111",
             "tipo":"DEBITO","valor":"150.75","data":"2026-01-10"}""";

    private final TradutorDeEvento tradutor = new TradutorDeEvento(JsonMapper.builder().build());

    @Test
    void traduzOContratoV1() {
        LancamentoRegistrado l = tradutor.traduzir(EXEMPLO);

        assertThat(l.valorDebito()).isEqualTo(new BigDecimal("150.75"));
        assertThat(l.valorCredito()).isEqualTo(BigDecimal.ZERO);
        assertThat(l.data()).isEqualTo(LocalDate.of(2026, 1, 10));
    }

    @Test
    void ignoraCampoNovoParaOProdutorPoderEvoluir() {
        String comCampoNovo = EXEMPLO.replace("\"versao\":1", "\"versao\":1,\"canal\":\"PDV\"");

        assertThat(tradutor.traduzir(comCampoNovo).credito()).isFalse();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"versao\":1          | \"versao\":2",
            "\"tipo\":\"DEBITO\"   | \"tipo\":\"PIX\"",
            "\"valor\":\"150.75\"  | \"valor\":\"-1\"",
            "\"valor\":\"150.75\"  | \"valor\":\"1.234\"",
            "\"data\":\"2026-01-10\" | \"data\":\"10/01/2026\"",
            "\"tipo\":\"DEBITO\",  | ''",
            "2026-01-10T13:45:00Z | ontem",
    })
    void recusaMensagemForaDoContrato(String de, String para) {
        assertThatThrownBy(() -> tradutor.traduzir(EXEMPLO.replace(de, para)))
                .isInstanceOf(EventoInvalidoException.class);
    }

    @Test
    void recusaTextoQueNaoEJson() {
        assertThatThrownBy(() -> tradutor.traduzir("isto não é json"))
                .isInstanceOf(EventoInvalidoException.class);
    }
}
