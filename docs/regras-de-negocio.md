# Regras de negócio

Este documento registra as regras adotadas no AgendaFácil, as regras complementares criadas pela equipe e as decisões tomadas onde o enunciado deixava margem de interpretação.

## Funcionalidades implementadas

| RF | Situação | Endpoint | Justificativa |
|---|---|---|---|
| RF01 Consultar serviços | Implementado | `GET /services` | O cliente precisa conhecer o serviço e a sua duração para agendar. Os serviços são cadastrados por migração (seed); não há CRUD, porque ele não contribui para os desafios. |
| RF02 Realizar agendamento | Implementado | `POST /appointments` | Núcleo do sistema: concentra validações, conflito de horários, concorrência e falhas de persistência. |
| RF03 Consultar agendamentos | Implementado | `GET /appointments?date=&status=` e `GET /appointments/{id}` | Listagem dos agendamentos cadastrados em ordem de horário, com filtros opcionais por dia (`date`) e por status (`CONFIRMED`/`CANCELLED`). Os cancelados aparecem, porque fazem parte do histórico. A consulta por id é usada pelo BDD e pelo Fault Injection para verificar os efeitos de agendar e cancelar. Não há paginação: o volume de um estabelecimento por dia é pequeno, e o filtro por dia limita a resposta. |
| RF04 Cancelar agendamento | Implementado | `PATCH /appointments/{id}/cancel` | Regras RN05/RN06; é um bom ponto de falha parcial com rollback. |
| RF05 Verificar disponibilidade | Implementado | `GET /appointments/availability?serviceId=&date=` | Leitura com cálculo e estado estável: é o endpoint dos testes de desempenho e o ponto de falha por lentidão. |

## Regras do enunciado adotadas

