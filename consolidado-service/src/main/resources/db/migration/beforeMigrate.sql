-- Roda a cada partida, com o dono do banco. Cria o usuário restrito do serviço e mantém a senha dele igual à
-- da configuração. A trava evita que duas cópias partindo juntas alterem o mesmo usuário.
DO $$
BEGIN
    PERFORM pg_advisory_xact_lock(742001);
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '${usuario_app}') THEN
        CREATE ROLE "${usuario_app}" LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE;
    END IF;
    ALTER ROLE "${usuario_app}" PASSWORD '${senha_app}';
END $$;
