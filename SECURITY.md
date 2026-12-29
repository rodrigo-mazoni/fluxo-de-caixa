# Política de segurança

## Relatar uma falha

Não abra uma *issue* pública. Use **Security → Report a vulnerability** neste repositório: o relato fica visível só para quem mantém o projeto. Inclua a versão (commit), os passos para reproduzir e o impacto.

## Versão mantida

Somente a `main` recebe correções.

## Limites conhecidos

O projeto roda em uma única máquina, com portas abertas só em `127.0.0.1`, sem TLS e com senhas de demonstração. Antes de expor na rede, acrescente TLS e troque todas as senhas do [`.env.exemplo`](.env.exemplo) e as dos usuários do [realm](infra/keycloak/fluxo-caixa-realm.json). As proteções existentes estão na seção [Segurança](README.md#segurança).
