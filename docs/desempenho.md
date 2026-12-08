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
| [`perf/availability-test.js`](../perf/availability-test.js) | Script k6. O perfil é escolhido pela variável `EXPERIMENT` (`A`, `B` ou `WARMUP`). O primeiro dia semeado chega pela variável `START_DATE`. Exporta um resumo e o JSON completo do k6 |
| [`perf/seed-perf-data.sql`](../perf/seed-perf-data.sql) | Estado determinístico do banco: 2.920 agendamentos (8 por dia, 365 dias a partir de `start_date` = data atual + 30) |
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

**Datas relativas à execução:** a aplicação usa o relógio real, e dias passados não têm horários livres: a resposta seria `200` com a lista vazia, com bem menos processamento. Por isso o primeiro dia semeado é sempre **30 dias após a data atual do banco**. Os scripts calculam essa data uma vez e passam a mesma data ao seed (`-v start_date=...`) e ao k6 (`START_DATE`). Assim, todos os dias consultados estão no futuro, e a carga é a mesma qualquer que seja a data de execução. Até a rodada 2, o seed usava datas fixas (a partir de 04/01/2027). As medições da rodada 2 eram válidas, porque todos os dias ainda estavam no futuro, mas uma reexecução a partir de janeiro de 2027 mediria uma carga menor, sem nenhum erro visível.

### Procedimento (idêntico para A e B)

1. `docker compose up -d --build db app` e `docker compose restart app`: aplicação com **JVM nova** a cada experimento;
2. espera a API responder;
3. restaura o banco com `seed-perf-data.sql` (`TRUNCATE` + 2.920 linhas a partir da data atual + 30 dias + `ANALYZE`);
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

Os resultados oficiais são os da **rodada 3**, executada em 08/12/2026 com os scripts atuais (datas relativas). Os dias consultados foram de 07/01/2027 a 06/01/2028. Na linha "Média", cada coluna é a média aritmética das 3 execuções. Para p90, p95 e p99, isso é a média dos percentis de cada execução, e não o percentil calculado sobre todas as requisições juntas.

### Experimento A: 10 VUs, 1 minuto

| Execução | Requisições | Tempo médio | Mediana | p90 | **p95** | p99 | Máximo | **RPS** | **Erros** |
|---|---|---|---|---|---|---|---|---|---|
| A1 | 286.644 | 1,94 ms | 1,81 ms | 2,62 ms | 3,02 ms | 4,41 ms | 33,87 ms | 4.777,51 | 0,00% |
| A2 | 286.330 | 1,94 ms | 1,85 ms | 2,56 ms | 2,88 ms | 4,00 ms | 26,98 ms | 4.772,37 | 0,00% |
| A3 | 254.739 | 2,18 ms | 2,07 ms | 2,96 ms | 3,38 ms | 4,66 ms | 46,90 ms | 4.245,76 | 0,00% |
| **Média** | 275.904 | **2,02 ms** | 1,91 ms | 2,71 ms | **3,09 ms** | 4,36 ms | — | **4.598,55** | **0,00%** |

### Experimento B: 30 VUs, 1 minuto

| Execução | Requisições | Tempo médio | Mediana | p90 | **p95** | p99 | Máximo | **RPS** | **Erros** |
|---|---|---|---|---|---|---|---|---|---|
| B1 | 372.507 | 4,64 ms | 3,97 ms | 8,34 ms | 9,98 ms | 13,83 ms | 46,13 ms | 6.208,19 | 0,00% |
| B2 | 307.331 | 5,63 ms | 4,78 ms | 10,04 ms | 12,21 ms | 17,60 ms | 90,55 ms | 5.122,06 | 0,00% |
| B3 | 316.486 | 5,46 ms | 4,58 ms | 9,84 ms | 11,97 ms | 17,57 ms | 108,59 ms | 5.274,60 | 0,00% |
| **Média** | 332.108 | **5,24 ms** | 4,44 ms | 9,41 ms | **11,39 ms** | 16,33 ms | — | **5.534,95** | **0,00%** |

Fontes: `perf/results/experimento-{A,B}-2026-12-08T18-*` (`-resumo.json` e `-k6-completo.json`) e logs em [`docs/evidencias/desempenho/rodada-3-*.log`](evidencias/desempenho/).

