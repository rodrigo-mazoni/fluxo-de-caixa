# Fluxo de Caixa

Controle de lançamentos (débitos e créditos) de um comerciante e relatório do saldo diário consolidado.

O projeto roda inteiro na sua máquina, com Docker. Não depende de nenhuma nuvem nem de conta externa.

São dois serviços independentes. O de **lançamentos** grava o fato financeiro; o de **consolidado** mantém o saldo por dia a partir dos eventos do primeiro. Eles só se comunicam por eventos, então a queda do consolidado não afeta o registro de lançamentos.

```mermaid
flowchart LR
    C([Comerciante]) --> T[Tela web]
    T -->|registra| L[Lançamentos]
    T -->|consulta saldo| S[Consolidado]
    L --- DL[(PostgreSQL<br/>lançamentos + outbox)]
    L -->|evento| K{{Kafka}}
    K --> S
    S --- DS[(PostgreSQL<br/>saldo por dia)]
```

## Como cada requisito é atendido

| Requisito | Solução | Onde verificar |
|---|---|---|
| Controle de lançamentos | API idempotente, livro imutável, correção por estorno | `LancamentosIT` |
| Saldo diário consolidado | Projeção por dia, com saldo inicial e final | `ConsolidadoIT` |
| Lançamentos no ar com o consolidado fora | Outbox transacional + Kafka + bancos separados | `KafkaForaDoArIT` e `scripts/demo.sh` |
| Saldo igual à soma dos lançamentos | Conciliação independente entre os dois bancos | `scripts/conciliar.sh` |
| 50 req/s com até 5% de perda | Leitura de uma projeção pronta, serviço sem estado | `scripts/carga.js` (limite de 1%) |
| Continuar atendendo se uma cópia cair | Cópias do consolidado com a carga dividida pelo nginx | `scripts/escala.sh` |

Onde está cada item pedido no enunciado:

| Item | Onde |
|---|---|
| Testes | [Testes](#testes) |
| Como funciona e como rodar | [Rodar localmente](#rodar-localmente) |

## Rodar localmente

Requer Docker com Compose, cerca de 3 GB de memória livre no Docker e 6 GB de disco na primeira vez. Java e Maven não são necessários para esta parte. No Windows, rode os scripts `.sh` no Git Bash.

```bash
docker compose up -d --build --wait
./scripts/demo.sh
```

A demonstração registra lançamentos, derruba o consolidado, continua lançando, religa e confere se o saldo se recuperou.

Depois, abra **http://localhost:8090** e entre com um dos usuários de demonstração:

| Usuário | Senha | Loja |
|---|---|---|
| `ana` | `ana-segredo-local` | A |
| `bruno` | `bruno-segredo-local` | B |

Na tela dá para registrar entradas e saídas, estornar, ver o extrato e o saldo do dia, consultar um período e baixar o saldo em CSV.

| Serviço | Endereço |
|---|---|
| Tela web | http://localhost:8090 |
| Lançamentos | http://localhost:8081 |
| Consolidado | http://localhost:8082 |
| Keycloak (emissor de tokens) | http://localhost:8180 |

Se alguma porta estiver ocupada, crie um arquivo `.env` com `PORTA_TELA`, `PORTA_LANCAMENTOS`, `PORTA_CONSOLIDADO`, `PORTA_KEYCLOAK` ou `PORTA_GRAFANA`.

Para acrescentar métricas, painel e rastros:

```bash
docker compose -f docker-compose.yml -f docker-compose.observabilidade.yml up -d --build
```

O painel fica em http://localhost:3001, os rastros em http://localhost:16686 e os alertas em http://localhost:9090/alerts.

No dia a dia:

| Ação | Comando |
|---|---|
| Parar, mantendo os dados | `docker compose down` |
| Ligar de novo | `docker compose up -d --wait` |
| Refazer o saldo a partir dos lançamentos | `./scripts/reconstruir.sh` |
| Parar e **apagar todos os dados** | `docker compose down -v` |

## Usar a API

```bash
TOKEN=$(curl -s http://localhost:8180/realms/fluxo-caixa/protocol/openid-connect/token \
  -d grant_type=client_credentials -d client_id=loja-a -d client_secret=loja-a-segredo-local \
  | sed -E 's/.*"access_token":"([^"]+)".*/\1/')

curl -i http://localhost:8081/api/v1/lancamentos \
  -H "Authorization: Bearer $TOKEN" -H "Idempotency-Key: venda-001" -H "Content-Type: application/json" \
  -d '{"tipo":"CREDITO","valor":150.75,"data":"2026-01-10","descricao":"Venda balcão"}'

curl -s "http://localhost:8082/api/v1/consolidados/2026-01-10" -H "Authorization: Bearer $TOKEN"
```

| Método e rota | Função |
|---|---|
| `POST /api/v1/lancamentos` | Registra. 201 se novo, 200 se repetido, 409 se a chave foi usada com outro conteúdo |
| `POST /api/v1/lancamentos/{id}/estorno` | Estorna, no máximo uma vez |
| `GET /api/v1/lancamentos/{id}` | Consulta um lançamento |
| `GET /api/v1/lancamentos?data=&cursor=&limite=` | Extrato do dia, paginado |
| `GET /api/v1/consolidados/{data}` | Saldo de um dia |
| `GET /api/v1/consolidados?inicio=&fim=` | Saldo por dia em um período de até 93 dias |


Um erro diz o que corrigir:

```json
{"status":400,"title":"Bad Request","detail":"Há campos ausentes ou inválidos; veja \"erros\".",
 "codigo":"REQUISICAO_INVALIDA","erros":[{"campo":"valor","mensagem":"Deve ser maior que zero; o sinal é dado pelo tipo."}]}
```

## Testes

```bash
./mvnw test      # unitários e de arquitetura; requer só o Java 21
./mvnw verify    # inclui integração com PostgreSQL e Kafka reais; requer também Docker

docker compose --profile carga run --rm carga              # 50 req/s por 3 minutos
./scripts/escala.sh                                        # duas cópias do consolidado; uma é morta sob carga
docker compose --profile teste run --rm teste-tela         # tela em um navegador real; imagem de 3,6 GB
docker compose run --rm conciliacao                        # confere os dois bancos entre si
```

O teste da tela registra e estorna lançamentos na loja B. Não o rode se ela tiver dados reais: o livro não permite apagar.

Publicado no GitHub, o repositório roda tudo isso a cada envio à `main` ([ci.yml](.github/workflows/ci.yml)), exceto a carga de 3 minutos.

## Documentação

| Documento | Conteúdo |
|---|---|

## Organização do código

```
lancamentos-service/    domain → application → infrastructure
consolidado-service/    domain → application → infrastructure
web/                    tela, nginx e testes da tela
infra/                  Keycloak, Prometheus e Grafana
scripts/                demonstração, conciliação, backup, reconstrução, carga e escala
```

