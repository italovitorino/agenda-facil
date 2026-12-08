# Evidências de execução

Todos os arquivos desta pasta são **saídas reais** das execuções feitas durante o desenvolvimento, copiadas de `target/` e `perf/results/`. Nenhum resultado foi editado ou criado manualmente. Para regerá-los, siga as instruções do [README](../../README.md#execução).

| Pasta / arquivo | Origem | Conteúdo |
|---|---|---|
| [`execucao-mvn-clean-verify.log`](execucao-mvn-clean-verify.log) | `./mvnw -B clean verify` | Log completo da execução de todas as categorias de teste |
| [`unitarios/`](unitarios/) | `target/surefire-reports` | Resultado dos testes unitários |
| [`integracao/`](integracao/) | `target/failsafe-reports` | Resultado dos testes de integração, incluindo os testes de concorrência **antes e depois** das correções: deadlock no agendamento (`concorrencia-*`) e cancelamento duplo (`cancelamento-concorrente-*`) |
| [`bdd/`](bdd/) | `target/cucumber-reports`, `target/failsafe-reports` | Relatório HTML/JSON do Cucumber e resumo da suíte |
| [`fault-injection/`](fault-injection/) | `target/failsafe-reports`, log | Relatórios dos 4 cenários e trechos do log com as falhas injetadas |
| [`desempenho/`](desempenho/) | `perf/run-experiment.ps1`, `docker stats` | Logs das execuções k6 (`rodada-3-*` são os resultados oficiais; `rodada-1-*` e `rodada-2-*` são históricos) e diagnóstico de uso de CPU |

Os resultados brutos do k6 (resumo e JSON completo de cada execução) ficam em [`perf/results/`](../../perf/results/).
