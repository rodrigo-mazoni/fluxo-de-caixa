package br.com.fluxocaixa.lancamentos.domain;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Fato financeiro imutável. Não se edita nem se apaga: a correção é um novo lançamento
 * de tipo oposto (estorno), o que preserva a trilha de auditoria.
 */
public record Lancamento(
        UUID id,
        UUID comercianteId,
        TipoLancamento tipo,
        BigDecimal valor,
        LocalDate data,
        String descricao,
        UUID estornoDe,
        Instant criadoEm,
        String registradoPor) {

    public static Lancamento registrar(UUID comercianteId, TipoLancamento tipo, BigDecimal valor,
                                       LocalDate data, String descricao, String registradoPor,
                                       Clock relogio) {
        Objects.requireNonNull(comercianteId, "comercianteId");
        Objects.requireNonNull(registradoPor, "registradoPor");
        RegrasDeLancamento.exigirTipo(tipo);
        RegrasDeLancamento.exigirDataRealizada(data, LocalDate.now(relogio));
        return new Lancamento(UUID.randomUUID(), comercianteId, tipo,
                RegrasDeLancamento.normalizarValor(valor), data,
                RegrasDeLancamento.normalizarDescricao(descricao), null, agora(relogio), registradoPor);
    }

    /** O estorno entra na data corrente: um dia já reportado não muda retroativamente por correção. */
    public Lancamento estornar(String estornadoPor, Clock relogio) {
        Objects.requireNonNull(estornadoPor, "estornadoPor");
        if (estornoDe != null) {
            throw new RegraDeNegocioException("ESTORNO_DE_ESTORNO", "Um estorno não pode ser estornado.");
        }
        return new Lancamento(UUID.randomUUID(), comercianteId, tipo.oposto(), valor, LocalDate.now(relogio),
                "Estorno do lançamento " + id, id, agora(relogio), estornadoPor);
    }

    /** Usado na idempotência: a mesma chave só pode ser repetida com o mesmo conteúdo. */
    public boolean mesmoConteudo(Lancamento outro) {
        return comercianteId.equals(outro.comercianteId)
                && tipo == outro.tipo
                && valor.compareTo(outro.valor) == 0
                && data.equals(outro.data)
                && Objects.equals(descricao, outro.descricao);
    }

    /** Mesma precisão do PostgreSQL, para o objeto devolvido ser idêntico ao persistido. */
    private static Instant agora(Clock relogio) {
        return relogio.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
