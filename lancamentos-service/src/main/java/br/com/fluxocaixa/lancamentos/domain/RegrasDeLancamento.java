package br.com.fluxocaixa.lancamentos.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** O que um lançamento aceita. Cada violação tem um código estável, que o cliente pode tratar. */
public final class RegrasDeLancamento {

    private static final int CASAS_DECIMAIS = 2;
    private static final BigDecimal VALOR_MAXIMO = new BigDecimal("9999999999999.99");
    private static final int DESCRICAO_MAXIMA = 255;
    /** Um ano digitado errado (0202) ficaria no livro para sempre: o estorno entra na data de hoje. */
    private static final LocalDate DATA_MINIMA = LocalDate.of(2000, 1, 1);
    private static final LocalDate DATA_MAXIMA = LocalDate.of(2100, 12, 31);

    private RegrasDeLancamento() {
    }

    /** Vale para o registro e para o extrato: fora destes limites nem o banco aceita a data. */
    public static void exigirDataAceita(LocalDate data) {
        if (data.isBefore(DATA_MINIMA) || data.isAfter(DATA_MAXIMA)) {
            throw new RegraDeNegocioException("DATA_INVALIDA",
                    "A data deve estar entre " + DATA_MINIMA + " e " + DATA_MAXIMA + ".");
        }
    }

    static void exigirTipo(TipoLancamento tipo) {
        if (tipo == null) {
            throw new RegraDeNegocioException("TIPO_OBRIGATORIO", "Informe o tipo: CREDITO ou DEBITO.");
        }
    }

    static void exigirDataRealizada(LocalDate data, LocalDate hoje) {
        if (data == null) {
            throw new RegraDeNegocioException("DATA_OBRIGATORIA", "Informe a data do lançamento.");
        }
        if (data.isAfter(hoje)) {
            throw new RegraDeNegocioException("DATA_FUTURA",
                    "O fluxo de caixa registra valores realizados; a data não pode ser futura.");
        }
        exigirDataAceita(data);
    }

    static BigDecimal normalizarValor(BigDecimal valor) {
        if (valor == null || valor.signum() <= 0) {
            throw valorInvalido("O valor deve ser maior que zero; o sinal é dado pelo tipo.");
        }
        if (valor.stripTrailingZeros().scale() > CASAS_DECIMAIS) {
            throw valorInvalido("O valor aceita no máximo 2 casas decimais.");
        }
        if (valor.compareTo(VALOR_MAXIMO) > 0) {
            throw valorInvalido("O valor excede o máximo permitido.");
        }
        return valor.setScale(CASAS_DECIMAIS);
    }

    static String normalizarDescricao(String descricao) {
        if (descricao == null || descricao.isBlank()) {
            return null;
        }
        String texto = descricao.strip();
        if (texto.length() > DESCRICAO_MAXIMA) {
            throw new RegraDeNegocioException("DESCRICAO_LONGA", "A descrição aceita no máximo 255 caracteres.");
        }
        if (temCaractereNaoGravavel(texto)) {
            throw new RegraDeNegocioException("DESCRICAO_INVALIDA", "A descrição contém um caractere não permitido.");
        }
        return texto;
    }

    /**
     * O PostgreSQL não aceita o caractere nulo. E metade de um par Unicode não existe em UTF-8:
     * o banco guardaria outro texto, e a repetição da requisição daria conflito.
     */
    private static boolean temCaractereNaoGravavel(String texto) {
        return texto.codePoints().anyMatch(c -> c == 0
                || (c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE));
    }

    private static RegraDeNegocioException valorInvalido(String mensagem) {
        return new RegraDeNegocioException("VALOR_INVALIDO", mensagem);
    }
}
