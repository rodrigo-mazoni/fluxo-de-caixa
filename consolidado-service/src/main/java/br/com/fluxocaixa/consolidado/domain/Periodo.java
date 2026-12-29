package br.com.fluxocaixa.consolidado.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Intervalo de dias consultável, com as duas pontas incluídas. Um período inválido não chega a existir. */
public record Periodo(LocalDate inicio, LocalDate fim) {

    private static final int MAXIMO_DIAS = 93;
    /** Fora destes limites o PostgreSQL recusa a data ou gera uma série de dias sem fim. */
    private static final LocalDate DATA_MINIMA = LocalDate.of(2000, 1, 1);
    private static final LocalDate DATA_MAXIMA = LocalDate.of(2100, 12, 31);

    public Periodo {
        if (fim.isBefore(inicio)) {
            throw new PeriodoInvalidoException("A data final não pode ser anterior à inicial.");
        }
        if (inicio.isBefore(DATA_MINIMA) || fim.isAfter(DATA_MAXIMA)) {
            throw new PeriodoInvalidoException(
                    "O período deve estar entre " + DATA_MINIMA + " e " + DATA_MAXIMA + ".");
        }
        if (ChronoUnit.DAYS.between(inicio, fim) >= MAXIMO_DIAS) {
            throw new PeriodoInvalidoException("O período máximo é de " + MAXIMO_DIAS + " dias.");
        }
    }

    public static Periodo de(LocalDate dia) {
        return new Periodo(dia, dia);
    }
}
