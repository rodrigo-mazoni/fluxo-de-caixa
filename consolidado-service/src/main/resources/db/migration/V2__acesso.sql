-- Só o que o serviço faz: somar no saldo, marcar eventos e expurgar marcas antigas.
GRANT SELECT, INSERT, UPDATE ON saldo_diario TO "${usuario_app}";
GRANT SELECT, INSERT, DELETE ON evento_processado TO "${usuario_app}";
