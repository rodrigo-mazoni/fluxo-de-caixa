package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.Periodo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class RelatorioService {

    private final ConsultaDeSaldo saldos;

    public RelatorioService(ConsultaDeSaldo saldos) {
        this.saldos = saldos;
    }

    @Transactional(readOnly = true)
    public Relatorio gerar(UUID comercianteId, Periodo periodo) {
        return new Relatorio(saldos.ultimaAtualizacao(comercianteId).orElse(null),
                saldos.consultar(comercianteId, periodo));
    }
}
