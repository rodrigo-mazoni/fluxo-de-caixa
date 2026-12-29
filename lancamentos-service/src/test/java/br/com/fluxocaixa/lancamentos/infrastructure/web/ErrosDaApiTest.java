package br.com.fluxocaixa.lancamentos.infrastructure.web;

import br.com.fluxocaixa.lancamentos.application.LancamentoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.CannotCreateTransactionException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** O que o cliente recebe quando o problema não é dele. */
class ErrosDaApiTest {

    private static final String ROTA = "/api/v1/lancamentos?data=2026-01-10";

    private final LancamentoService servico = mock(LancamentoService.class);
    private MockMvc api;

    @BeforeEach
    void preparar() {
        api = MockMvcBuilders.standaloneSetup(new LancamentoController(servico, UUID::randomUUID, () -> "ana"))
                .setControllerAdvice(new TratadorDeErros()).build();
    }

    @Test
    void bancoForaPedeParaTentarDeNovo() throws Exception {
        for (RuntimeException falha : List.of(new CannotCreateTransactionException("sem conexão"),
                new DataAccessResourceFailureException("conexão perdida"), new QueryTimeoutException("lento"))) {
            falharCom(falha);
            api.perform(get(ROTA)).andExpect(status().isServiceUnavailable())
                    .andExpect(header().string("Retry-After", "5"))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.codigo").value("INDISPONIVEL"));
        }
    }

    @Test
    void erroInesperadoNaoRevelaDetalhes() throws Exception {
        falharCom(new IllegalStateException("tabela interna xyz"));

        api.perform(get(ROTA)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"))
                .andExpect(content().string(not(containsString("xyz"))));
    }

    @Test
    void acessoNegadoFicaComOFiltroDeSeguranca() {
        falharCom(new AccessDeniedException("sem loja"));

        assertThatThrownBy(() -> api.perform(get(ROTA))).hasRootCauseInstanceOf(AccessDeniedException.class);
    }

    @Test
    void metodoNaoPermitidoTambemTemCodigo() throws Exception {
        api.perform(delete(ROTA)).andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.codigo").value("METODO_NAO_PERMITIDO"));
    }

    private void falharCom(RuntimeException falha) {
        reset(servico);
        when(servico.listar(any(), any(), anyLong(), anyInt())).thenThrow(falha);
    }
}
