package br.com.fluxocaixa.consolidado.application;

import java.util.UUID;

/** Porta que lembra os eventos já somados, porque o Kafka pode entregar o mesmo mais de uma vez. */
public interface EventosProcessados {

    /** @return falso se o evento já tinha sido aplicado */
    boolean marcar(UUID eventoId);
}
