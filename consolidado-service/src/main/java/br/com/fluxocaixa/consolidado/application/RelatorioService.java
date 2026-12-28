package br.com.fluxocaixa.consolidado.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class RelatorioService {

    static final int MAXIMO_DIAS = 93;
    /** Fora destes limites o PostgreSQL recusa a data ou gera uma série de dias sem fim. */
    static final LocalDate DATA_MINIMA = LocalDate.of(2000, 1, 1);
    static final LocalDate DATA_MAXIMA = LocalDate.of(2100, 12, 31);

    private final SaldoDiarioRepository saldos;

    public RelatorioService(SaldoDiarioRepository saldos) {
        this.saldos = saldos;
    }

    @Transactional(readOnly = true)
    public Relatorio gerar(UUID comercianteId, LocalDate inicio, LocalDate fim) {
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
        return new Relatorio(saldos.ultimaAtualizacao(comercianteId).orElse(null),
                saldos.consultar(comercianteId, inicio, fim));
    }
}
