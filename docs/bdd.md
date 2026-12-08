# Desafio 1: BDD (Behavior-Driven Development)

## Abordagem

- **Cucumber 8** sobre a **JUnit Platform** (`cucumber-junit-platform-engine` + `@Suite`), integrado ao Spring com `cucumber-spring`.
- Cenários escritos em **português** (`# language: pt`), com a estrutura **Dado / Quando / Então**.
- Os passos exercitam a **aplicação completa**: servidor HTTP em porta aleatória, PostgreSQL real em contêiner (Testcontainers) e as migrações Flyway. As requisições usam um cliente HTTP de verdade (`ApiClient`), como faria um consumidor externo.
- Os passos "Então" verificam o **comportamento observável**: status HTTP, tipo de conteúdo (`application/problem+json` nos erros), corpo da resposta e **efeitos na persistência** (consultas diretas ao banco com `JdbcTemplate`).
- O "agora" da aplicação é controlado pelo passo `Dado que hoje é "dd/MM/yyyy" às "HH:mm"`, que ajusta um `Clock` de teste. Isso torna os cenários determinísticos, inclusive os de data passada.
- Cada cenário começa com a tabela de agendamentos vazia (hook `@Before`).

## Arquivos

| Arquivo | Conteúdo |
|---|---|
| [`agendamento.feature`](../src/test/resources/features/agendamento.feature) | RF02: sucesso, conflito, limites de sobreposição, solicitações inválidas |
| [`cancelamento.feature`](../src/test/resources/features/cancelamento.feature) | RF04: cancelamento que libera o horário, já cancelado, inexistente |
| [`disponibilidade.feature`](../src/test/resources/features/disponibilidade.feature) | RF05: disponibilidade considerando a duração e o horário atual |
| [`consulta.feature`](../src/test/resources/features/consulta.feature) | RF03: listagem dos agendamentos de um dia, em ordem de horário, com o status de cada um |
| [`RunCucumberIT`](../src/test/java/com/agendafacil/bdd/RunCucumberIT.java) | Suíte JUnit que executa todos os `.feature` |
| [`CommonSteps`](../src/test/java/com/agendafacil/bdd/CommonSteps.java) | Passos reutilizados: relógio, estado inicial, status, mensagem, persistência |
| [`AgendamentoSteps`](../src/test/java/com/agendafacil/bdd/AgendamentoSteps.java), [`CancelamentoSteps`](../src/test/java/com/agendafacil/bdd/CancelamentoSteps.java), [`DisponibilidadeSteps`](../src/test/java/com/agendafacil/bdd/DisponibilidadeSteps.java), [`ConsultaSteps`](../src/test/java/com/agendafacil/bdd/ConsultaSteps.java) | Passos específicos de cada funcionalidade |

## Cenários

São 8 cenários e 2 esquemas de cenário (4 + 5 exemplos), que somam **17 execuções**.

| # | Cenário | Tipo | Regras | Verificações |
|---|---|---|---|---|
| 1 | Agendamento confirmado com sucesso | Sucesso | RF02, RN07 | Pré-condição: nenhum agendamento no dia escolhido (verificada no banco). 201, status `CONFIRMED`, fim = início + duração, recurso consultável via `Location`, 1 linha confirmada no banco |
| 2 | Impedir agendamento em horário ocupado, considerando a duração | Falha | RN04 | Existe 10:00–11:00 (60 min); um pedido às 10:30 de outro serviço é rejeitado com 409, mensagem "não está disponível", e continua existindo apenas 1 agendamento ativo |
| 3–6 | Esquema: limites de sobreposição com 10:00–11:00 | Regra de negócio | RN04 | Análise de valor-limite: 09:30 (+30 min, termina às 10:00) → 201; 09:01 (+60 min) → 409; 10:59 → 409; 11:00 → 201 |
| 7–11 | Esquema: rejeitar solicitação que viola uma regra | Falha | RN01, RN02, RN03, RC01 | Nome vazio → 400; contato vazio → 400; serviço "Massagem" (não cadastrado) → 422; 05/03/2027 (passado) → 422; 17:30 + 60 min (após as 18:00) → 422. Em **todos**, nenhum agendamento é gravado |
| 12 | Cancelamento atualiza o status e libera o horário | Sucesso | RN05, RN06 | 200 `CANCELLED`, `cancelled_at` gravado; uma nova solicitação para o mesmo horário é confirmada (o cancelado permanece no histórico) |
| 13 | Não é possível cancelar um agendamento já cancelado | Falha | RN05 | 409, mensagem "já está cancelado" |
| 14 | Não é possível cancelar um agendamento inexistente | Falha | RN05 | 404, mensagem "não encontrado" |
| 15 | Horários disponíveis consideram a duração do serviço | Sucesso | RF05, RN04 | Com 10:00–11:00 ocupado, para um serviço de 60 min: 09:00 e 11:00 disponíveis; 09:30, 10:00 e 10:30 indisponíveis |
| 16 | Horários que já passaram não são oferecidos | Regra de negócio | RF05, RN03 | Às 12:10, o primeiro horário oferecido no mesmo dia é 12:30 |
| 17 | Agendamentos de um dia listados em ordem de horário, com o status de cada um | Sucesso | RF03 | Com 09:00 (cancelado) e 14:00 (ativo) em 10/03 e outro agendamento em 11/03, a consulta de 10/03 lista exatamente 09:00 `CANCELLED` e 14:00 `CONFIRMED`, nessa ordem |

Os cenários usam *tags* (`@sucesso`, `@falha`, `@RN04` etc.) para facilitar a filtragem.

## Como executar

Pré-requisitos: Java 25 e Docker em execução (o Testcontainers sobe o PostgreSQL).

```powershell
.\mvnw.cmd verify "-Dit.test=RunCucumberIT"
```

Para executar só uma tag, por exemplo apenas os cenários de falha:

```powershell
.\mvnw.cmd verify "-Dit.test=RunCucumberIT" "-Dcucumber.filter.tags=@falha"
```

Relatórios gerados:

- `target/cucumber-reports/cucumber.html`: relatório navegável, com cada passo;
- `target/cucumber-reports/cucumber.json`;
- `target/failsafe-reports/com.agendafacil.bdd.RunCucumberIT.txt`.

## Evidências

Execução real, copiada para [`docs/evidencias/bdd/`](evidencias/bdd/):

- [`cucumber.html`](evidencias/bdd/cucumber.html): relatório do Cucumber (abrir no navegador);
- [`cucumber.json`](evidencias/bdd/cucumber.json);
- [`com.agendafacil.bdd.RunCucumberIT.txt`](evidencias/bdd/com.agendafacil.bdd.RunCucumberIT.txt): `Tests run: 17, Failures: 0, Errors: 0`.

O log completo da execução, com a saída `pretty` de cada passo, está em [`execucao-mvn-clean-verify.log`](evidencias/execucao-mvn-clean-verify.log).

## Decisões

- **Estado inicial preparado direto no banco** (por exemplo, "Dado que existe um agendamento ativo..."). O contexto de um cenário não deve depender do comportamento que outro cenário está testando. Já as ações ("Quando") e as verificações ("Então") passam sempre pela API.
- **Esquemas de cenário** para variações de uma mesma regra (limites de sobreposição e entradas inválidas). Isso evita cenários repetidos e deixa explícita a análise de valor-limite.
- O que é detalhe de contrato HTTP (cabeçalho `Location`, formato do JSON de erro, `400` para JSON malformado, documento OpenAPI) fica nos testes de integração (`AppointmentApiIT`), e não no BDD.
