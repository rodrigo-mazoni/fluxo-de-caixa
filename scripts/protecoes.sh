#!/usr/bin/env bash
# Tenta burlar as proteções do ambiente e falha se alguma tentativa der certo. Não altera nenhum dado.
#
# Uso: scripts/protecoes.sh        Requer: docker compose up -d --build --wait
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_IGNORE_ORPHANS=1
if [ -f .env ]; then . ./.env; fi
API=http://localhost:${PORTA_TELA:-8090}/api/v1
FALHAS=0

espera() { # descrição, texto esperado na recusa, comando
  local d=$1 texto=$2 saida; shift 2
  saida=$("$@" 2>&1 || true)
  if grep -q "$texto" <<< "$saida"; then echo "  OK: $d"; else
    echo "  FALHOU: $d" >&2; tail -3 <<< "$saida" >&2; FALHAS=$((FALHAS + 1))
  fi
}
produzir() { # usuário, senha: tenta publicar um evento como o usuário
  docker compose exec -T kafka bash -s "$1" "$2" <<'FIM'
printf 'security.protocol=SASL_PLAINTEXT\nsasl.mechanism=PLAIN\nsasl.jaas.config=org.apache.kafka.common.security.plain.PlainLoginModule required username="%s" password="%s";\n' "$1" "$2" > "/tmp/teste-$1"
echo falso | timeout 20 /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka:19092 \
  --topic lancamentos.registrados.v1 --producer.config "/tmp/teste-$1"
rm -f "/tmp/teste-$1"
FIM
}
no_banco() { # comando SQL, com o usuário do serviço
  docker compose exec -T -e PGPASSWORD="${SENHA_APP_LANCAMENTOS:-lancamentos-segredo-local}" db-lancamentos \
    psql -X -h 127.0.0.1 -U lancamentos_app lancamentos -c "$1"
}
rajada() { # 600 chamadas simultâneas: o limite são 200 por segundo, com folga de 100
  curl -sS --parallel --parallel-immediate --parallel-max 100 -o /dev/null -w '%{http_code}\n' \
    "$API/consolidados/2026-01-10?n=[1-600]" | sort | uniq -c
}

echo "1. Kafka"
espera "senha errada é recusada" "SaslAuthenticationException" produzir intruso errada
espera "o consolidado não consegue forjar um lançamento" "TopicAuthorizationException" \
  produzir consolidado "${SENHA_KAFKA_CONSOLIDADO:-consolidado-segredo-local}"
echo "2. Livro de lançamentos, com o usuário do próprio serviço"
espera "não altera" "permission denied" no_banco "UPDATE lancamento SET valor = 1"
espera "não apaga" "permission denied" no_banco "TRUNCATE lancamento CASCADE"
espera "não desliga a proteção" "must be owner" no_banco "ALTER TABLE lancamento DISABLE TRIGGER ALL"
echo "3. API"
espera "sem token não entra" "NAO_AUTENTICADO" curl -s "$API/consolidados/2026-01-10"
espera "excesso de requisições recebe 429" " 429" rajada

[ "$FALHAS" = 0 ] || { echo "FALHOU: $FALHAS proteção(ões)" >&2; exit 1; }
echo "OK: nenhuma tentativa passou"
