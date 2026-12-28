package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;

/**
 * Contrato público lancamentos.registrados.v1 (docs/contratos/lancamento-registrado.v1.schema.json).
 * Datas e valores trafegam como texto para nenhum consumidor perder precisão com ponto flutuante.
 * O eventoId é o próprio id do lançamento: republicar o histórico não gera eventos "novos".
 * A descrição não é publicada: pode conter dado pessoal e o consolidado não precisa dela.
 */
public record LancamentoRegistradoEvento(
        String eventoId,
        int versao,
        String ocorridoEm,
        String lancamentoId,
        String comercianteId,
        String tipo,
        String valor,
        String data) {

    static LancamentoRegistradoEvento de(Lancamento l) {
        return new LancamentoRegistradoEvento(l.id().toString(), 1, l.criadoEm().toString(),
                l.id().toString(), l.comercianteId().toString(), l.tipo().name(),
                l.valor().toPlainString(), l.data().toString());
    }
}
