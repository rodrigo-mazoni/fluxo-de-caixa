#!/usr/bin/env bash
# Conciliação independente: compara os totais por comerciante e dia nos dois bancos.
# Um evento em trânsito parece divergência por alguns segundos; por isso só é
# reportado o que persiste, sem mudar, em duas leituras separadas por ESPERA.
#
# Uso:  URL_LANCAMENTOS=postgresql://... URL_CONSOLIDADO=postgresql://... scripts/conciliar.sh
# Saída: 0 = confere; 1 = divergência; 2 = falha na leitura.
set -euo pipefail
: "${URL_LANCAMENTOS:?defina URL_LANCAMENTOS}" "${URL_CONSOLIDADO:?defina URL_CONSOLIDADO}"
ESPERA=${ESPERA:-30}
DIAS=${DIAS:-400}
export LC_ALL=C
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT

ler() { psql -X -v ON_ERROR_STOP=1 -At -F ' ' "$1" -c "$2" | sort > "$3" || { echo "Falha ao ler o banco" >&2; exit 2; }; }

comparar() { # arquivo de saída
  ler "$URL_LANCAMENTOS" "SELECT comerciante_id, data,
        coalesce(sum(valor) FILTER (WHERE tipo = 'CREDITO'), 0)::numeric(19,2),
        coalesce(sum(valor) FILTER (WHERE tipo = 'DEBITO'), 0)::numeric(19,2), count(*)
      FROM lancamento WHERE data >= current_date - $DIAS GROUP BY 1, 2" "$TMP/lancamentos"
  ler "$URL_CONSOLIDADO" "SELECT comerciante_id, data, total_creditos, total_debitos, quantidade
      FROM saldo_diario WHERE data >= current_date - $DIAS" "$TMP/consolidado"
  { comm -23 "$TMP/lancamentos" "$TMP/consolidado" | sed 's/^/lancamentos /'
    comm -13 "$TMP/lancamentos" "$TMP/consolidado" | sed 's/^/consolidado /'; } | sort > "$1"
}

comparar "$TMP/d1"
if [ -s "$TMP/d1" ]; then
  sleep "$ESPERA"
  comparar "$TMP/d2"
  comm -12 "$TMP/d1" "$TMP/d2" > "$TMP/persistentes"
  if [ -s "$TMP/persistentes" ]; then
    echo "DIVERGÊNCIA (origem comerciante data créditos débitos quantidade):" >&2
    cat "$TMP/persistentes" >&2
    exit 1
  fi
fi
echo "OK: $(wc -l < "$TMP/lancamentos") totais diários conferem"
