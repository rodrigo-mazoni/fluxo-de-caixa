package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aplica cada evento exatamente uma vez no saldo. A marca de processado e a soma estão na mesma
 * transação: ou as duas valem, ou nenhuma. Como soma é comutativa, a ordem dos eventos não importa.
 */
@Service
public class ConsolidacaoService {

    private final EventosProcessados eventos;
    private final SaldoDiarioRepository saldos;

    public ConsolidacaoService(EventosProcessados eventos, SaldoDiarioRepository saldos) {
        this.eventos = eventos;
        this.saldos = saldos;
    }

    /** @return falso quando o evento era repetido e foi ignorado */
    @Transactional
    public boolean aplicar(LancamentoRegistrado lancamento) {
        if (!eventos.marcar(lancamento.eventoId())) {
            return false;
        }
        saldos.somar(lancamento);
        return true;
    }
}
