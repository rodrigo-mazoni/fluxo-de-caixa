#!/usr/bin/env bash
# Demonstra o requisito central: com o consolidado fora do ar, os lançamentos continuam;
# quando ele volta, o saldo se atualiza sozinho. Requer: docker compose up -d --build
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_IGNORE_ORPHANS=1 # a observabilidade é opcional e fica em outro arquivo
if [ -f .env ]; then . ./.env; fi
API=http://localhost:${PORTA_TELA:-8090}/api/v1
LANC=$API/lancamentos
CONS=$API/consolidados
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
aguardar_saldo() { # saldo esperado: o evento chega em instantes; mostra quanto levou
  local atual inicio=$SECONDS
  while :; do
    atual=$(saldo || true)
    if awk -v a="$atual" -v e="$1" 'BEGIN { exit !(a - e < 0.005 && e - a < 0.005) }'; then
      echo "  saldo: $atual (em até $((SECONDS - inicio + 1)) s)"; return
    fi
    if [ $((SECONDS - inicio)) -ge 60 ]; then echo "FALHOU: saldo $atual; deveria ser $1" >&2; exit 1; fi
    sleep 0.5
  done
}
mais() { awk -v a="$1" -v b="$2" 'BEGIN { printf "%.2f", a + b }'; }
saldo() { curl -sf "$CONS/$HOJE" -H "Authorization: Bearer $T" | sed -E 's/.*"saldoFinal":(-?[0-9.]+).*/\1/'; }

echo "1. Aguardando os serviços"
aguardar "autenticação" token loja-a
T=$(token loja-a)
aguardar "lançamentos" curl -sf "$LANC?data=$HOJE" -H "Authorization: Bearer $T"
aguardar "consolidado" curl -sf "$CONS/$HOJE" -H "Authorization: Bearer $T"
R=$(date +%s)
INICIAL=$(saldo); echo "  saldo inicial: $INICIAL"

echo "2. Lançamentos com tudo no ar (o terceiro repete a chave do primeiro: 200, sem duplicar)"
lancar "$R-1" CREDITO 500.00; lancar "$R-2" DEBITO 120.50; lancar "$R-1" CREDITO 500.00
ANTES=$(mais "$INICIAL" 379.50); aguardar_saldo "$ANTES"

echo "3. Derrubando o consolidado e o banco dele"
docker compose stop consolidado db-consolidado
lancar "$R-3" CREDITO 80.00; lancar "$R-4" DEBITO 10.00

echo "4. Religando: o saldo deve incluir os lançamentos feitos durante a queda (+70.00)"
docker compose start db-consolidado consolidado
aguardar "consolidado" curl -sf "$CONS/$HOJE" -H "Authorization: Bearer $T"
aguardar_saldo "$(mais "$ANTES" 70)"
echo "OK: nenhum lançamento se perdeu"
