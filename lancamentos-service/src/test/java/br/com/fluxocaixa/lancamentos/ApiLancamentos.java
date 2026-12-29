package br.com.fluxocaixa.lancamentos;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/** Cliente HTTP mínimo dos testes. Toda resposta é conferida com o contrato publicado. */
record ApiLancamentos(int porta, String token) {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    HttpResponse<String> registrar(String chave, String corpo) {
        HttpRequest.Builder r = requisicao("").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(corpo));
        if (chave != null) {
            r.header("Idempotency-Key", chave);
        }
        return enviar(r);
    }

    HttpResponse<String> estornar(String id) {
        return enviar(requisicao("/" + id + "/estorno").POST(HttpRequest.BodyPublishers.noBody()));
    }

    HttpResponse<String> obter(String caminho) {
        return enviar(requisicao(caminho).GET());
    }

    private HttpRequest.Builder requisicao(String caminho) {
        HttpRequest.Builder r = HttpRequest.newBuilder(
                URI.create("http://localhost:" + porta + "/api/v1/lancamentos" + caminho));
        return token == null ? r : r.header("Authorization", "Bearer " + token);
    }

    private static HttpResponse<String> enviar(HttpRequest.Builder r) {
        try {
            return Contrato.conferir(HTTP.send(r.build(), HttpResponse.BodyHandlers.ofString()));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
