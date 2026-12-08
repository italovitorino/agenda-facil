# Desafio 2: Fault Injection

## Objetivo e mecanismo

O objetivo é avaliar se a API responde adequadamente quando uma dependência falha **no meio do processamento**, e se as regras de negócio e a consistência dos dados se mantêm.

**Mecanismo:** testes `@SpringBootTest` com a aplicação real (controllers, serviços, transações, Flyway) e **PostgreSQL real** (Testcontainers). Nos cenários de exceção (FI-1 a FI-3), o único componente alterado é o `AppointmentRepository`, envolvido por um **spy do Mockito** (`@MockitoSpyBean`). O spy delega tudo à implementação real, exceto o método escolhido como ponto de injeção, e é restaurado após cada teste.

- O código de produção **não tem nenhum gancho de teste**. A falha entra pela dependência, como aconteceria numa queda real.
- Para simular falhas **parciais** (a operação chega ao banco e só depois falha), o spy primeiro executa a chamada real e então lança a exceção. Isso é feito por [`RealCall`](../src/test/java/com/agendafacil/faultinjection/RealCall.java), porque `callRealMethod()` não se aplica a repositórios Spring Data, que são proxies JDK.
- Para simular **lentidão** (FI-4), nenhum código é substituído. Outra transação mantém um **lock exclusivo real** na tabela `appointments`, e a própria consulta SQL da aplicação fica bloqueada no PostgreSQL. Assim o teste exercita o mecanismo real de timeout e de cancelamento de consultas, exatamente na consulta que a aplicação executa em produção.

As verificações de cada cenário cobrem:

1. o status HTTP (`503`) e o corpo ProblemDetail;
2. a ausência de detalhes internos na resposta (sem a mensagem da exceção, sem "Exception", sem "SQL");
3. o estado do banco, consultado por fora da aplicação com `JdbcTemplate`;
4. a ausência de operações parciais;
5. a **recuperação**: removida a falha, a mesma operação volta a funcionar e não ficou nenhum recurso preso (lock ou horário fantasma).

Testes: [`faultinjection/`](../src/test/java/com/agendafacil/faultinjection/).

## Cenários

### FI-1: Falha do banco durante a validação de conflitos (RF02)

| Item | Descrição |
|---|---|
| Funcionalidade | RF02: realizar agendamento |
| Ponto de injeção | `AppointmentRepository.existsConfirmedOverlapping`, a verificação de conflito (RN04), **antes** de qualquer gravação |
| Falha | `DataAccessResourceFailureException` (conexão perdida) |
| Comportamento esperado | Abortar o agendamento: sem validação completa não há confirmação (RN07) |
| Resposta ao consumidor | `503`, `application/problem+json`, "Serviço temporariamente indisponível. Nenhuma alteração foi realizada; tente novamente em instantes." |
| Consistência | `saveAndFlush` **nunca** foi chamado; 0 linhas em `appointments` |
| Teste | `BookingFaultInjectionIT.failureWhileValidatingAbortsBookingBeforeAnyWrite` |

### FI-2: Falha após o INSERT e antes do commit (RF02)

| Item | Descrição |
|---|---|
| Funcionalidade | RF02: realizar agendamento |
| Ponto de injeção | `AppointmentRepository.saveAndFlush`: o **INSERT real é executado** na transação e, em seguida, a conexão "cai" |
| Falha | `CannotGetJdbcConnectionException` (SQLState `08001`) |
| Comportamento esperado | Rollback completo: o agendamento não pode existir pela metade, o horário continua livre e o lock do dia é liberado |
| Resposta ao consumidor | `503` genérico |
| Consistência | 0 linhas após a falha. Sem a falha, o **mesmo horário** é aceito (`201`): não ficou "vaga fantasma" nem lock preso. O novo agendamento recebe o **id 2**, o que prova que o INSERT da tentativa anterior chegou ao banco (consumiu o id 1 da sequência) e foi desfeito |
| Teste | `BookingFaultInjectionIT.failureAfterInsertIsRolledBackAndSlotRemainsBookable` |

### FI-3: Falha após o UPDATE do cancelamento (RF04)

| Item | Descrição |
|---|---|
| Funcionalidade | RF04: cancelar agendamento |
| Ponto de injeção | `AppointmentRepository.saveAndFlush` no cancelamento: o **UPDATE real** (`status = CANCELLED`) é enviado ao banco e então a operação falha |
| Falha | `DataAccessResourceFailureException` |
| Comportamento esperado | Nenhum cancelamento "pela metade". O agendamento continua ativo e o horário continua ocupado (a RN06 só vale para cancelamentos concluídos) |
| Resposta ao consumidor | `503` genérico |
| Consistência | No banco: `status = CONFIRMED`, `cancelled_at = NULL`. Uma nova reserva no mesmo horário recebe `409`. Repetir o cancelamento depois da falha funciona (`200 CANCELLED`) |
| Teste | `CancellationFaultInjectionIT.failureAfterStatusUpdateKeepsAppointmentActive` |

### FI-4: Banco bloqueado na consulta de disponibilidade (RF05)

