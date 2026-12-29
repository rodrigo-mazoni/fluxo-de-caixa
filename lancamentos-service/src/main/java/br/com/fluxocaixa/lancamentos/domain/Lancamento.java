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
        Instant criadoEm) {

    private static final BigDecimal VALOR_MAXIMO = new BigDecimal("9999999999999.99");
    private static final int DESCRICAO_MAXIMA = 255;
    /** Um ano digitado errado (0202) ficaria no livro para sempre: o estorno entra na data de hoje. */
    private static final LocalDate DATA_MINIMA = LocalDate.of(2000, 1, 1);
    private static final LocalDate DATA_MAXIMA = LocalDate.of(2100, 12, 31);

    public static Lancamento registrar(UUID comercianteId, TipoLancamento tipo, BigDecimal valor,
                                       LocalDate data, String descricao, Clock relogio) {
        Objects.requireNonNull(comercianteId, "comercianteId");
        if (tipo == null) {
            throw new RegraDeNegocioException("TIPO_OBRIGATORIO", "Informe o tipo: CREDITO ou DEBITO.");
        }
        if (data == null) {
            throw new RegraDeNegocioException("DATA_OBRIGATORIA", "Informe a data do lançamento.");
        }
        if (data.isAfter(LocalDate.now(relogio))) {
            throw new RegraDeNegocioException("DATA_FUTURA",
                    "O fluxo de caixa registra valores realizados; a data não pode ser futura.");
        }
        validarData(data);
        return new Lancamento(UUID.randomUUID(), comercianteId, tipo, validarValor(valor), data,
                normalizar(descricao), null, agora(relogio));
    }

    /** O estorno entra na data corrente: um dia já reportado não muda retroativamente por correção. */
    public Lancamento estornar(Clock relogio) {
        if (estornoDe != null) {
            throw new RegraDeNegocioException("ESTORNO_DE_ESTORNO", "Um estorno não pode ser estornado.");
        }
        return new Lancamento(UUID.randomUUID(), comercianteId, tipo.oposto(), valor, LocalDate.now(relogio),
                "Estorno do lançamento " + id, id, agora(relogio));
    }

    /** Usado na idempotência: a mesma chave só pode ser repetida com o mesmo conteúdo. */
    public boolean mesmoConteudo(Lancamento outro) {
        return comercianteId.equals(outro.comercianteId)
                && tipo == outro.tipo
                && valor.compareTo(outro.valor) == 0
                && data.equals(outro.data)
                && Objects.equals(descricao, outro.descricao);
    }

    /** Vale para o registro e para o extrato: fora destes limites nem o banco aceita a data. */
    public static void validarData(LocalDate data) {
        if (data.isBefore(DATA_MINIMA) || data.isAfter(DATA_MAXIMA)) {
            throw new RegraDeNegocioException("DATA_INVALIDA",
                    "A data deve estar entre " + DATA_MINIMA + " e " + DATA_MAXIMA + ".");
        }
    }

    private static BigDecimal validarValor(BigDecimal valor) {
        if (valor == null || valor.signum() <= 0) {
            throw new RegraDeNegocioException("VALOR_INVALIDO",
                    "O valor deve ser maior que zero; o sinal é dado pelo tipo.");
        }
        if (valor.stripTrailingZeros().scale() > 2) {
            throw new RegraDeNegocioException("VALOR_INVALIDO", "O valor aceita no máximo 2 casas decimais.");
        }
        if (valor.compareTo(VALOR_MAXIMO) > 0) {
            throw new RegraDeNegocioException("VALOR_INVALIDO", "O valor excede o máximo permitido.");
        }
        return valor.setScale(2);
    }

    private static String normalizar(String descricao) {
        if (descricao == null || descricao.isBlank()) {
            return null;
        }
        String texto = descricao.strip();
        if (texto.length() > DESCRICAO_MAXIMA) {
            throw new RegraDeNegocioException("DESCRICAO_LONGA", "A descrição aceita no máximo 255 caracteres.");
        }
        // Metade de um par Unicode não existe em UTF-8: o banco guardaria outro texto e a repetição daria conflito.
        boolean parIncompleto = texto.codePoints().anyMatch(c -> c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE);
        if (texto.indexOf('\0') >= 0 || parIncompleto) {
            throw new RegraDeNegocioException("DESCRICAO_INVALIDA", "A descrição contém um caractere não permitido.");
        }
        return texto;
    }

    /** Mesma precisão do PostgreSQL, para o objeto devolvido ser idêntico ao persistido. */
    private static Instant agora(Clock relogio) {
        return relogio.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
