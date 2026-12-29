#!/usr/bin/env bash
# Prova a escala e a tolerância a falhas: duas cópias do consolidado recebem a carga do requisito e uma
# delas é morta no meio. Passa se a perda e a latência ficarem dentro dos limites do carga.js.
# Precisa de cerca de 300 MB além do ambiente normal. Ao fim, volta para uma cópia.
#
# Uso: scripts/escala.sh        TAXA=100 DURACAO=1m scripts/escala.sh
set -euo pipefail
cd "$(dirname "$0")/.."
export COMPOSE_IGNORE_ORPHANS=1
ESCALA=(docker compose -f docker-compose.yml -f docker-compose.escala.yml)
copias() { "${ESCALA[@]}" ps -q consolidado; }

voltar() {
  echo "Voltando para uma cópia"
  docker compose up -d --wait --scale consolidado=1 --force-recreate --no-deps consolidado > /dev/null 2>&1
}
trap voltar EXIT

echo "1. Subindo duas cópias do consolidado"
"${ESCALA[@]}" up -d --wait
VITIMA=$(copias); VITIMA=${VITIMA%%$'\n'*} # sem "| head": ele fecha a leitura antes da hora e derruba o script

echo "2. Carga pela tela; uma cópia morre após 25 s"
( sleep 25; echo "   >>> matando uma cópia"; docker kill "$VITIMA" > /dev/null ) &
RESULTADO=0
"${ESCALA[@]}" --profile carga run --rm -T -e CONSOLIDADO=http://tela -e DURACAO="${DURACAO:-1m}" -e TAXA="${TAXA:-50}" carga || RESULTADO=$?
wait

echo "3. Atendimentos por cópia"
"${ESCALA[@]}" logs --no-log-prefix --since 10m tela | grep -oE 'copia=[0-9.:, -]+' | sort | uniq -c
[ "$RESULTADO" = 0 ] && echo "OK: a carga foi atendida mesmo com a perda de uma cópia"
exit "$RESULTADO"
