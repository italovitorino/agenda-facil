<#
.SYNOPSIS
  Executa um experimento de desempenho do AgendaFácil com k6 (via Docker).

.DESCRIPTION
  Mesmo procedimento para A e B, garantindo condições equivalentes:
    1. sobe banco e aplicação (docker compose) e reinicia a aplicação (JVM nova);
    2. aguarda a API responder;
    3. restaura o banco para o estado determinístico (seed-perf-data.sql);
    4. aquece a JVM (20 VUs por 60 s, resultado descartado);
    5. executa o experimento e grava os resultados em perf/results/.

.EXAMPLE
  .\perf\run-experiment.ps1 -Experiment A
  .\perf\run-experiment.ps1 -Experiment B
#>
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('A', 'B')]
    [string]$Experiment
)

$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
# Porta da API no host (a mesma variável é usada pelo docker-compose.yml). Padrão: 8080.
$appPort = if ($env:APP_PORT) { $env:APP_PORT } else { '8080' }
New-Item -ItemType Directory -Force perf\results | Out-Null

function Invoke-Checked([scriptblock]$Command) {
    & $Command
    if ($LASTEXITCODE -ne 0) { throw "Falha ao executar: $Command" }
}

Write-Host "==> Subindo banco e aplicação"
Invoke-Checked { docker compose up -d --build db app }
Invoke-Checked { docker compose restart app }

Write-Host "==> Aguardando a API"
$deadline = (Get-Date).AddMinutes(3)
$ready = $false
while (-not $ready -and (Get-Date) -lt $deadline) {
    try {
        $ready = (Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 "http://localhost:$appPort/services").StatusCode -eq 200
    } catch {
        Start-Sleep -Seconds 2
    }
}
if (-not $ready) { throw 'A API não respondeu em 3 minutos.' }

Write-Host "==> Restaurando o estado do banco"
Get-Content -Raw perf\seed-perf-data.sql |
    docker compose exec -T db psql -v ON_ERROR_STOP=1 -U agendafacil -d agendafacil
if ($LASTEXITCODE -ne 0) { throw 'Falha ao aplicar o seed de desempenho.' }

Write-Host "==> Aquecimento (descartado)"
Invoke-Checked { docker compose --profile perf run --rm -e EXPERIMENT=WARMUP k6 run --quiet availability-test.js }

Write-Host "==> Experimento $Experiment"
Invoke-Checked { docker compose --profile perf run --rm -e EXPERIMENT=$Experiment k6 run availability-test.js }

Write-Host "==> Resultados em perf\results\"
