# Desafio 3: Testes de desempenho

## Endpoint selecionado

**`GET /appointments/availability?serviceId={id}&date={aaaa-mm-dd}`** (RF05: verificar disponibilidade)

Justificativa:

- É a operação **mais frequente** num sistema de agenda: o cliente consulta os horários livres antes de agendar, e normalmente mais de uma vez.
- O processamento é **representativo**: transação somente leitura, consulta ao serviço, consulta dos intervalos ocupados no dia (índice em `start_at`) e cálculo dos horários livres em memória.
- É **idempotente**: não altera o banco, então o estado é o mesmo do início ao fim de cada experimento e entre A e B. Testar o `POST /appointments` sob carga geraria conflitos crescentes (`409`) conforme a agenda enche, e a taxa de erros dependeria do volume já gravado, não da carga. A comparação entre A e B deixaria de ser justa.

## Scripts

| Arquivo | Função |
|---|---|
| [`perf/availability-test.js`](../perf/availability-test.js) | Script k6. O perfil é escolhido pela variável `EXPERIMENT` (`A`, `B` ou `WARMUP`). Exporta um resumo e o JSON completo do k6 |
| [`perf/seed-perf-data.sql`](../perf/seed-perf-data.sql) | Estado determinístico do banco: 2.920 agendamentos (8 por dia, 365 dias a partir de 04/01/2027) |
| [`perf/run-experiment.ps1`](../perf/run-experiment.ps1) / [`.sh`](../perf/run-experiment.sh) | Procedimento completo e reproduzível de um experimento |

## Configuração dos experimentos

| | Experimento A | Experimento B |
|---|---|---|
| Usuários virtuais simultâneos | 10 | 30 |
| Duração | 1 minuto | 1 minuto |
| Executor k6 | `constant-vus` | `constant-vus` |
| Endpoint | `GET /appointments/availability` | idem |
| Think time | nenhum | nenhum |

**Modelo de carga:** fechado e sem think time. Cada VU envia a próxima requisição assim que recebe a anterior, então a carga oferecida é limitada apenas pelo número de VUs e pela latência. Isso expõe o comportamento sob saturação: com o triplo de VUs, ou o servidor processa mais por segundo, ou a fila (e a latência) cresce.

**Escolha das requisições:** cada VU percorre uma sequência pseudoaleatória **determinística** de (serviço, data) dentro dos 365 dias semeados, derivada de `(__VU, __ITER)`. As execuções repetem a mesma sequência de consultas, sem `Math.random()`.

### Procedimento (idêntico para A e B)

1. `docker compose up -d --build db app` e `docker compose restart app`: aplicação com **JVM nova** a cada experimento;
2. espera a API responder;
3. restaura o banco com `seed-perf-data.sql` (`TRUNCATE` + 2.920 linhas + `ANALYZE`);
4. **aquecimento** descartado: 20 VUs por 60 s;
5. experimento (10 ou 30 VUs por 1 minuto). O resumo é gravado em `perf/results/experimento-<X>-<timestamp>-resumo.json` e o JSON completo do k6 em `...-k6-completo.json`.

### Ambiente de execução

Notebook Intel Core 5 120U (10 núcleos / 12 threads), 16 GB de RAM, Windows 11 com Docker Desktop (VM WSL2 com 12 CPUs e 7,6 GiB). Aplicação (JRE 25, sem limites de CPU), PostgreSQL 17 e k6 2.4.0 rodam como contêineres **na mesma máquina**. Pool de conexões Hikari com o padrão de 10 conexões.

## Métricas coletadas

| Métrica | Origem no k6 |
|---|---|
| Tempo médio de resposta | `http_req_duration` → `avg` |
| Percentil 95 (p95) | `http_req_duration` → `p(95)` |
| Requisições por segundo (RPS) | `http_reqs` → `rate` |
| Taxa de erros | `http_req_failed` → `rate` (respostas fora de 2xx/3xx ou falha de conexão) |

Também são registrados mediana, p90, p99, máximo e a taxa de *checks* aprovados (status 200 e corpo com a lista `slots`).

## Resultados

Cada experimento foi executado **3 vezes**, alternando A e B (A1, B1, A2, B2, A3, B3), sempre com o procedimento completo: JVM nova, seed, aquecimento de 60 s e medição. Alternar evita que uma variação lenta do ambiente (temperatura, outros processos) favoreça só um dos experimentos. Todas as execuções terminaram com **0 erros e 100% dos checks aprovados**.

### Experimento A: 10 VUs, 1 minuto

