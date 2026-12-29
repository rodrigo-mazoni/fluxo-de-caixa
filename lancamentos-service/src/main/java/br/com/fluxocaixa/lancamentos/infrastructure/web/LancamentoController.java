package br.com.fluxocaixa.lancamentos.infrastructure.web;

import br.com.fluxocaixa.lancamentos.application.LancamentoService;
import br.com.fluxocaixa.lancamentos.application.NovoLancamento;
import br.com.fluxocaixa.lancamentos.application.PaginaLancamentos;
import br.com.fluxocaixa.lancamentos.application.ResultadoRegistro;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/lancamentos")
public class LancamentoController {

    public record PaginaResponse(List<LancamentoResponse> itens, Long proximoCursor) {
    }

    private final LancamentoService servico;
    private final ComercianteAtual comerciante;
    private final AutorAtual autor;

    public LancamentoController(LancamentoService servico, ComercianteAtual comerciante, AutorAtual autor) {
        this.servico = servico;
        this.comerciante = comerciante;
        this.autor = autor;
    }

    @PostMapping
    public ResponseEntity<LancamentoResponse> registrar(
            @RequestHeader("Idempotency-Key") @NotBlank(message = "Não pode ser vazio.")
            @Size(max = 100, message = "Aceita no máximo 100 caracteres.") String chave,
            @Valid @RequestBody LancamentoRequest corpo) {
        return responder(servico.registrar(new NovoLancamento(comerciante.id(), chave, corpo.tipo(),
                corpo.valor(), corpo.data(), corpo.descricao(), autor.id())));
    }

    @PostMapping("/{id}/estorno")
    public ResponseEntity<LancamentoResponse> estornar(@PathVariable("id") UUID id) {
        return responder(servico.estornar(comerciante.id(), id, autor.id()));
    }

    @GetMapping("/{id}")
    public LancamentoResponse buscar(@PathVariable("id") UUID id) {
        return LancamentoResponse.de(servico.buscar(comerciante.id(), id));
    }

    @GetMapping
    public PaginaResponse listar(@RequestParam("data") LocalDate data,
                                 @RequestParam(name = "cursor", defaultValue = "0") @Min(value = 0, message = "Não pode ser negativo.") long cursor,
                                 @RequestParam(name = "limite", defaultValue = "50") @Min(value = 1, message = "Deve estar entre 1 e 200.")
                                 @Max(value = 200, message = "Deve estar entre 1 e 200.") int limite) {
        PaginaLancamentos pagina = servico.listar(comerciante.id(), data, cursor, limite);
        return new PaginaResponse(pagina.itens().stream().map(LancamentoResponse::de).toList(),
                pagina.proximoCursor());
    }

    /** 201 para um registro novo; 200 quando a requisição repetiu uma operação já efetivada. */
    private static ResponseEntity<LancamentoResponse> responder(ResultadoRegistro resultado) {
        LancamentoResponse corpo = LancamentoResponse.de(resultado.lancamento());
        if (!resultado.novo()) {
            return ResponseEntity.ok(corpo);
        }
        return ResponseEntity.created(URI.create("/api/v1/lancamentos/" + corpo.id())).body(corpo);
    }
}