### Comparação: 10 × 30 usuários

| Métrica (média das 3 execuções) | A (10 VUs) | B (30 VUs) | Variação B/A |
|---|---|---|---|
| Tempo médio de resposta | 2,02 ms | 5,24 ms | **× 2,6** |
| p95 | 3,09 ms | 11,39 ms | **× 3,7** |
| Requisições por segundo | 4.598,55 | 5.534,95 | **× 1,20 (+20,4%)** |
| Taxa de erros | 0,00% | 0,00% | — |

### Comparação com a rodada anterior

A rodada 2 seguiu o mesmo procedimento, no mesmo ambiente e no mesmo dia, mas com o seed de datas fixas ([`rodada-2-datas-fixas/`](../perf/results/rodada-2-datas-fixas/), logs [`rodada-2-*.log`](evidencias/desempenho/)). Entre as duas rodadas, a aplicação recebeu correções que não tocam o endpoint medido: a listagem do RF03, o lock no cancelamento e a rejeição de datas com fuso. Nas duas rodadas todos os dias consultados estavam no futuro, então a carga foi equivalente:

| Métrica (média das 3 execuções) | Rodada 2 | Rodada 3 |
|---|---|---|
| A: tempo médio / p95 / RPS | 2,04 ms / 3,05 ms / 4.543,95 | 2,02 ms / 3,09 ms / 4.598,55 |
| B: tempo médio / p95 / RPS | 5,08 ms / 10,98 ms / 5.673,52 | 5,24 ms / 11,39 ms / 5.534,95 |
| Ganho de RPS de A para B | +24,9% | +20,4% |
| p95 de B / p95 de A | × 3,6 | × 3,7 |

As médias das duas rodadas diferem menos de 4%. O procedimento é reproduzível nesse ambiente, e a troca para datas relativas não alterou a carga medida.

## Análise

1. **A vazão quase não acompanha a carga, e a aplicação está perto da saturação.** Triplicar os usuários aumentou o RPS só 20% (25% na rodada 2). Num sistema com capacidade ociosa, o RPS cresceria quase na mesma proporção dos VUs (modelo fechado sem think time). O ganho pequeno mostra que, já com 10 VUs, a aplicação usava boa parte da capacidade disponível.

2. **O excesso de concorrência virou fila, e a latência cresceu.** Pela Lei de Little (concorrência = vazão × tempo de resposta): A dá 10 / 4.599 ≈ 2,2 ms e B dá 30 / 5.535 ≈ 5,4 ms, valores próximos dos tempos médios medidos (2,02 e 5,24 ms). A diferença de ~0,2 ms é o tempo do próprio cliente k6. Os números são coerentes entre si: quem não é atendido de imediato espera, e essa espera aparece no tempo de resposta.

3. **A cauda piora mais que a média.** O p95 cresceu × 3,7, contra × 2,6 da média, e o p90 foi de 2,7 para 9,4 ms. Sob contenção, parte das requisições espera bem mais que a típica (por CPU, por conexão do pool, por agendamento de threads). Mesmo assim, em termos absolutos, 95% das consultas terminaram em menos de 12,3 ms com 30 usuários, em todas as execuções.

4. **Não houve erros nem degradação abrupta.** Nenhuma das 1.824.037 requisições medidas falhou. Os máximos isolados (até 108,6 ms) são raros e não aparecem no p99 (~16 ms). A causa provável é coleta de lixo da JVM ou escalonamento do sistema operacional.

5. **Onde está o gargalo.** Na execução diagnóstica com `docker stats`, feita entre as rodadas 1 e 2 com a JVM já aquecida ([evidências](evidencias/desempenho/diagnostico/)), sob 30 VUs, o PostgreSQL usou ~450% de CPU, a aplicação ~390% e o k6 ~200%, somando **~1.040% dos 1.200%** disponíveis na VM do Docker. Com 10 VUs a soma ficou entre ~810% e ~890%. O gargalo dominante é a **CPU compartilhada** pelos três processos na mesma máquina, e o banco é o maior consumidor: cada consulta faz várias idas ao banco (início e fim de transação, busca do serviço e consulta dos intervalos). Um segundo fator é o **pool de 10 conexões** do Hikari: com 30 requisições simultâneas, até 20 aguardam conexão. Separar os dois efeitos exigiria experimentos adicionais (ver melhorias).