| Execução | Requisições | Tempo médio | Mediana | p90 | **p95** | p99 | Máximo | **RPS** | **Erros** |
|---|---|---|---|---|---|---|---|---|---|
| A1 | 255.942 | 2,17 ms | 2,02 ms | 2,91 ms | 3,38 ms | 5,22 ms | 70,79 ms | 4.265,85 | 0,00% |
| A2 | 291.826 | 1,90 ms | 1,84 ms | 2,48 ms | 2,76 ms | 3,69 ms | 18,35 ms | 4.863,95 | 0,00% |
| A3 | 270.116 | 2,05 ms | 1,98 ms | 2,69 ms | 3,00 ms | 4,06 ms | 18,97 ms | 4.502,06 | 0,00% |
| **Média** | 272.628 | **2,04 ms** | 1,95 ms | 2,69 ms | **3,05 ms** | 4,32 ms | — | **4.543,95** | **0,00%** |

### Experimento B: 30 VUs, 1 minuto

| Execução | Requisições | Tempo médio | Mediana | p90 | **p95** | p99 | Máximo | **RPS** | **Erros** |
|---|---|---|---|---|---|---|---|---|---|
| B1 | 351.220 | 4,92 ms | 4,15 ms | 8,81 ms | 10,67 ms | 15,52 ms | 114,06 ms | 5.853,67 | 0,00% |
| B2 | 340.411 | 5,07 ms | 4,35 ms | 9,12 ms | 10,92 ms | 15,23 ms | 36,93 ms | 5.673,55 | 0,00% |
| B3 | 329.601 | 5,24 ms | 4,48 ms | 9,48 ms | 11,34 ms | 15,68 ms | 43,29 ms | 5.493,33 | 0,00% |
| **Média** | 340.411 | **5,08 ms** | 4,33 ms | 9,14 ms | **10,98 ms** | 15,48 ms | — | **5.673,52** | **0,00%** |

Fontes: `perf/results/experimento-{A,B}-2026-12-08T17-3*` e `T17-4*` (`-resumo.json` e `-k6-completo.json`) e logs em [`docs/evidencias/desempenho/rodada-2-*.log`](evidencias/desempenho/).

### Comparação: 10 × 30 usuários

| Métrica (média das 3 execuções) | A (10 VUs) | B (30 VUs) | Variação B/A |
|---|---|---|---|
| Tempo médio de resposta | 2,04 ms | 5,08 ms | **× 2,49** |
| p95 | 3,05 ms | 10,98 ms | **× 3,60** |
| Requisições por segundo | 4.543,95 | 5.673,52 | **× 1,25 (+24,9%)** |
| Taxa de erros | 0,00% | 0,00% | — |

## Análise

1. **A vazão quase não acompanha a carga, e a aplicação está perto da saturação.** Triplicar os usuários aumentou o RPS só 25%. Num sistema com capacidade ociosa, o RPS cresceria quase na mesma proporção dos VUs (modelo fechado sem think time). O ganho pequeno mostra que, já com 10 VUs, a aplicação usava boa parte da capacidade disponível.

2. **O excesso de concorrência virou fila, e a latência cresceu.** Pela Lei de Little (concorrência = vazão × tempo de resposta): A dá 10 / 4.544 ≈ 2,2 ms e B dá 30 / 5.674 ≈ 5,3 ms, valores próximos dos tempos médios medidos (2,04 e 5,08 ms). A diferença de ~0,2 ms é o tempo do próprio cliente k6. Os números são coerentes entre si: quem não é atendido de imediato espera, e essa espera aparece no tempo de resposta.

3. **A cauda piora mais que a média.** O p95 cresceu × 3,6, contra × 2,5 da média, e o p90 foi de 2,7 para 9,1 ms. Sob contenção, parte das requisições espera bem mais que a típica (por CPU, por conexão do pool, por agendamento de threads). Mesmo assim, em termos absolutos, 95% das consultas terminaram em menos de 11,4 ms com 30 usuários.

4. **Não houve erros nem degradação abrupta.** Nenhuma das ~1,8 milhão de requisições medidas falhou. Os máximos isolados (até 114 ms) são raros e não aparecem no p99 (~15 ms); a causa provável é coleta de lixo da JVM ou escalonamento do sistema operacional.

5. **Onde está o gargalo.** Na execução diagnóstica com `docker stats` ([evidências](evidencias/desempenho/diagnostico/)), sob 30 VUs, o PostgreSQL usou ~450% de CPU, a aplicação ~390% e o k6 ~200%, somando **~1.040% dos 1.200%** disponíveis na VM do Docker. Com 10 VUs a soma ficou entre ~810% e ~890%. O gargalo dominante é a **CPU compartilhada** pelos três processos na mesma máquina, e o banco é o maior consumidor: cada consulta faz várias idas ao banco (início e fim de transação, busca do serviço e consulta dos intervalos). Um segundo fator é o **pool de 10 conexões** do Hikari: com 30 requisições simultâneas, até 20 aguardam conexão. Separar os dois efeitos exigiria experimentos adicionais (ver melhorias).