| Regra | Como foi implementada | Resposta quando violada |
|---|---|---|
| **RN01** Nome e contato do cliente são obrigatórios | Bean Validation (`@NotBlank`, `@Size(max = 100)`) em `CreateAppointmentRequest` | `400`, com a lista de campos inválidos em `errors` |
| **RN02** Somente serviços cadastrados podem ser agendados | `AppointmentService.book` busca o serviço; a FK `appointments.service_id` reforça a regra no banco | `422` |
| **RN03** Não é permitido agendar em data passada | O início precisa ser **estritamente posterior** a "agora", obtido de um `Clock` injetado (testável). Começar exatamente "agora" também é rejeitado | `422` |
| **RN04** Sem dois agendamentos ativos em horários conflitantes, considerando a duração | Intervalo semiaberto `[início, início + duração)`. Há conflito quando `novoInício < fimExistente` **e** `inícioExistente < novoFim`. Atendimentos encostados (um termina às 10:00, outro começa às 10:00) são permitidos | `409` |
| **RN05** Só se cancela agendamento existente e não cancelado | `Appointment.cancel()` rejeita quem já está `CANCELLED`; id inexistente gera `NotFoundException`. O cancelamento lê o agendamento com `SELECT ... FOR UPDATE`, então cancelamentos simultâneos do mesmo agendamento são serializados e só o primeiro é aceito (ver [concorrência](#concorrência-rn05-cancelamentos-simultâneos)) | `404` (inexistente) / `409` (já cancelado) |
| **RN06** O cancelamento libera o horário | Cancelamento lógico: `status = CANCELLED` e `cancelled_at` preenchido. Agendamentos cancelados ficam fora da checagem, da constraint do banco e da disponibilidade; o histórico é preservado | — |
| **RN07** Confirmação só após as validações | Não existe estado "pendente". O agendamento é gravado já como `CONFIRMED`, **depois** de todas as validações e na **mesma transação**. O `201` só é devolvido após o commit. Qualquer falha, de negócio ou técnica, aborta a transação e nada é gravado | — |

## Regras complementares (definidas pela equipe)

| Regra | Descrição | Motivação |
|---|---|---|
| **RC01** Horário de funcionamento | O atendimento precisa **começar e terminar** dentro do expediente do mesmo dia (padrão 08:00–18:00, configurável em `agenda.opening`/`agenda.closing`). Violação → `422` | Sem expediente, a "disponibilidade" (RF05) não tem limites e a agenda aceitaria horários absurdos (03:00). |
| **RC02** Grade de disponibilidade | A disponibilidade lista os inícios possíveis em uma grade de 30 minutos (`agenda.slot-step`) que comportam a duração completa do serviço. Horários já passados no dia não aparecem | Resposta finita e previsível. O agendamento em si **não** exige alinhamento à grade (decisão de simplicidade). |
| **RC03** Falhas de infraestrutura | Banco indisponível, timeout ou falha transitória → `503` com mensagem genérica ("nenhuma alteração foi realizada"), sem detalhes internos. Erro inesperado → `500` genérico. Todos ficam registrados no log | O consumidor precisa distinguir "tente novamente" (503) de "sua requisição está errada" (4xx), sem receber stack traces nem SQL. |

## Decisões e restrições

- **Agenda única.** O estabelecimento atende um cliente por vez (um profissional ou estação). Por isso o conflito vale **entre quaisquer serviços**: um "Corte de cabelo" às 10:30 conflita com um "Corte e barba" das 10:00–11:00. Várias agendas (vários profissionais) exigiriam uma entidade "profissional", fora do escopo.
- **Duração congelada.** `end_at` é gravado no momento do agendamento. Se a duração de um serviço mudar depois, as reservas existentes não são afetadas.
- **Fuso horário.** Todas as datas são `LocalDateTime` no fuso do estabelecimento (`America/Sao_Paulo`, configurável). O cliente envia `startAt` em ISO-8601 sem fuso, por exemplo `2030-03-11T10:00:00`. Valores com fuso (`Z` ou `-03:00`) são rejeitados com `400`. Antes, o sufixo `Z` era aceito e descartado silenciosamente, o que gravava o horário UTC como se fosse local (3 horas de deslocamento).
- **Sem autenticação, pagamento ou notificação**, conforme o enunciado.

## Concorrência (RN04 sob carga simultânea)

A regra de conflito tem duas barreiras:

1. **Lock por dia na aplicação.** `AppointmentService.book` obtém um *advisory lock* transacional do PostgreSQL (`pg_advisory_xact_lock(dia)`) antes de verificar conflitos. Reservas concorrentes para o **mesmo dia** são serializadas; dias diferentes seguem em paralelo. O lock é liberado no commit ou no rollback.
2. **Exclusion constraint no banco.** `EXCLUDE USING gist (tsrange(start_at, end_at) WITH &&) WHERE (status = 'CONFIRMED')`. Garante a regra mesmo para gravações que não passem pela aplicação. Uma eventual violação (SQLState `23P01`) é traduzida para `409`.

**Como chegamos a essa solução:** a primeira versão usava apenas a checagem em Java mais a exclusion constraint. O teste de integração `ConcurrentBookingIT` (20 requisições HTTP simultâneas para o mesmo horário, repetido 10 vezes) revelou o problema:

| Versão | Execuções com falha | Distribuição observada | Tempo total (10 repetições) |
|---|---|---|---|
| Sem lock (só a constraint) | **6 de 10** | `{201=1, 503=19}` | 84,99 s |
| Com advisory lock por dia | 0 de 10 | `{201=1, 409=19}` | 7,61 s |

Sem o lock, as inserções concorrentes ficavam esperando umas pelas outras na constraint, e o PostgreSQL abortava transações por **deadlock** (`SQLState 40P01`). Os dados continuavam corretos (1 linha), mas 19 clientes recebiam `503` (como se o sistema estivesse fora) em vez de `409` (horário ocupado), e cada rodada levava cerca de 11 s por causa da detecção de deadlock em cascata. Evidências: [`concorrencia-antes-da-correcao.txt`](evidencias/integracao/concorrencia-antes-da-correcao.txt) e [`concorrencia-depois-da-correcao.txt`](evidencias/integracao/concorrencia-depois-da-correcao.txt).

## Concorrência (RN05: cancelamentos simultâneos)

A primeira versão do cancelamento lia o agendamento, verificava o status em Java e gravava o `UPDATE`, sem bloqueio. No isolamento padrão do PostgreSQL (READ COMMITTED), transações simultâneas liam todas `CONFIRMED`, passavam pela verificação e gravavam o cancelamento. Assim, vários clientes recebiam `200` para a mesma operação, e o último sobrescrevia `cancelled_at`.

O teste `ConcurrentCancellationIT` envia 20 `PATCH /appointments/{id}/cancel` simultâneos para o mesmo agendamento, repetido 10 vezes, e espera exatamente um `200` e dezenove `409`:

| Versão | Execuções com falha | Distribuição observada |
|---|---|---|
| Sem lock (leitura simples) | **10 de 10** | `{200=10, 409=10}`. Os 10 aceitos correspondem ao tamanho do pool de conexões: todos os que conseguiam conexão ao mesmo tempo "cancelavam" |
| Com `SELECT ... FOR UPDATE` | 0 de 10 | `{200=1, 409=19}` |

A correção usa `AppointmentRepository.findByIdForUpdate` (`@Lock(PESSIMISTIC_WRITE)`). A linha fica bloqueada até o commit. Quem chega depois espera, relê o agendamento já `CANCELLED` e recebe `409`. Evidências: [`cancelamento-concorrente-antes-da-correcao.txt`](evidencias/integracao/cancelamento-concorrente-antes-da-correcao.txt) e [`cancelamento-concorrente-depois-da-correcao.txt`](evidencias/integracao/cancelamento-concorrente-depois-da-correcao.txt).

## Tabela de respostas HTTP

| Situação | Status |
|---|---|
| Agendamento criado | `201` + cabeçalho `Location` |
| Consulta, listagem ou cancelamento bem-sucedido | `200` |
| JSON malformado, data em formato inválido ou com fuso horário, campo obrigatório ausente, parâmetro ausente ou inválido | `400` |
| Agendamento inexistente | `404` |
| Horário ocupado; agendamento já cancelado | `409` |
| Serviço inexistente, data passada, fora do expediente | `422` |
| Erro inesperado | `500` |
| Banco indisponível, timeout ou falha transitória | `503` |

Todas as respostas de erro seguem o formato **ProblemDetail (RFC 7807)**, `application/problem+json`.
