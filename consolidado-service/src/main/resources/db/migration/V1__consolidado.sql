-- Uma linha por comerciante e dia. É uma projeção: pode ser refeita a partir dos lançamentos.
CREATE TABLE saldo_diario (
    comerciante_id uuid          NOT NULL,
    data           date          NOT NULL,
    total_creditos numeric(19,2) NOT NULL,
    total_debitos  numeric(19,2) NOT NULL,
    quantidade     bigint        NOT NULL,
    atualizado_em  timestamptz   NOT NULL,
    PRIMARY KEY (comerciante_id, data)
);

-- Inbox: garante que um evento reentregue não seja somado duas vezes.
CREATE TABLE evento_processado (
    evento_id     uuid        PRIMARY KEY,
    processado_em timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_evento_processado_expurgo ON evento_processado (processado_em);
