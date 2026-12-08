#!/usr/bin/env bash
# Executa um experimento de desempenho do AgendaFácil com k6 (via Docker).
# Mesmo procedimento para A e B: reinicia a aplicação, restaura o banco (365 dias a partir
# de CURRENT_DATE + 30, sempre no futuro; a mesma data é passada ao k6), aquece a JVM
# (descartado) e executa o experimento.
#
# Uso: ./perf/run-experiment.sh A   |   ./perf/run-experiment.sh B
set -euo pipefail

EXPERIMENT="${1:-}"
if [[ "$EXPERIMENT" != "A" && "$EXPERIMENT" != "B" ]]; then
  echo "Uso: $0 A|B" >&2
  exit 1
fi

cd "$(dirname "$0")/.."
mkdir -p perf/results

echo "==> Subindo banco e aplicação"
docker compose up -d --build db app
docker compose restart app

echo "==> Aguardando a API"
for _ in $(seq 1 90); do
  if curl -fs -o /dev/null "http://localhost:${APP_PORT:-8080}/services"; then ready=1; break; fi
  sleep 2
done
[[ "${ready:-0}" == 1 ]] || { echo "A API não respondeu em 3 minutos." >&2; exit 1; }

echo "==> Restaurando o estado do banco"
# Primeiro dia semeado: 30 dias após a data do banco. A mesma data vai para o seed e para o k6.
START_DATE="$(docker compose exec -T db psql -U agendafacil -d agendafacil -tAc 'SELECT (CURRENT_DATE + 30)::text' | tr -d '[:space:]')"
[[ "$START_DATE" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || { echo "Não foi possível obter a data inicial do seed: '$START_DATE'" >&2; exit 1; }
docker compose exec -T db psql -v ON_ERROR_STOP=1 -v start_date="$START_DATE" -U agendafacil -d agendafacil < perf/seed-perf-data.sql

echo "==> Aquecimento (descartado)"
docker compose --profile perf run --rm -e EXPERIMENT=WARMUP -e START_DATE="$START_DATE" k6 run --quiet availability-test.js

echo "==> Experimento $EXPERIMENT"
docker compose --profile perf run --rm -e EXPERIMENT="$EXPERIMENT" -e START_DATE="$START_DATE" k6 run availability-test.js

echo "==> Resultados em perf/results/"
