#!/usr/bin/env bash
# Demonstra o requisito central: com o consolidado fora do ar, os lançamentos continuam;
# quando ele volta, o saldo se atualiza sozinho. Requer: docker compose up -d --build
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_IGNORE_ORPHANS=1 # a observabilidade é opcional e fica em outro arquivo
if [ -f .env ]; then . ./.env; fi
LANC=http://localhost:${PORTA_LANCAMENTOS:-8081}/api/v1/lancamentos
CONS=http://localhost:${PORTA_CONSOLIDADO:-8082}/api/v1/consolidados
TOKEN_URL=http://localhost:${PORTA_KEYCLOAK:-8180}/realms/fluxo-caixa/protocol/openid-connect/token
# "BRT3" (UTC-3) em vez de America/Sao_Paulo: o Git Bash não tem a lista de fusos e usaria UTC, adiantando o dia às 21h.
HOJE=$(TZ=BRT3 date +%F)

token() {
  curl -sf "$TOKEN_URL" -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-segredo-local" |
    sed -E 's/.*"access_token":"([^"]+)".*/\1/'
}
aguardar() { # descrição, comando
  local d=$1; shift
  for _ in $(seq 1 60); do if "$@" >/dev/null 2>&1; then return; fi; sleep 2; done
  echo "Tempo esgotado: $d" >&2; exit 1
}
lancar() { # chave tipo valor
  curl -s -o /dev/null -w "  $2 $3 -> HTTP %{http_code}\n" "$LANC" -H "Authorization: Bearer $T" \
    -H "Idempotency-Key: $1" -H 'Content-Type: application/json' \
    -d "{\"tipo\":\"$2\",\"valor\":$3,\"data\":\"$HOJE\",\"descricao\":\"demo\"}"
}
saldo() { curl -sf "$CONS/$HOJE" -H "Authorization: Bearer $T" | sed -E 's/.*"saldoFinal":(-?[0-9.]+).*/\1/'; }

echo "1. Aguardando os serviços"
aguardar "autenticação" token loja-a
T=$(token loja-a)
aguardar "lançamentos" curl -sf "$LANC?data=$HOJE" -H "Authorization: Bearer $T"
aguardar "consolidado" curl -sf "$CONS/$HOJE" -H "Authorization: Bearer $T"
R=$(date +%s)

echo "2. Lançamentos com tudo no ar (o terceiro repete a chave do primeiro: 200, sem duplicar)"
lancar "$R-1" CREDITO 500.00; lancar "$R-2" DEBITO 120.50; lancar "$R-1" CREDITO 500.00
sleep 5; ANTES=$(saldo); echo "  saldo: $ANTES"

echo "3. Derrubando o consolidado e o banco dele"
docker compose stop consolidado db-consolidado
lancar "$R-3" CREDITO 80.00; lancar "$R-4" DEBITO 10.00

echo "4. Religando: o saldo deve incluir os lançamentos feitos durante a queda (+70.00)"
docker compose start db-consolidado consolidado
aguardar "consolidado" curl -sf "$CONS/$HOJE" -H "Authorization: Bearer $T"
sleep 10; DEPOIS=$(saldo); echo "  saldo: $DEPOIS"
awk -v a="$ANTES" -v d="$DEPOIS" 'BEGIN { exit !(d - a > 69.99 && d - a < 70.01) }' ||
  { echo "FALHOU: a diferença deveria ser 70.00" >&2; exit 1; }
echo "OK: nenhum lançamento se perdeu"