| Item | Descrição |
|---|---|
| Funcionalidade | RF05: verificar disponibilidade |
| Ponto de injeção | `AppointmentRepository.findConfirmedIntervalsOverlapping`, a consulta dos horários ocupados. Outra transação executa `LOCK TABLE appointments IN ACCESS EXCLUSIVE MODE` (como faria uma migração ou uma manutenção pesada) e a consulta real da aplicação fica bloqueada no PostgreSQL |
| Falha | Espera indefinida pela dependência, acima do tempo-limite da operação (`agenda.availability-timeout-seconds = 2`). Uma válvula de segurança libera o lock após 10 s, para que uma eventual regressão faça o teste falhar em vez de travar |
| Comportamento esperado | Não deixar o cliente esperando o lock: o timeout transacional (`@Transactional(timeoutString = ...)`) propaga o prazo restante à consulta JPA, o driver cancela a consulta no PostgreSQL e a API responde rapidamente |
| Resposta ao consumidor | `503` genérico, recebido em **~2,1 s**. O teste exige entre 1,5 s e 3,5 s, ou seja, perto do tempo-limite e muito antes de o lock ser liberado |
| Consistência | Operação somente leitura, sem efeitos colaterais. O spy confirma que a espera aconteceu em `findConfirmedIntervalsOverlapping`, e o log mostra o cancelamento da própria consulta da aplicação (`select a1_0.start_at,a1_0.end_at from appointments ...`). Liberado o lock, a mesma consulta responde `200` (a conexão devolvida ao pool está saudável) |
| Teste | `AvailabilityFaultInjectionIT.blockedOccupiedSlotsQueryIsCutByTransactionTimeout` |

## Resultados observados (execução real)

| Cenário | Resultado | Observação |
|---|---|---|
| FI-1 | Passou | 503; nenhuma escrita tentada |
| FI-2 | Passou | 503; rollback confirmado; recuperação com id 2 |
| FI-3 | Passou | 503; agendamento permaneceu `CONFIRMED`; novo POST → 409; novo cancelamento → 200 |
| FI-4 | Passou | `[FI-4] tabela bloqueada por outra transação … resposta 503 recebida em 2056 ms`. No log: `QueryTimeoutException: JDBC exception executing SQL [ERROR: canceling statement due to user request] [select a1_0.start_at,a1_0.end_at from appointments ...]` |

Evidências em [`docs/evidencias/fault-injection/`](evidencias/fault-injection/): relatórios do Failsafe (`*.txt` e `TEST-*.xml`) e [`trechos-do-log.txt`](evidencias/fault-injection/trechos-do-log.txt), com a exceção injetada em cada cenário, registrada pelo `GlobalExceptionHandler`.

### O que a primeira execução revelou

Na primeira execução, FI-2 e FI-3 retornaram **500** em vez de 503. A causa não estava na aplicação, mas no próprio mecanismo de injeção: `invocation.callRealMethod()` falha em spies de repositórios Spring Data (`MockitoException: Cannot call abstract real method`), porque o spy é criado sobre a interface. O problema foi corrigido com [`RealCall`](../src/test/java/com/agendafacil/faultinjection/RealCall.java), que delega à implementação real. O episódio mostrou que a resposta 500 genérica também se comporta bem: não vazou detalhes e nada foi gravado.

### Revisão do FI-4

A primeira versão do FI-4 injetava a latência com um `SELECT pg_sleep(5)` executado pelo teste, na mesma transação, antes da consulta real. O timeout cancelava esse `pg_sleep`, e não a consulta da aplicação, que nem chegava a ser executada (o log mostrava `SQL [SELECT pg_sleep(5)]`). Além disso, a asserção aceitava qualquer resposta abaixo de 5 s.

A versão atual bloqueia a tabela e faz a **própria consulta da aplicação** esperar. Ela também exige a resposta entre 1,5 s e 3,5 s. Para verificar que o teste detecta a regressão, o timeout foi removido temporariamente de `AvailabilityService`. O FI-4 falhou como esperado (`Status expected:<503> but was:<200>`, com a resposta só depois de a válvula de segurança liberar o lock) e não ficou travado.

## Análise de consistência

- **Atomicidade.** Todas as escritas de um caso de uso (lock do dia, verificação, INSERT/UPDATE) acontecem numa única transação. Os cenários FI-2 e FI-3 mostram que uma falha após a escrita é desfeita por completo, sem efeito parcial visível.
- **RN07 sob falha.** O FI-1 mostra que uma validação que não pode ser concluída impede a confirmação. O sistema prefere recusar a confirmar às cegas.
- **Sem recursos presos.** Depois de cada falha, a mesma operação volta a funcionar: o advisory lock transacional e a conexão são liberados no rollback.
- **Contrato com o consumidor.** O status 503 indica falha temporária ("tente novamente"), diferente dos 4xx ("corrija a requisição"). A mensagem afirma que nada foi alterado, o que é verdadeiro e foi verificado no banco em cada cenário.

## Possíveis melhorias

1. **Retentativas com backoff** (por exemplo, Spring Retry ou Resilience4j) para falhas transitórias de conexão. Retentar só é seguro em operações idempotentes ou com chave de idempotência.
2. **Chave de idempotência no `POST /appointments`** (cabeçalho `Idempotency-Key`). Se a resposta se perder depois do commit, o cliente que retentar recebe o mesmo agendamento em vez de um 409.
3. **Cabeçalho `Retry-After`** nas respostas 503, para orientar o cliente sobre quando tentar de novo.
4. **Circuit breaker** em volta do acesso ao banco, para falhar rápido durante uma indisponibilidade prolongada e não acumular threads esperando conexões.
5. **Falhas de rede reais** com Toxiproxy (Testcontainers), que injeta latência e quedas de conexão na camada TCP e complementa a injeção no nível de componente feita aqui.
6. **Timeouts explícitos também na escrita.** Hoje só a disponibilidade tem timeout. O agendamento depende do `connection-timeout` do Hikari (3 s) e dos padrões do driver. Com a mesma tabela bloqueada do FI-4, um `POST /appointments` simplesmente espera o lock ser liberado.
