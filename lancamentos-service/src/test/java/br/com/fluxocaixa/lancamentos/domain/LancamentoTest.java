package br.com.fluxocaixa.lancamentos.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LancamentoTest {

    private static final UUID LOJA = UUID.randomUUID();
    /** 01:30 UTC do dia 11 ainda é 22:30 do dia 10 em São Paulo. */
    private static final Clock RELOGIO =
            Clock.fixed(Instant.parse("2026-03-11T01:30:00Z"), ZoneId.of("America/Sao_Paulo"));
    private static final LocalDate HOJE = LocalDate.of(2026, 3, 10);

    private static Lancamento novo(String valor, LocalDate data) {
        return Lancamento.registrar(LOJA, TipoLancamento.CREDITO, new BigDecimal(valor), data, " Venda ", "ana", RELOGIO);
    }

    @Test
    void registraNormalizandoValorEDescricao() {
        Lancamento l = novo("10.5", HOJE);

        assertThat(l.valor()).isEqualTo(new BigDecimal("10.50"));
        assertThat(l.descricao()).isEqualTo("Venda");
        assertThat(l.estornoDe()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.001", "10.999", "10000000000000.00"})
    void recusaValorInvalidoEmVezDeArredondar(String valor) {
        assertThatThrownBy(() -> novo(valor, HOJE))
                .isInstanceOfSatisfying(RegraDeNegocioException.class,
                        e -> assertThat(e.codigo()).isEqualTo("VALOR_INVALIDO"));
    }

    @Test
    void usaODiaDoComercianteParaDecidirSeADataEFutura() {
        assertThat(novo("1", HOJE).data()).isEqualTo(HOJE);
        assertThatThrownBy(() -> novo("1", HOJE.plusDays(1)))
                .isInstanceOfSatisfying(RegraDeNegocioException.class,
                        e -> assertThat(e.codigo()).isEqualTo("DATA_FUTURA"));
    }

    @Test
    void aceitaLancamentoRetroativo() {
        assertThat(novo("1", HOJE.minusDays(30)).data()).isEqualTo(HOJE.minusDays(30));
    }

    @Test
    void recusaDataForaDosLimites() {
        for (LocalDate data : new LocalDate[]{LocalDate.MIN, LocalDate.of(202, 1, 10), LocalDate.of(1999, 12, 31)}) {
            assertThatThrownBy(() -> novo("1", data))
                    .isInstanceOfSatisfying(RegraDeNegocioException.class,
                            e -> assertThat(e.codigo()).isEqualTo("DATA_INVALIDA"));
        }
        assertThat(novo("1", LocalDate.of(2000, 1, 1)).data()).isEqualTo(LocalDate.of(2000, 1, 1));
    }

    @Test
    void recusaCaractereNuloNaDescricao() {
        assertThatThrownBy(() -> Lancamento.registrar(LOJA, TipoLancamento.CREDITO, BigDecimal.ONE, HOJE,
                "a\0b", "ana", RELOGIO))
                .isInstanceOfSatisfying(RegraDeNegocioException.class,
                        e -> assertThat(e.codigo()).isEqualTo("DESCRICAO_INVALIDA"));
    }

    @Test
    void estornoInverteOTipoEEntraNaDataCorrente() {
        Lancamento original = novo("80", HOJE.minusDays(5));
        Lancamento estorno = original.estornar("bruno", RELOGIO);

        assertThat(estorno.tipo()).isEqualTo(TipoLancamento.DEBITO);
        assertThat(estorno.valor()).isEqualTo(original.valor());
        assertThat(estorno.data()).isEqualTo(HOJE);
        assertThat(estorno.estornoDe()).isEqualTo(original.id());
        assertThat(original.registradoPor()).isEqualTo("ana");
        assertThat(estorno.registradoPor()).isEqualTo("bruno");
    }

    @Test
    void naoEstornaUmEstorno() {
        Lancamento estorno = novo("80", HOJE).estornar("bruno", RELOGIO);

        assertThatThrownBy(() -> estorno.estornar("bruno", RELOGIO))
                .isInstanceOfSatisfying(RegraDeNegocioException.class,
                        e -> assertThat(e.codigo()).isEqualTo("ESTORNO_DE_ESTORNO"));
    }
}
