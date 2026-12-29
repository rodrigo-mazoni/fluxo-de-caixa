#!/usr/bin/env bash
# Copia o banco de lançamentos (a fonte da verdade) para um arquivo e confere se ele pode ser lido.
# O consolidado não entra: é refeito a partir dos lançamentos.
#
# Uso: scripts/backup.sh [pasta]      padrão: backups/ (fora do Git). Prefira uma pasta em outro disco.
set -euo pipefail
PASTA=${1:-"$(dirname "$0")/../backups"}
mkdir -p "$PASTA"; PASTA=$(cd "$PASTA" && pwd)
cd "$(dirname "$0")/.."
export COMPOSE_IGNORE_ORPHANS=1 # a observabilidade é opcional e fica em outro arquivo

ARQUIVO="$PASTA/lancamentos-$(date +%Y%m%d-%H%M%S).dump"
trap 'rm -f "$ARQUIVO.parcial"' EXIT # uma cópia interrompida não pode parecer um backup
docker compose exec -T db-lancamentos pg_dump -U lancamentos -Fc lancamentos > "$ARQUIVO.parcial"
docker compose exec -T db-lancamentos pg_restore --list < "$ARQUIVO.parcial" | grep 'TABLE DATA public lancamento ' > /dev/null ||
  { echo "FALHOU: o arquivo gerado não contém os lançamentos" >&2; exit 1; }
mv "$ARQUIVO.parcial" "$ARQUIVO"
echo "OK: $ARQUIVO ($(du -h "$ARQUIVO" | cut -f1))"
