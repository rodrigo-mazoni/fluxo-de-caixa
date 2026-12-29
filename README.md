# Fluxo de Caixa

[![testes](https://github.com/rodrigo-mazoni/fluxo-de-caixa/actions/workflows/ci.yml/badge.svg)](https://github.com/rodrigo-mazoni/fluxo-de-caixa/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-437291)
![Spring Boot 4.2](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F)
![Kafka 4.1](https://img.shields.io/badge/Kafka-4.1-231F20)
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-4169E1)

Controle de lançamentos (débitos e créditos) de um comerciante e relatório do saldo diário consolidado.

São dois serviços independentes. O de **lançamentos** grava o fato financeiro; o de **consolidado** mantém o saldo por dia a partir dos eventos do primeiro. Eles só se comunicam pelo Kafka, então a queda do consolidado não afeta o registro de lançamentos.

O projeto roda inteiro na sua máquina, com Docker, sem nuvem nem conta externa.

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

**Conteúdo:** [Requisitos atendidos](#requisitos-atendidos) · [Resultados medidos](#resultados-medidos) · [Rodar localmente](#rodar-localmente) · [API](#usar-a-api) · [Testes](#testes) · [Negócio](#negócio) · [Requisitos](#requisitos) · [Arquitetura](#arquitetura) · [Decisões](#decisões) · [Segurança](#segurança) · [Operação](#operação) · [Migração](#migração-de-um-legado) · [Custos](#custos) · [Evoluções](#evoluções) · [Código](#organização-do-código)

## Requisitos atendidos

| Requisito | Solução | Onde verificar |
|---|---|---|
| Controle de lançamentos | API idempotente, livro imutável, correção por estorno | `LancamentosIT` |
| Saldo diário consolidado | Projeção por dia, com saldo inicial e final | `ConsolidadoIT` |
| Lançamentos no ar com o consolidado fora | Outbox transacional + Kafka + bancos separados | `KafkaForaDoArIT` e `scripts/demo.sh` |
| Saldo igual à soma dos lançamentos | Conciliação independente entre os dois bancos | `scripts/conciliar.sh` |
| 50 req/s com até 5% de perda | Leitura de uma projeção pronta, serviço sem estado | `scripts/carga.js` (limite de 1%) |
| Continuar atendendo se uma cópia cair | Cópias do consolidado com a carga dividida pelo nginx | `scripts/escala.sh` |

Onde está cada item pedido no enunciado:

| Item | Seção |
|---|---|
| Domínios funcionais e capacidades de negócio | [Negócio](#negócio) |
| Requisitos funcionais e não funcionais refinados | [Requisitos](#requisitos) |
| Arquitetura alvo | [Arquitetura](#arquitetura) |
| Justificativa de tecnologias e do tipo de arquitetura | [Decisões](#decisões) |
| Testes | [Testes](#testes) |
| Como funciona e como rodar | [Rodar localmente](#rodar-localmente) |
| Arquitetura de transição | [Migração de um legado](#migração-de-um-legado) |
| Custos de infraestrutura e licenças | [Custos](#custos) |
| Monitoramento e observabilidade | [Operação](#operação) |
| Segurança para consumo dos serviços | [Segurança](#segurança) |
| Evoluções futuras | [Evoluções](#evoluções) |

## Resultados medidos

Em um notebook, com o Docker limitado a 4 GB de memória:

| Situação | Exigido | Medido | Como repetir |
|---|---|---|---|
| Consolidado sob 50 req/s, com uma de duas cópias derrubada no meio | Até 5% de perda | 0 falhas em 3.002 consultas; 95% em até 10 ms | `./scripts/escala.sh` |
| Consolidado e o banco dele parados | Lançamentos no ar | Todos registrados; o saldo se corrigiu ao religar | `./scripts/demo.sh` |
| Serviço de lançamentos religado com o Kafka parado | Lançamentos no ar | Registrando de novo em 12 s | `KafkaForaDoArIT` |
| Soma dos lançamentos comparada ao saldo | Iguais | Sem divergência depois de todos os testes acima | `docker compose run --rm conciliacao` |

## Rodar localmente

Requer Docker com Compose, cerca de 3 GB de memória livre no Docker e 6 GB de disco na primeira vez. Java e Maven não são necessários para esta parte. No Windows, rode os scripts `.sh` no Git Bash.

```bash
git clone https://github.com/rodrigo-mazoni/fluxo-de-caixa.git
cd fluxo-de-caixa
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
| Copiar os dados para um arquivo | `./scripts/backup.sh` ([detalhes](#operação)) |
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

Todas as rotas exigem token. Existe um segundo comerciante, `loja-b` (segredo `loja-b-segredo-local`), para conferir o isolamento. O contrato completo está em [openapi.yaml](contratos/openapi.yaml), e os testes de integração conferem cada resposta com ele.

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

| Tipo | O que garante | Quantidade |
|---|---|---:|
| Unitários e de arquitetura | Regras de negócio, tradução do evento, respostas de erro e dependência entre camadas | 74 |
| Integração | API, banco e Kafka reais, contratos, concorrência e queda do Kafka | 27 |
| Tela | Login, registro, estorno, extrato, período e CSV em um navegador real | 15 |

Os testes Java cobrem 94% das linhas de lançamentos e 96% das de consolidado. O build falha abaixo de 90% das linhas ou 75% dos desvios; o relatório fica em `*/target/site/jacoco/index.html`.

O GitHub roda tudo a cada envio à `main` ([ci.yml](.github/workflows/ci.yml)), exceto a carga de 3 minutos, e também analisa o código com o CodeQL.

## Negócio

| Domínio | Tipo | Capacidades | Decisão |
|---|---|---|---|
| Lançamentos | Principal: fonte da verdade financeira | Registrar, estornar, extrato do dia | Construir com o maior rigor |
| Consolidação | Suporte: derivado, pode ser refeito | Saldo do dia, relatório por período, reconstrução | Construir simples |
| Identidade | Genérico | Login e autorização | Produto pronto |

Regras principais: o valor é sempre positivo, com até 2 casas, e o sinal vem do tipo; lançamento não é alterado nem apagado; cada um tem no máximo um estorno, que entra na data em que é feito; data futura não é aceita; um comerciante só enxerga os próprios dados.

## Requisitos

| Ponto ambíguo do enunciado | Leitura adotada |
|---|---|
| "50 requisições por segundo": consultas ou lançamentos? | Projetado para os dois |
| "5% de perda" vale para lançamentos? | Não. Só para consultas; perda de lançamento aceita é zero |
| Saldo do dia ou acumulado? | O relatório traz os dois |
| Quantos comerciantes? | Vários, isolados pelo token |

| Atributo | Meta | Verificação |
|---|---|---|
| Isolamento de falha | Lançamentos no ar com o consolidado fora | `KafkaForaDoArIT`, `demo.sh` |
| Vazão | 50 req/s no consolidado, erro < 5% (alvo interno < 1%) | `carga.js`, `escala.sh` |
| Latência | 95% das consultas em menos de 300 ms | `carga.js` |
| Durabilidade | Nenhum lançamento confirmado se perde | Testes de integração |
| Atualidade | Saldo em até 5 s, em 95% dos casos | Métrica `consolidado.atraso` |
| Exatidão | Saldo igual à soma dos lançamentos | `conciliar.sh` |

As metas de latência e atualidade são propostas nossas.

## Arquitetura

```mermaid
sequenceDiagram
    actor C as Comerciante
    participant L as Lançamentos
    participant DL as Banco de lançamentos
    participant K as Kafka
    participant S as Consolidado
    participant DS as Banco do consolidado
    C->>L: registra um lançamento
    L->>DL: lançamento + evento (uma transação)
    L-->>C: 201 Criado
    Note over L,K: a partir daqui, fora da requisição
    L->>DL: lê eventos pendentes
    L->>K: publica
    K-->>L: confirma
    L->>DL: marca como publicado
    K->>S: entrega o evento
    S->>DS: marca o evento + soma no dia (uma transação)
```

O cliente recebe a resposta assim que o lançamento está gravado, sem esperar o Kafka nem o consolidado. Se o Kafka entregar um evento duas vezes, a marca impede a soma dupla; como somar não depende da ordem, a sequência dos eventos também não importa.

| Falha | Lançamentos | Consolidado |
|---|---|---|
| Consolidado fora | Normal | Ao voltar, consome o que ficou no Kafka |
| Kafka fora | Normal, inclusive se for religado durante a queda; eventos esperam na outbox | Responde com o último saldo |
| Banco de lançamentos fora | 503; repetir é seguro pela chave de idempotência | Responde com o último saldo |
| Evento fora do contrato | Normal | Vai para uma fila separada (DLQ), com alerta |

**Produção de referência** (desenho, não implantado):

```mermaid
flowchart TB
    U([Comerciante / PDV]) -->|HTTPS| GW[Gateway de API<br/>limite por cliente]
    U -.->|login| ID[Provedor de identidade]
    subgraph REDE[Rede virtual, duas zonas]
        subgraph APP[Contêineres com balanceador]
            W[Tela<br/>2 réplicas]
            L[Lançamentos<br/>2 a 6 réplicas]
            C[Consolidado<br/>2 a 6 réplicas]
        end
        K{{Mensageria<br/>protocolo Kafka}}
        PL[(PostgreSQL lançamentos<br/>réplica em outra zona)]
        PC[(PostgreSQL consolidado<br/>nó único)]
    end
    GW --> W
    GW --> L
    GW --> C
    L --> PL
    L -->|outbox| K
    K --> C
    C --> PC
```

O banco de lançamentos tem réplica e o do consolidado não, porque um guarda a verdade e o outro pode ser refeito.

## Decisões

| Decisão | Motivo | Alternativa recusada |
|---|---|---|
| Dois serviços ligados por eventos | A queda ou o pico de um não atinge o outro | Monólito modular: mais simples, mas sem isolamento. REST entre os dois: o registro dependeria do consolidado |
| Outbox transacional | Banco e Kafka não têm transação comum | Publicar após gravar: perde o evento se o processo morrer |
| Kafka | Guarda o histórico e aceita novos consumidores | RabbitMQ: descarta a mensagem consumida |
| Java 21 e Spring Boot 4.2 | Suporte longo; threads virtuais dispensam programação reativa | |
| PostgreSQL com SQL direto | Restrição única e soma concorrente correta, visíveis no código | JPA: esconderia as instruções que importam |
| Acumulado calculado na leitura | Um lançamento retroativo altera uma linha só | Gravar o acumulado: reescreveria todos os dias seguintes |
| Sem cache | O banco aguenta cerca de 1.500 consultas por segundo | Cache: mais um componente e risco de saldo velho |
| Tela sem framework | É uma página só | React ou Angular: dezenas de dependências para manter |

## Migração de um legado

O enunciado não cita um legado. Se houver, a troca é gradual, e cada etapa pode ser desfeita:

1. **Preparar:** um gateway na frente do sistema antigo, sem mudar nada.
2. **Espelhar:** as mudanças do legado viram eventos, e o consolidado novo calcula em paralelo. Avança com 15 dias sem divergência.
3. **Ler no novo:** a consulta de saldo migra por grupos de comerciantes.
4. **Escrever no novo:** o registro migra por comerciante, com uma única fonte de escrita por vez.
5. **Desligar** o antigo após 90 dias sem uso.

## Segurança

- **Autenticação:** token OAuth 2.0. `client_credentials` para sistemas; login com PKCE para pessoas.
- **Autorização:** cada serviço valida assinatura, emissor, validade, audiência e escopo. O que não é permitido é negado.
- **Isolamento:** o comerciante vem do token, nunca da URL ou do corpo. Dado alheio retorna 404.
- **Livro imutável:** não há rota de alteração, e um gatilho no banco bloqueia UPDATE e DELETE.
- **Dados pessoais:** a descrição não vai para o evento nem para o log.
- **Contêineres:** os serviços Java rodam sem usuário root, com disco somente leitura e sem permissões especiais do sistema.
- **Só para uso local:** as portas escutam em `127.0.0.1`, sem TLS e com senhas de demonstração. Troque isso antes de expor na rede.

## Operação

- **Observabilidade:** métricas, painel com as metas, [alertas](infra/prometheus/alertas.yml), logs em JSON e um rastro único do registro até o saldo.
- **Backup:** `./scripts/backup.sh /d/minha-pasta` copia os lançamentos; guarde em outro disco. Para voltar: `./scripts/restaurar.sh arquivo.dump --substituir`. O saldo é refeito a partir deles.

| Sintoma | O que fazer |
|---|---|
| Porta ocupada ao subir | Definir outra no `.env` ([portas](#rodar-localmente)) |
| Um serviço não fica saudável | `docker compose ps` mostra qual; `docker compose logs --tail 100 NOME` mostra o motivo |
| Contêiner encerrado com código 137 | Falta memória: reservar ao menos 3 GB ao Docker |
| Saldo não acompanha os lançamentos | Ver `docker compose logs kafka consolidado`; os eventos esperam e entram ao normalizar |
| Saldo diferente da soma | `docker compose run --rm conciliacao` mostra o dia; `./scripts/reconstruir.sh` refaz o saldo |

## Custos

Rodar localmente não custa nada, e todas as licenças são gratuitas (confira a do Docker Desktop em empresas maiores). A produção de referência, estimada na Azure:

| Item (US$ por mês) | Inicial | Produção |
|---|---:|---:|
| Contêineres dos serviços e da tela | 98,55 | 197,10 |
| Bancos PostgreSQL | 102,20 | 452,60 |
| Mensageria | 87,60 | 109,50 |
| Gateway | sem | 150,00 |
| Logs | 0,00 | 69,00 |
| **Total** | **288,35** | **978,20** |

Região Brazil South, [preços públicos](https://prices.azure.com/api/retail/prices) de 29/12/2026, sem impostos. Reserve mais 15% para armazenamento, tráfego e itens menores. O cenário inicial põe os dois bancos no mesmo servidor: serve para validar o produto, não para operar.

## Evoluções

| Evolução | Quando fazer |
|---|---|
| Cadastro de usuários e lojas pela tela | Mais de alguns usuários |
| Agendar conciliação e backup | Uso diário com dados reais |
| TLS e autenticação entre os contêineres | Ao abrir as portas para a rede |
| Captura de mudanças (Debezium) na outbox | Acima de cerca de 1.000 eventos por segundo |
| Particionar os lançamentos por mês | Dezenas de milhões de linhas |
| Fechamento contábil, categorias e previsão | Demanda do negócio |

## Organização do código

```
lancamentos-service/    domain → application → infrastructure
consolidado-service/    domain → application → infrastructure
web/                    tela, nginx e testes da tela
infra/                  Keycloak, Prometheus e Grafana
scripts/                demonstração, conciliação, backup, reconstrução, carga e escala
contratos/              API (OpenAPI) e evento (JSON Schema), conferidos pelos testes
```

### Clean Code e SOLID

| Princípio | Como aparece aqui |
|---|---|
| Responsabilidade única | `Lancamento` representa o fato e `RegrasDeLancamento` diz o que ele aceita. Publicar, medir e expurgar a outbox são três classes. Na tela, um módulo por assunto, ligados em `tela.js` |
| Aberto para extensão | Um novo consumidor assina o evento sem mudar Lançamentos. Trocar o Kafka ou o banco exige outro adaptador, não outro caso de uso |
| Substituição | Os testes trocam o banco por implementações em memória das mesmas interfaces, e os casos de uso não percebem |
| Interfaces enxutas | No consolidado, quem soma usa `SaldoDiarioRepository` e quem consulta usa `ConsultaDeSaldo` |
| Inversão de dependência | A aplicação define as interfaces e a infraestrutura as implementa |

Também seguimos: nomes do negócio, em português; objetos imutáveis; valores inválidos recusados na criação (`Periodo`, `Lancamento`); e comentários que explicam o porquê, não o quê.

O `ArquiteturaTest` quebra o build se uma camada passar a depender de outra indevida.

**Repetição proposital:** o tratamento de erros HTTP e a leitura do token são parecidos nos dois serviços. Uma biblioteca comum os obrigaria a evoluir juntos, justamente o que a separação evita. Os serviços não compartilham biblioteca: o único acoplamento é o [contrato do evento](contratos/lancamento-registrado.v1.schema.json).
