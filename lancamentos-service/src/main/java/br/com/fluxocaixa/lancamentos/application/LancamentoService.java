package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import br.com.fluxocaixa.lancamentos.domain.RegrasDeLancamento;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Casos de uso de lançamentos. Nenhum deles depende do Kafka nem do serviço de consolidado:
 * a única dependência em tempo de requisição é o banco do próprio serviço.
 */
@Service
public class LancamentoService {

    private final LancamentoRepository repositorio;
    private final EventosDeLancamento eventos;
    private final Clock relogio;

    public LancamentoService(LancamentoRepository repositorio, EventosDeLancamento eventos, Clock relogio) {
        this.repositorio = repositorio;
        this.eventos = eventos;
        this.relogio = relogio;
    }

    @Transactional
    public ResultadoRegistro registrar(NovoLancamento novo) {
        Lancamento lancamento = Lancamento.registrar(novo.comercianteId(), novo.tipo(), novo.valor(),
                novo.data(), novo.descricao(), novo.registradoPor(), relogio);

        if (repositorio.inserir(lancamento, novo.chaveIdempotencia())) {
            return efetivar(lancamento);
        }
        Lancamento existente = repositorio.buscarPorChave(novo.comercianteId(), novo.chaveIdempotencia())
                .orElseThrow(() -> new IllegalStateException("Inserção recusada sem registro correspondente"));
        if (!existente.mesmoConteudo(lancamento)) {
            throw new ConflitoDeIdempotenciaException();
        }
        return ResultadoRegistro.repetido(existente);
    }

    /** Naturalmente idempotente: um lançamento tem no máximo um estorno. */
    @Transactional
    public ResultadoRegistro estornar(UUID comercianteId, UUID lancamentoId, String estornadoPor) {
        Lancamento estorno = buscar(comercianteId, lancamentoId).estornar(estornadoPor, relogio);
        if (repositorio.inserirEstorno(estorno)) {
            return efetivar(estorno);
        }
        return repositorio.buscarEstornoDe(comercianteId, lancamentoId)
                .map(ResultadoRegistro::repetido)
                .orElseThrow(() -> new IllegalStateException("Inserção recusada sem estorno correspondente"));
    }

    @Transactional(readOnly = true)
    public Lancamento buscar(UUID comercianteId, UUID id) {
        return repositorio.buscarPorId(comercianteId, id)
                .orElseThrow(() -> new LancamentoNaoEncontradoException(id));
    }

    @Transactional(readOnly = true)
    public PaginaLancamentos listar(UUID comercianteId, LocalDate data, long cursor, int limite) {
        RegrasDeLancamento.exigirDataAceita(data);
        return repositorio.listar(comercianteId, data, cursor, limite);
    }

    private ResultadoRegistro efetivar(Lancamento lancamento) {
        eventos.lancamentoRegistrado(lancamento);
        return ResultadoRegistro.efetivado(lancamento);
    }
}