6. **Variabilidade.** Na rodada 3, o RPS variou entre 4.246 e 4.778 em A (até 8% da média) e entre 5.122 e 6.208 em B (até 12%). A amplitude de B (~1.100 RPS) é da mesma ordem da diferença entre as médias de A e B (~940 RPS). Por isso o percentual exato de ganho de vazão não é preciso: foi +20% nesta rodada e +25% na anterior. O que é robusto aparece em **todas** as execuções:
   - toda execução de B teve mais vazão que qualquer execução de A (mínimo de B 5.122 > máximo de A 4.778), mas muito longe de × 3;
   - o p95 de B (9,98 a 12,21 ms) foi cerca de 3 vezes o de A (2,88 a 3,38 ms).

### Ajuste de metodologia: o primeiro aquecimento era curto

A primeira rodada usou 15 s de aquecimento com 5 VUs e obteve resultados bem piores: A com 3.342 RPS e 2,77 ms; B com 4.450 RPS e 6,47 ms ([`rodada-1-aquecimento-15s/`](../perf/results/rodada-1-aquecimento-15s/)). Uma execução diagnóstica logo em seguida, com a JVM já aquecida, chegou a ~4.970 RPS no perfil A. A conclusão foi que o compilador JIT ainda estava otimizando o código **durante** a medição, o que distorcia os números absolutos. Por isso o aquecimento passou a ser de 60 s com 20 VUs, igual para A e B, e cada experimento foi repetido 3 vezes. A rodada 1 é mantida como evidência ([logs](evidencias/desempenho/)).

### Ajuste de metodologia: datas relativas à execução

A rodada 2 usava um seed com datas fixas (365 dias a partir de 04/01/2027), e o k6 consultava as mesmas datas fixas. Como a aplicação usa o relógio real, uma reexecução a partir de 04/01/2027 consultaria dias já passados. Esses dias recebem `200` com a lista de horários vazia, com menos processamento, e a carga mudaria sem nenhum erro aparecer. O seed e o k6 passaram a usar o mesmo primeiro dia, calculado na execução como data atual + 30 (ver [Datas relativas à execução](#configuração-dos-experimentos)). A rodada 2 é mantida como evidência ([`rodada-2-datas-fixas/`](../perf/results/rodada-2-datas-fixas/)). **Os resultados oficiais são os da rodada 3**, apresentados acima.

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
powershell -ExecutionPolicy Bypass -File .\perf\run-experiment.ps1 -Experiment A
powershell -ExecutionPolicy Bypass -File .\perf\run-experiment.ps1 -Experiment B
```

O `-ExecutionPolicy Bypass` vale só para essa execução. Ele é necessário quando a política de execução do Windows PowerShell bloqueia scripts, o que é o padrão (`Restricted`) em Windows cliente. A rodada 3 foi executada exatamente com esses comandos. No Linux ou macOS, use `./perf/run-experiment.sh A` e `./perf/run-experiment.sh B`.

Use `$env:APP_PORT='8081'` antes dos comandos se a porta 8080 estiver ocupada.

Ao final, o k6 imprime um resumo como este:

```
===== Experimento A: 10 VUs por 1m =====
Dias consultados ....... 365 a partir de 2027-01-07
Requisições ............ 286644
Tempo médio ............ 1.94 ms
Mediana ................ 1.81 ms
p90 / p95 / p99 ........ 2.62 / 3.02 / 4.41 ms
Máximo ................. 33.87 ms
Requisições/s (RPS) .... 4777.51
Taxa de erros .......... 0.00 %
Checks aprovados ....... 100.00 %
```

Como interpretar:

- **Tempo médio e p95:** o p95 representa a experiência dos 5% mais lentos e é mais sensível à contenção que a média. Compare a evolução de ambos entre A e B.
- **RPS:** se crescer menos que a proporção de VUs (×3), a aplicação está saturando. Se cair, há degradação.
- **Taxa de erros:** qualquer valor acima de 0 indica falhas sob carga (timeouts, 5xx, conexões recusadas). Investigue no log da aplicação (`docker compose logs app`).
- Compare só execuções feitas com o **mesmo procedimento** e no **mesmo ambiente**. Números absolutos variam de máquina para máquina.
