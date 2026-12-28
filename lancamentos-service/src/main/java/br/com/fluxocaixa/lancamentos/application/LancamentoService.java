package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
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
                novo.data(), novo.descricao(), relogio);

        if (repositorio.inserir(lancamento, novo.chaveIdempotencia())) {
            eventos.lancamentoRegistrado(lancamento);
            return new ResultadoRegistro(lancamento, true);
        }
        Lancamento existente = repositorio.buscarPorChave(novo.comercianteId(), novo.chaveIdempotencia())
                .orElseThrow(() -> new IllegalStateException("Inserção recusada sem registro correspondente"));
        if (!existente.mesmoConteudo(lancamento)) {
            throw new ConflitoDeIdempotenciaException();
        }
        return new ResultadoRegistro(existente, false);
    }

    /** Naturalmente idempotente: um lançamento tem no máximo um estorno. */
    @Transactional
    public ResultadoRegistro estornar(UUID comercianteId, UUID lancamentoId) {
        Lancamento original = buscar(comercianteId, lancamentoId);
        Lancamento estorno = original.estornar(relogio);

        if (repositorio.inserir(estorno, null)) {
            eventos.lancamentoRegistrado(estorno);
            return new ResultadoRegistro(estorno, true);
        }
        Lancamento existente = repositorio.buscarEstornoDe(comercianteId, lancamentoId)
                .orElseThrow(() -> new IllegalStateException("Inserção recusada sem estorno correspondente"));
        return new ResultadoRegistro(existente, false);
    }

    @Transactional(readOnly = true)
    public Lancamento buscar(UUID comercianteId, UUID id) {
        return repositorio.buscarPorId(comercianteId, id)
                .orElseThrow(() -> new LancamentoNaoEncontradoException(id));
    }

    @Transactional(readOnly = true)
    public PaginaLancamentos listar(UUID comercianteId, LocalDate data, long cursor, int limite) {
        Lancamento.validarData(data);
        return repositorio.listar(comercianteId, data, cursor, limite);
    }
}
