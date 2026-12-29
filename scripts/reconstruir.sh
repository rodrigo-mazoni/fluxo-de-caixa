#!/usr/bin/env bash
# Refaz o saldo a partir dos lançamentos. Lançamentos continua no ar; o consolidado mostra saldo
# parcial até o fim. Se for interrompido, rode de novo: ele sempre recomeça do zero.
#
# Uso: scripts/reconstruir.sh
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_IGNORE_ORPHANS=1 # a observabilidade é opcional e fica em outro arquivo

lancamentos() { docker compose exec -T db-lancamentos psql -X -q -v ON_ERROR_STOP=1 -U lancamentos -At "$@"; }
consolidado() { docker compose exec -T db-consolidado psql -X -q -v ON_ERROR_STOP=1 -U consolidado -At "$@"; }

echo "1. Situação atual (a reconstrução apaga esta evidência)"
docker compose run --rm -T conciliacao || true

echo "2. Zerando o saldo e republicando os lançamentos"
# Zerar e republicar andam juntos: republicar sobre um saldo existente somaria de novo os eventos
# com mais de 30 dias, cujas marcas já foram apagadas.
docker compose stop consolidado
consolidado -c 'TRUNCATE saldo_diario, evento_processado'
lancamentos < docs/operacao/republicar-historico.sql
docker compose up -d --no-deps --wait consolidado

echo "3. Acompanhando"
ANTERIOR=-1; PARADO=0
while :; do
  TOTAL=$(lancamentos -c 'SELECT count(*) FROM lancamento')
  FEITOS=$(consolidado -c 'SELECT coalesce(sum(quantidade), 0) FROM saldo_diario')
  echo "  $FEITOS de $TOTAL"
  if [ "$FEITOS" -ge "$TOTAL" ]; then break; fi
  if [ "$FEITOS" = "$ANTERIOR" ]; then PARADO=$((PARADO + 1)); else PARADO=0; fi
  if [ "$PARADO" -ge 24 ]; then
    echo "FALHOU: sem avanço há 2 minutos. Veja: docker compose logs lancamentos consolidado kafka" >&2; exit 1
  fi
  ANTERIOR=$FEITOS; sleep 5
done

echo "4. Conciliando"
docker compose run --rm -T conciliacao
