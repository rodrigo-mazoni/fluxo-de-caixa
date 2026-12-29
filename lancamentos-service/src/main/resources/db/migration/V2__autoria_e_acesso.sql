-- Quem registrou: a claim "sub" do token. Fica nulo só nos lançamentos anteriores a esta versão; como o livro
-- é imutável, eles não são preenchidos depois. NOT VALID exige o autor nos novos sem conferir os antigos.
ALTER TABLE lancamento ADD COLUMN registrado_por varchar(255);
ALTER TABLE lancamento ADD CONSTRAINT ck_lancamento_autor CHECK (registrado_por IS NOT NULL) NOT VALID;

-- O gatilho por linha não enxerga o TRUNCATE.
CREATE TRIGGER tg_lancamento_sem_truncate
    BEFORE TRUNCATE ON lancamento
    FOR EACH STATEMENT EXECUTE FUNCTION bloquear_alteracao_lancamento();

-- O serviço lê e acrescenta no livro; não altera, não apaga e não desliga os gatilhos.
GRANT SELECT, INSERT ON lancamento TO "${usuario_app}";
GRANT SELECT, INSERT, UPDATE, DELETE ON outbox TO "${usuario_app}";