6. **Variabilidade.** Entre as 3 execuções, o RPS variou cerca de ±7% em A (4.266–4.864) e ±3% em B (5.493–5.854). A diferença entre A e B (+25% de RPS, × 3,6 no p95) é muito maior que essa variação, então a conclusão é robusta.

### Ajuste de metodologia: o primeiro aquecimento era curto

A primeira rodada usou 15 s de aquecimento com 5 VUs e obteve resultados bem piores: A com 3.342 RPS e 2,77 ms; B com 4.450 RPS e 6,47 ms ([`rodada-1-aquecimento-15s/`](../perf/results/rodada-1-aquecimento-15s/)). Uma execução diagnóstica logo em seguida, com a JVM já aquecida, chegou a ~4.970 RPS no perfil A. A conclusão foi que o compilador JIT ainda estava otimizando o código **durante** a medição, o que distorcia os números absolutos. Por isso o aquecimento passou a ser de 60 s com 20 VUs, igual para A e B, e cada experimento foi repetido 3 vezes. A rodada 1 é mantida como evidência ([logs](evidencias/desempenho/)), mas **os resultados oficiais são os da rodada 2**, apresentados acima.

### Limitações

- **k6, aplicação e banco na mesma máquina** competem pela CPU. O resultado mede o sistema completo nesse ambiente, não a capacidade isolada da API; em produção, cliente e banco estariam em outras máquinas.
- **Consultas sempre bem-sucedidas** (dias com agenda parcialmente ocupada): o experimento não cobre consultas inválidas nem a mistura com escritas.
- **Duração de 1 minuto**, conforme o enunciado: suficiente para comparar A e B, mas não revela efeitos de longo prazo (vazamento de memória, crescimento do banco).
- Execução em notebook com Docker Desktop: as frequências variam conforme temperatura e energia, o que explica parte da variação entre execuções.

## Possíveis melhorias

1. **Reduzir idas ao banco por consulta:** fazer cache do catálogo de serviços (que quase nunca muda) e juntar a busca do serviço com a dos intervalos. Isso alivia o PostgreSQL, que é o maior consumidor de CPU.
2. **Cache da disponibilidade por (dia, serviço)** com invalidação ao agendar ou cancelar. Para leituras repetidas, a resposta não precisaria ir ao banco.
3. **Ajustar o pool de conexões** (`spring.datasource.hikari.maximum-pool-size`) à concorrência esperada e repetir o experimento B, para medir quanto da fila vem do pool e quanto da CPU.
4. **Executar o k6 em outra máquina** (ou limitar CPU por contêiner com `cpus:` no Compose), para isolar a capacidade da API.
5. **Threads virtuais do Java 25** (`spring.threads.virtual.enabled=true`): reduzem o custo de manter muitas requisições aguardando I/O. O efeito deve ser medido, porque aqui o gargalo principal é CPU.
6. **Métricas internas** (Spring Boot Actuator + Micrometer: tempo de espera por conexão, uso do pool, GC), para correlacionar a latência observada pelo k6 com a causa dentro da aplicação.

## Como executar e interpretar

```powershell
.\perf\run-experiment.ps1 -Experiment A
.\perf\run-experiment.ps1 -Experiment B
```

Use `$env:APP_PORT='8081'` antes dos comandos se a porta 8080 estiver ocupada. Os experimentos deste documento foram executados assim.

Ao final, o k6 imprime um resumo como este:

```
===== Experimento A: 10 VUs por 1m =====
Requisições ............ 270116
Tempo médio ............ 2.05 ms
p90 / p95 / p99 ........ 2.69 / 3 / 4.06 ms
Requisições/s (RPS) .... 4502.06
Taxa de erros .......... 0.00 %
```

Como interpretar:

- **Tempo médio e p95:** o p95 representa a experiência dos 5% mais lentos e é mais sensível à contenção que a média. Compare a evolução de ambos entre A e B.
- **RPS:** se crescer menos que a proporção de VUs (×3), a aplicação está saturando. Se cair, há degradação.
- **Taxa de erros:** qualquer valor acima de 0 indica falhas sob carga (timeouts, 5xx, conexões recusadas). Investigue no log da aplicação (`docker compose logs app`).
- Compare só execuções feitas com o **mesmo procedimento** e no **mesmo ambiente**. Números absolutos variam de máquina para máquina.
