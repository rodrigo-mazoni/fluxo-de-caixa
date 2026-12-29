package br.com.fluxocaixa.consolidado.infrastructure.web;

import br.com.fluxocaixa.consolidado.application.Relatorio;
import br.com.fluxocaixa.consolidado.application.RelatorioService;
import br.com.fluxocaixa.consolidado.domain.Periodo;
import br.com.fluxocaixa.consolidado.domain.SaldoDiario;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/consolidados")
public class ConsolidadoController {

    public record DiaResponse(LocalDate data, BigDecimal saldoInicial, BigDecimal totalCreditos,
                              BigDecimal totalDebitos, BigDecimal resultadoDoDia, BigDecimal saldoFinal,
                              long quantidadeLancamentos) {

        static DiaResponse de(SaldoDiario s) {
            return new DiaResponse(s.data(), s.saldoInicial(), s.totalCreditos(), s.totalDebitos(),
                    s.resultadoDoDia(), s.saldoFinal(), s.quantidadeLancamentos());
        }
    }

    public record RelatorioResponse(Instant atualizadoEm, List<DiaResponse> dias) {
    }

    private final RelatorioService relatorios;
    private final ComercianteAtual comerciante;

    public ConsolidadoController(RelatorioService relatorios, ComercianteAtual comerciante) {
        this.relatorios = relatorios;
        this.comerciante = comerciante;
    }

    @GetMapping("/{data}")
    public RelatorioResponse porDia(@PathVariable("data") LocalDate data) {
        return gerar(Periodo.de(data));
    }

    @GetMapping
    public RelatorioResponse porPeriodo(@RequestParam("inicio") LocalDate inicio,
                                        @RequestParam("fim") LocalDate fim) {
        return gerar(new Periodo(inicio, fim));
    }

    private RelatorioResponse gerar(Periodo periodo) {
        Relatorio relatorio = relatorios.gerar(comerciante.id(), periodo);
        return new RelatorioResponse(relatorio.atualizadoEm(),
                relatorio.dias().stream().map(DiaResponse::de).toList());
    }
}
