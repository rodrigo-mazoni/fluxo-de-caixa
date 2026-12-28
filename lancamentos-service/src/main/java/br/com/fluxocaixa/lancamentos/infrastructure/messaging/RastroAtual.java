package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Rastro da requisição em andamento, no formato W3C Trace Context. */
@Component
public class RastroAtual {

    private final Tracer tracer;

    public RastroAtual(ObjectProvider<Tracer> tracer) {
        this.tracer = tracer.getIfAvailable();
    }

    /** @return nulo quando não há rastro; a ausência nunca impede o registro do lançamento */
    public String traceparent() {
        Span span = tracer == null ? null : tracer.currentSpan();
        if (span == null) {
            return null;
        }
        var contexto = span.context();
        String amostrado = Boolean.TRUE.equals(contexto.sampled()) ? "01" : "00";
        return "00-" + contexto.traceId() + "-" + contexto.spanId() + "-" + amostrado;
    }
}
