package br.com.fluxocaixa.consolidado.infrastructure.messaging;

import br.com.fluxocaixa.consolidado.domain.LancamentoRegistrado;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Camada anticorrupção: valida o contrato externo e o traduz para o modelo deste contexto.
 * Campos desconhecidos são ignorados, então o produtor pode evoluir de forma aditiva.
 */
@Component
public class TradutorDeEvento {

    record Mensagem(String eventoId, int versao, String ocorridoEm, String comercianteId, String tipo, String valor,
                    String data) {
    }

    private final JsonMapper json;

    public TradutorDeEvento(JsonMapper json) {
        this.json = json;
    }

    public LancamentoRegistrado traduzir(String payload) {
        try {
            Mensagem m = json.readValue(payload, Mensagem.class);
            if (m.versao() != 1) {
                throw new IllegalArgumentException("versão não suportada: " + m.versao());
            }
            BigDecimal valor = new BigDecimal(m.valor()).setScale(2);
            if (valor.signum() <= 0) {
                throw new IllegalArgumentException("valor deve ser positivo");
            }
            boolean credito = switch (m.tipo()) {
                case "CREDITO" -> true;
                case "DEBITO" -> false;
                default -> throw new IllegalArgumentException("tipo desconhecido: " + m.tipo());
            };
            return new LancamentoRegistrado(UUID.fromString(m.eventoId()), UUID.fromString(m.comercianteId()),
                    credito, valor, LocalDate.parse(m.data()), Instant.parse(m.ocorridoEm()));
        } catch (RuntimeException e) {
            throw new EventoInvalidoException("Evento fora do contrato v1: " + e.getMessage(), e);
        }
    }
}
