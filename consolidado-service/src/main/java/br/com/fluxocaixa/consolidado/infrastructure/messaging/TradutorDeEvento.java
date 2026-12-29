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

    private static final int VERSAO_SUPORTADA = 1;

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
            exigirVersaoSuportada(m.versao());
            return new LancamentoRegistrado(UUID.fromString(m.eventoId()), UUID.fromString(m.comercianteId()),
                    ehCredito(m.tipo()), valorPositivo(m.valor()), LocalDate.parse(m.data()),
                    Instant.parse(m.ocorridoEm()));
        } catch (RuntimeException e) {
            throw new EventoInvalidoException("Evento fora do contrato v1: " + e.getMessage(), e);
        }
    }

    private static void exigirVersaoSuportada(int versao) {
        if (versao != VERSAO_SUPORTADA) {
            throw new IllegalArgumentException("versão não suportada: " + versao);
        }
    }

    private static boolean ehCredito(String tipo) {
        return switch (tipo) {
            case "CREDITO" -> true;
            case "DEBITO" -> false;
            default -> throw new IllegalArgumentException("tipo desconhecido: " + tipo);
        };
    }

    private static BigDecimal valorPositivo(String texto) {
        BigDecimal valor = new BigDecimal(texto).setScale(2);
        if (valor.signum() <= 0) {
            throw new IllegalArgumentException("valor deve ser positivo");
        }
        return valor;
    }
}
