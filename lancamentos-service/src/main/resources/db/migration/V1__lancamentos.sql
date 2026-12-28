CREATE TABLE lancamento (
    sequencia          bigint GENERATED ALWAYS AS IDENTITY,
    id                 uuid          PRIMARY KEY,
    comerciante_id     uuid          NOT NULL,
    chave_idempotencia varchar(100),
    tipo               varchar(7)    NOT NULL CHECK (tipo IN ('CREDITO', 'DEBITO')),
    valor              numeric(15,2) NOT NULL CHECK (valor > 0),
    data               date          NOT NULL,
    descricao          varchar(255),
    estorno_de         uuid          REFERENCES lancamento (id),
    criado_em          timestamptz   NOT NULL,
    CONSTRAINT uk_lancamento_idempotencia UNIQUE (comerciante_id, chave_idempotencia),
    CONSTRAINT uk_lancamento_estorno UNIQUE (estorno_de)
);

CREATE INDEX ix_lancamento_extrato ON lancamento (comerciante_id, data, sequencia);

-- O livro de lançamentos só cresce. A regra vale também para acesso direto ao banco.
CREATE FUNCTION bloquear_alteracao_lancamento() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Lançamento é imutável: registre um estorno';
END $$;

CREATE TRIGGER tg_lancamento_imutavel
    BEFORE UPDATE OR DELETE ON lancamento
    FOR EACH ROW EXECUTE FUNCTION bloquear_alteracao_lancamento();

CREATE TABLE outbox (
    sequencia    bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    evento_id    uuid        NOT NULL UNIQUE,
    chave        varchar(64) NOT NULL,
    payload      text        NOT NULL,
    traceparent  varchar(55),
    criado_em    timestamptz NOT NULL DEFAULT now(),
    publicado_em timestamptz
);

-- Índices parciais: o publicador só olha o que falta, mesmo com milhões de linhas já publicadas.
CREATE INDEX ix_outbox_pendente ON outbox (sequencia) WHERE publicado_em IS NULL;
CREATE INDEX ix_outbox_expurgo ON outbox (publicado_em) WHERE publicado_em IS NOT NULL;
