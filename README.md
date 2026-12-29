# Fluxo de Caixa

[![testes](https://github.com/rodrigo-mazoni/fluxo-de-caixa/actions/workflows/ci.yml/badge.svg)](https://github.com/rodrigo-mazoni/fluxo-de-caixa/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-437291)
![Spring Boot 4.2](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F)
![Kafka 4.4](https://img.shields.io/badge/Kafka-4.4-231F20)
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
| 50 lançamentos por segundo, sem perder nenhum | Uma transação local por registro; o restante é assíncrono | `scripts/carga-lancamentos.js` |
| Saber quem registrou cada valor | Autor vindo do token, gravado no livro imutável | `guardaQuemRegistrouEQuemEstornou` |
| Resistir a uso indevido | Permissão mínima no banco e no Kafka, limite de requisições | `scripts/protecoes.sh` |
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
| Consolidado sob 50 req/s, com uma de duas cópias derrubada no meio | Até 5% de perda | 0 falhas em 3.002 consultas; 95% em até 9 ms | `./scripts/escala.sh` |
| Registro sob 50 lançamentos por segundo | Nenhuma perda | 1.500 de 1.500 gravados; 95% em até 26 ms | `docker compose --profile carga run --rm carga run scripts/carga-lancamentos.js` |
| Consolidado e o banco dele parados | Lançamentos no ar | Todos registrados; o saldo se corrigiu ao religar | `./scripts/demo.sh` |
| Serviço de lançamentos religado com o Kafka parado | Lançamentos no ar | Registrando de novo em 11 s | `KafkaForaDoArIT` |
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
| API dos dois serviços | http://localhost:8090/api/v1 |
| Keycloak (emissor de tokens) | http://localhost:8180 |

Para mudar portas ou senhas, copie [`.env.exemplo`](.env.exemplo) para `.env` antes da primeira partida.

**Já usava uma versão anterior?** Rode `docker compose up -d --build --wait`: os dados são mantidos e os bancos se atualizam sozinhos. As portas 8081 e 8082 deixaram de existir; a API agora fica só em 8090.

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

curl -i http://localhost:8090/api/v1/lancamentos \
  -H "Authorization: Bearer $TOKEN" -H "Idempotency-Key: venda-001" -H "Content-Type: application/json" \
  -d '{"tipo":"CREDITO","valor":150.75,"data":"2026-01-10","descricao":"Venda balcão"}'

curl -s "http://localhost:8090/api/v1/consolidados/2026-01-10" -H "Authorization: Bearer $TOKEN"
```

| Método e rota | Função |
|---|---|
| `POST /api/v1/lancamentos` | Registra. 201 se novo, 200 se repetido, 409 se a chave foi usada com outro conteúdo |
| `POST /api/v1/lancamentos/{id}/estorno` | Estorna, no máximo uma vez |
| `GET /api/v1/lancamentos/{id}` | Consulta um lançamento |
| `GET /api/v1/lancamentos?data=&cursor=&limite=` | Extrato do dia, paginado |
| `GET /api/v1/consolidados/{data}` | Saldo de um dia |
| `GET /api/v1/consolidados?inicio=&fim=` | Saldo por dia em um período de até 93 dias |

Todas as rotas exigem token e, acima de 200 requisições por segundo, respondem 429. Existe um segundo comerciante, `loja-b` (segredo `loja-b-segredo-local`), para conferir o isolamento. O contrato completo está em [openapi.yaml](contratos/openapi.yaml), e os testes de integração conferem cada resposta com ele.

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
docker compose --profile carga run --rm carga run scripts/carga-lancamentos.js   # 50 lançamentos/s por 30 s
./scripts/protecoes.sh                                     # tenta burlar Kafka, banco e API
./scripts/escala.sh                                        # duas cópias do consolidado; uma é morta sob carga
docker compose --profile teste run --rm teste-tela         # tela em um navegador real; imagem de 3,6 GB
docker compose run --rm conciliacao                        # confere os dois bancos entre si
```

O teste da tela e a carga de lançamentos gravam na loja B. Não os rode se ela tiver dados reais: o livro não permite apagar.

| Tipo | O que garante | Quantidade |
|---|---|---:|
| Unitários e de arquitetura | Regras de negócio, tradução do evento, respostas de erro e dependência entre camadas | 76 |
| Integração | API, banco e Kafka reais, contratos, concorrência, permissões e queda do Kafka | 29 |
| Tela | Login, registro, estorno, extrato, período e CSV em um navegador real | 15 |

Os testes Java cobrem 94% das linhas de lançamentos e 96% das de consolidado. O build falha abaixo de 90% das linhas ou 75% dos desvios; o relatório fica em `*/target/site/jacoco/index.html`.

O GitHub roda tudo a cada envio à `main` ([ci.yml](.github/workflows/ci.yml)), exceto a carga de 3 minutos. Também analisa o código com o CodeQL (Java, JavaScript e o próprio CI) e reprova uma imagem com falha conhecida, grave ou crítica, que já tenha correção.

## Negócio

O comerciante precisa saber, todo dia, quanto entrou, quanto saiu e com quanto ficou. São duas necessidades com ritmos diferentes: **registrar**, que não pode parar porque acompanha a venda, e **consultar o saldo**, que tolera alguns segundos de atraso. Essa diferença orienta toda a arquitetura.

| Domínio | Tipo | Capacidades | Decisão |
|---|---|---|---|
| Lançamentos | Principal: fonte da verdade financeira | Registrar, estornar, extrato do dia | Construir com o maior rigor |
| Consolidação | Suporte: derivado, pode ser refeito | Saldo do dia, relatório por período, reconstrução, conciliação | Construir simples |
| Identidade | Genérico: não diferencia o negócio | Login e autorização | Produto pronto |
| Observabilidade | Genérico | Métricas, painel, alertas e rastros | Produto pronto |

**Relação entre os domínios:** Lançamentos publica um evento versionado e não sabe quem o consome. Consolidação valida esse evento e o traduz para o próprio modelo na entrada.

| Termo | Significado |
|---|---|
| Lançamento | Entrada (crédito) ou saída (débito) já realizada. Imutável |
| Estorno | Lançamento oposto que anula outro |
| Data do lançamento | Dia a que o valor pertence, no fuso do comerciante. Difere do momento do registro |
| Saldo inicial e final | Acumulado antes e depois do dia |

**Regras**

1. O valor é sempre positivo, com até 2 casas; o sinal vem do tipo. Com 3 casas, é recusado, não arredondado.
2. Um lançamento não é alterado nem apagado, e registra quem o fez.
3. Cada lançamento tem no máximo um estorno, e um estorno não é estornado.
4. O estorno entra na data em que é feito: um dia já reportado não muda por causa de uma correção.
5. Lançamento retroativo é aceito a partir de 01/01/2000; com data futura, não.
6. Um comerciante só enxerga os próprios dados.

## Requisitos

| Ponto ambíguo do enunciado | Leitura adotada |
|---|---|
| "50 requisições por segundo": consultas ou lançamentos? | Projetado para os dois |
| "5% de perda" vale para lançamentos? | Não. Só para consultas; perda de lançamento aceita é zero |
| Saldo do dia ou acumulado? | O relatório traz os dois |
| Quantos comerciantes? | Vários, isolados pelo token |

**Funcionais**

| Id | Requisito | Critério de aceite |
|---|---|---|
| RF01 | Registrar lançamento | Dados válidos retornam 201 e aparecem no extrato |
| RF02 | Registro idempotente | Repetir a mesma chave não duplica, nem com requisições simultâneas |
| RF03 | Estornar | Gera o lançamento oposto; repetir devolve o mesmo estorno |
| RF04 | Extrato do dia | Paginado, sem repetir nem pular itens |
| RF05 | Saldo de um dia | Saldo inicial, créditos, débitos, resultado, saldo final e quantidade |
| RF06 | Saldo por período | Até 93 dias, inclusive os sem movimento |
| RF07 | Atualidade do saldo | A resposta informa `atualizadoEm` |
| RF08 | Uso pela tela | Login, registro, estorno, extrato, saldo e CSV |

**Não funcionais**

| Atributo | Meta | Verificação |
|---|---|---|
| Isolamento de falha | Lançamentos no ar com o consolidado fora | `KafkaForaDoArIT`, `demo.sh` |
| Vazão | 50 consultas/s com erro < 5% (alvo interno < 1%); 50 lançamentos/s sem perda | `carga.js`, `escala.sh`, `carga-lancamentos.js` |
| Latência | 95% das consultas em menos de 300 ms | `carga.js` |
| Durabilidade | Nenhum lançamento confirmado se perde | Testes de integração |
| Atualidade | Saldo em até 5 s, em 95% dos casos | Métrica `consolidado.atraso` |
| Exatidão | Saldo igual à soma dos lançamentos | `conciliar.sh` |
| Recuperação | Lançamentos: até o último backup. Consolidado: refeito em até 4 h | `restaurar.sh`, `reconstruir.sh` |
| Segurança | Token, escopo, isolamento por comerciante e autoria | `ValidacaoDoTokenTest`, `protecoes.sh` |

As metas de latência, atualidade e recuperação são propostas nossas, a validar com o negócio. Premissas: moeda única (real), fuso `America/Sao_Paulo` e um comerciante por usuário.

## Arquitetura

Dois serviços orientados a eventos, com escrita e leitura separadas (CQRS) **entre** eles. Este é o ambiente completo:

```mermaid
flowchart TB
    U([Comerciante / PDV])
    subgraph M[Sua máquina: portas só em 127.0.0.1]
        W[nginx: entrada única<br/>tela, API e limite de requisições]
        KC[Keycloak]
        L[Lançamentos]
        C[Consolidado]
        K{{Kafka<br/>um usuário por serviço}}
        PL[(PostgreSQL<br/>lançamentos)]
        PC[(PostgreSQL<br/>consolidado)]
        OBS[Prometheus, Grafana e Jaeger<br/>opcionais]
    end
    U -.->|login| KC
    U --> W
    W --> L
    W --> C
    L --> PL
    L -->|outbox| K
    K --> C
    C --> PC
    L -.-> OBS
    C -.-> OBS
```

### Do registro ao saldo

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

### Dados

```mermaid
erDiagram
    LANCAMENTO {
        uuid id PK
        uuid comerciante_id "único com chave_idempotencia"
        varchar chave_idempotencia
        varchar tipo "CREDITO ou DEBITO"
        numeric valor "maior que zero"
        date data
        uuid estorno_de FK "único"
        varchar registrado_por "autor, vindo do token"
    }
    OUTBOX {
        bigint sequencia PK
        uuid evento_id UK "igual ao id do lançamento"
        text payload
        timestamptz publicado_em "nulo enquanto pendente"
    }
    SALDO_DIARIO {
        uuid comerciante_id PK
        date data PK
        numeric total_creditos
        numeric total_debitos
    }
    EVENTO_PROCESSADO {
        uuid evento_id PK
    }
    LANCAMENTO |o--o| LANCAMENTO : estorna
    LANCAMENTO ||--o| OUTBOX : gera
```

As duas primeiras tabelas ficam no banco de lançamentos; as outras, no do consolidado.

### O que acontece quando algo cai

| Falha | Lançamentos | Consolidado |
|---|---|---|
| Consolidado fora | Normal | Ao voltar, consome o que ficou no Kafka |
| Kafka fora | Normal, inclusive se for religado durante a queda; eventos esperam na outbox | Responde com o último saldo |
| Banco de lançamentos fora | 503; repetir é seguro pela chave de idempotência | Responde com o último saldo |
| Evento fora do contrato | Normal | Vai para uma fila separada (DLQ), com alerta |
| Login fora | Quem já entrou continua até o token vencer | Igual |
| Entrada (nginx) fora | Inacessível até o Docker religar; nada se perde | Igual |

### Como cresce

| Parte | Como cresce | Primeiro limite |
|---|---|---|
| APIs | Mais cópias, sem estado em memória | Conexões do banco: 10 por cópia |
| Consumo de eventos | Até 6 consumidores, um por partição | 2 cópias já ocupam as 6 partições |
| Leitura | Réplica do banco e, depois, cache | Cerca de 1.500 consultas por segundo no banco |
| Volume | Dividir os lançamentos por mês | Dezenas de milhões de linhas |

### Produção de referência

Desenho com alta disponibilidade, não implantado:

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

| Decisão | Motivo | Alternativa recusada | Preço da escolha |
|---|---|---|---|
| Dois serviços ligados por eventos | A queda ou o pico de um não atinge o outro | Monólito modular: mais simples, mas sem isolamento. REST entre os dois: o registro dependeria do consolidado. Serverless: partida lenta na escrita | Saldo com segundos de atraso e mais peças para operar |
| Outbox transacional | Banco e Kafka não têm transação comum | Publicar após gravar: perde o evento se o processo morrer. Debezium: mesma garantia, com mais um componente | Entrega repetida possível; o consumidor descarta |
| Kafka | Guarda o histórico e aceita novos consumidores | RabbitMQ: descarta a mensagem consumida | A fila de erros é responsabilidade da aplicação |
| Projeção por dia, idempotente | Evento repetido ou fora de ordem não altera o resultado | Somar os lançamentos a cada consulta: levaria a leitura ao banco crítico | Uma marca por evento, guardada por 30 dias |
| Acumulado calculado na leitura | Um lançamento retroativo altera uma linha só | Gravar o acumulado: reescreveria todos os dias seguintes | A consulta soma uma linha por dia anterior |
| Java 21 e Spring Boot 4.2 | Suporte longo; threads virtuais dispensam programação reativa | WebFlux: complexidade sem ganho neste volume | |
| PostgreSQL com SQL direto | Restrição única e soma concorrente correta, visíveis no código | JPA: esconderia as instruções que importam | SQL específico do PostgreSQL |
| Comerciante e autor no token | Nenhuma rota precisa conferir a posse | Id na URL: basta esquecer uma conferência para vazar dados | O provedor de identidade precisa emitir os dois |
| Sem cache | O banco aguenta cerca de 30 vezes o pico | Cache: mais um componente e risco de saldo velho | |
| Tela sem framework | É uma página só | React ou Angular: dezenas de dependências para manter | Login escrito à mão, com PKCE |
| Só execução local | Sobe com um comando, sem conta externa | Manter também a nuvem: código sem uso envelhece | Sem alta disponibilidade: se a máquina para, tudo para |

## Migração de um legado

O enunciado não cita um legado. Se houver, a troca é gradual, e cada etapa pode ser desfeita:

| Etapa | O que muda | Avança quando | Como voltar |
|---|---|---|---|
| 1. Preparar | Um gateway na frente do sistema antigo | 1 semana estável | Remover a rota |
| 2. Espelhar | As mudanças do legado viram eventos; o consolidado novo calcula em paralelo | 15 dias sem divergência | Desligar o adaptador |
| 3. Ler no novo | A consulta migra por grupos de comerciantes | Metas atendidas, sem divergência | A rota volta ao legado |
| 4. Escrever no novo | O registro migra por comerciante | Um fechamento mensal sem ajuste | A rota volta; o legado tem os dados |
| 5. Desligar | O legado é arquivado | 90 dias sem uso | Backup |

Em cada momento, um comerciante tem **uma única fonte de escrita**: escrita dupla é a causa clássica de divergência. A carga histórica usa ids calculados a partir da chave antiga, para que repeti-la não duplique.

## Segurança

**Critérios para consumir os serviços**

| Critério | Regra |
|---|---|
| Autenticação | Token OAuth 2.0. `client_credentials` para sistemas; login com PKCE para pessoas |
| Autorização | Cada serviço confere assinatura, emissor, validade, audiência e escopo. O que não é permitido é negado |
| Isolamento | O comerciante vem do token, nunca da URL ou do corpo. Dado alheio retorna 404 |
| Escrita segura | `Idempotency-Key` obrigatória ao registrar |
| Limites | 200 requisições por segundo por origem, período de até 93 dias, página de até 200 itens |
| Erros | Código estável em toda resposta, sem detalhe interno |

**Ameaças e controles**

| Ameaça | Controle |
|---|---|
| Alterar ou apagar um lançamento | O usuário do serviço no banco só lê e acrescenta; gatilhos barram até o dono do banco, a menos que ele os desligue |
| Negar a autoria de um registro | Cada lançamento guarda quem o fez, pelo identificador do token |
| Evento falso no Kafka | Um usuário por serviço: só Lançamentos publica no tópico, e só Consolidado o lê |
| Excesso de requisições | Entrada única com limite e resposta 429; memória limitada por contêiner |
| Senha por tentativa e erro | O Keycloak bloqueia por um tempo |
| Script malicioso na tela | Texto nunca vira HTML, só rodam scripts da própria origem e o token fica apenas na memória |
| Falha em dependência ou imagem | Dependabot, CodeQL e busca de falhas a cada envio e toda semana; imagem mínima; ações do CI fixadas pelo código exato |
| Invasão de um contêiner | Sem ganho de privilégios e com as permissões do sistema reduzidas ao mínimo; os serviços Java não usam root nem gravam em disco |

**Dados pessoais:** a descrição não vai para o evento nem para o log, e o autor é guardado por identificador, não por nome.

**Limites conhecidos:** não há TLS, porque o tráfego não sai da máquina, e as senhas padrão são de demonstração. Antes de expor na rede, acrescente TLS e troque as senhas. O serviço ainda conhece a senha do dono do banco, usada só para migrar; em produção, a migração seria um passo separado. Como relatar uma falha: [SECURITY.md](SECURITY.md).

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
| TLS entre os contêineres | Ao abrir as portas para a rede |
| Migração do banco fora do serviço | Na primeira implantação em produção |
| Limite de requisições por cliente, e não por origem | Quando houver um gateway |
| Captura de mudanças (Debezium) na outbox | Acima de cerca de 1.000 eventos por segundo |
| Particionar os lançamentos por mês | Dezenas de milhões de linhas |
| Fechamento contábil, categorias e previsão | Demanda do negócio |

## Organização do código

```
lancamentos-service/    domain → application → infrastructure
consolidado-service/    domain → application → infrastructure
web/                    tela, nginx e testes da tela
infra/                  Keycloak, imagens corrigidas de Kafka, PostgreSQL e nginx, permissões do Kafka, Prometheus e Grafana
scripts/                demonstração, proteções, conciliação, backup, reconstrução, carga e escala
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
