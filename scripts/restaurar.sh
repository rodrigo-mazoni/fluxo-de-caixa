#!/usr/bin/env bash
# Substitui os lançamentos atuais pelos de um backup e refaz o saldo. Antes, copia os dados atuais.
#
# Uso: scripts/restaurar.sh <arquivo.dump> --substituir
set -euo pipefail
if [ $# -ne 2 ] || [ "$2" != "--substituir" ]; then
  echo "Uso: $0 <arquivo.dump> --substituir   (os lançamentos atuais serão substituídos)" >&2; exit 2
fi
[ -f "$1" ] || { echo "Arquivo não encontrado: $1" >&2; exit 2; }
ARQUIVO="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
cd "$(dirname "$0")/.."
export COMPOSE_IGNORE_ORPHANS=1 # a observabilidade é opcional e fica em outro arquivo
docker compose exec -T db-lancamentos pg_restore --list < "$ARQUIVO" | grep 'TABLE DATA public lancamento ' > /dev/null ||
  { echo "FALHOU: o arquivo não é um backup de lançamentos" >&2; exit 1; }

echo "Copiando os dados atuais antes de substituir"
./scripts/backup.sh
docker compose stop lancamentos
# Uma transação: se algo falhar, os dados atuais continuam como estavam.
RESULTADO=0
docker compose exec -T db-lancamentos pg_restore -U lancamentos -d lancamentos \
  --clean --if-exists --single-transaction < "$ARQUIVO" || RESULTADO=$?
docker compose up -d --no-deps --wait lancamentos
[ "$RESULTADO" = 0 ] || { echo "FALHOU: nada foi substituído" >&2; exit 1; }
./scripts/reconstruir.sh
