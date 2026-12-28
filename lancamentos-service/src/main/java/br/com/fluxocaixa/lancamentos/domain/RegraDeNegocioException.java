package br.com.fluxocaixa.lancamentos.domain;

/** Violação de uma regra do domínio. O código é estável e pode ser tratado por quem integra. */
public class RegraDeNegocioException extends RuntimeException {

    private final String codigo;

    public RegraDeNegocioException(String codigo, String mensagem) {
        super(mensagem);
        this.codigo = codigo;
    }

    public String codigo() {
        return codigo;
    }
}
