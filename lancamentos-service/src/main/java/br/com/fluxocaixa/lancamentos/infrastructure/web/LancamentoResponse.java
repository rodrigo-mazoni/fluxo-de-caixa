package br.com.fluxocaixa.lancamentos.infrastructure.web;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LancamentoResponse(UUID id, TipoLancamento tipo, BigDecimal valor, LocalDate data,
                                 String descricao, UUID estornoDe, Instant criadoEm, String registradoPor) {

    static LancamentoResponse de(Lancamento l) {
        return new LancamentoResponse(l.id(), l.tipo(), l.valor(), l.data(), l.descricao(),
                l.estornoDe(), l.criadoEm(), l.registradoPor());
    }
}
