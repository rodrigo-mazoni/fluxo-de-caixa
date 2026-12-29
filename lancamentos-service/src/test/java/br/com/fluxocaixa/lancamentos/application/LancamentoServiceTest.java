package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LancamentoServiceTest {

    private static final UUID LOJA_A = UUID.randomUUID();
    private static final UUID LOJA_B = UUID.randomUUID();

    private final List<Lancamento> eventos = new ArrayList<>();
    private final LancamentoService servico =
            new LancamentoService(new RepositorioEmMemoria(), eventos::add, Clock.systemUTC());

    private static NovoLancamento novo(UUID loja, String chave, String valor) {
        return new NovoLancamento(loja, chave, TipoLancamento.CREDITO, new BigDecimal(valor),
                LocalDate.of(2026, 1, 10), "Venda", "ana");
    }

    @Test
    void registraEPublicaUmEvento() {
        ResultadoRegistro r = servico.registrar(novo(LOJA_A, "k1", "10"));

        assertThat(r.novo()).isTrue();
        assertThat(eventos).containsExactly(r.lancamento());
    }

    @Test
    void repeticaoDevolveOMesmoLancamentoSemNovoEvento() {
        ResultadoRegistro primeiro = servico.registrar(novo(LOJA_A, "k1", "10"));
        ResultadoRegistro segundo = servico.registrar(novo(LOJA_A, "k1", "10.00"));

        assertThat(segundo.novo()).isFalse();
        assertThat(segundo.lancamento().id()).isEqualTo(primeiro.lancamento().id());
        assertThat(eventos).hasSize(1);
    }

    @Test
    void mesmaChaveComOutroConteudoEConflito() {
        servico.registrar(novo(LOJA_A, "k1", "10"));

        assertThatThrownBy(() -> servico.registrar(novo(LOJA_A, "k1", "11")))
                .isInstanceOf(ConflitoDeIdempotenciaException.class);
    }

    @Test
    void chaveDeIdempotenciaNaoColideEntreComerciantes() {
        servico.registrar(novo(LOJA_A, "k1", "10"));

        assertThat(servico.registrar(novo(LOJA_B, "k1", "99")).novo()).isTrue();
    }

    @Test
    void comercianteNaoVeNemEstornaLancamentoDeOutro() {
        UUID id = servico.registrar(novo(LOJA_A, "k1", "10")).lancamento().id();

        assertThatThrownBy(() -> servico.buscar(LOJA_B, id)).isInstanceOf(LancamentoNaoEncontradoException.class);
        assertThatThrownBy(() -> servico.estornar(LOJA_B, id, "bruno")).isInstanceOf(LancamentoNaoEncontradoException.class);
    }

    @Test
    void estornarDuasVezesGeraUmUnicoEstorno() {
        UUID id = servico.registrar(novo(LOJA_A, "k1", "10")).lancamento().id();
        ResultadoRegistro primeiro = servico.estornar(LOJA_A, id, "ana");
        ResultadoRegistro segundo = servico.estornar(LOJA_A, id, "ana");

        assertThat(primeiro.novo()).isTrue();
        assertThat(segundo.novo()).isFalse();
        assertThat(segundo.lancamento().id()).isEqualTo(primeiro.lancamento().id());
        assertThat(eventos).hasSize(2);
    }

    private static class RepositorioEmMemoria implements LancamentoRepository {

        private final Map<UUID, Lancamento> porId = new HashMap<>();
        private final Map<String, UUID> porChave = new HashMap<>();

        @Override
        public boolean inserir(Lancamento l, String chave) {
            if (porChave.putIfAbsent(l.comercianteId() + chave, l.id()) != null) {
                return false;
            }
            porId.put(l.id(), l);
            return true;
        }

        @Override
        public boolean inserirEstorno(Lancamento estorno) {
            if (buscarEstornoDe(estorno.comercianteId(), estorno.estornoDe()).isPresent()) {
                return false;
            }
            porId.put(estorno.id(), estorno);
            return true;
        }

        @Override
        public Optional<Lancamento> buscarPorChave(UUID comercianteId, String chave) {
            return Optional.ofNullable(porChave.get(comercianteId + chave)).map(porId::get);
        }

        @Override
        public Optional<Lancamento> buscarPorId(UUID comercianteId, UUID id) {
            return Optional.ofNullable(porId.get(id)).filter(l -> l.comercianteId().equals(comercianteId));
        }

        @Override
        public Optional<Lancamento> buscarEstornoDe(UUID comercianteId, UUID id) {
            return porId.values().stream()
                    .filter(l -> l.comercianteId().equals(comercianteId) && id.equals(l.estornoDe())).findFirst();
        }

        @Override
        public PaginaLancamentos listar(UUID comercianteId, LocalDate data, long cursor, int limite) {
            throw new UnsupportedOperationException("coberto no teste de integração");
        }
    }
}
