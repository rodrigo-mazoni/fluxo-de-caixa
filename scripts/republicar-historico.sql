-- Reconstrói o consolidado a partir do livro de lançamentos (fonte da verdade).
-- Ordem: 1) no banco do consolidado:  TRUNCATE saldo_diario, evento_processado;
--        2) no banco de lançamentos:  este script.
-- O evento_id é o id do lançamento; se um evento em trânsito chegar junto com a republicação,
-- o consolidado o reconhece como repetido.
INSERT INTO outbox (evento_id, chave, payload)
SELECT id, comerciante_id::text,
       json_build_object(
           'eventoId', id, 'versao', 1,
           'ocorridoEm', to_char(criado_em AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'),
           'lancamentoId', id, 'comercianteId', comerciante_id,
           'tipo', tipo, 'valor', valor::text, 'data', data::text)::text
  FROM lancamento
 ORDER BY sequencia
ON CONFLICT (evento_id) DO UPDATE SET publicado_em = NULL;
