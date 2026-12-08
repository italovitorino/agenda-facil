# AgendaFácil

API REST para agendamento simplificado de serviços, desenvolvida como **Trabalho Final de Teste de Software**. O foco não está na quantidade de funcionalidades, e sim em demonstrar três técnicas de teste sobre uma aplicação real:

1. **BDD**: cenários de comportamento em Gherkin (português), automatizados com Cucumber;
2. **Fault Injection**: falhas injetadas em dependências durante o processamento, verificando a resposta e a consistência dos dados;
3. **Testes de desempenho**: experimentos com k6 sob 10 e 30 usuários virtuais simultâneos.

O enunciado está em [`Trabalho_Final_Teste_de_Software.pdf`](Trabalho_Final_Teste_de_Software.pdf).

## Documentação

| Documento | Conteúdo |
|---|---|
| [Regras de negócio](docs/regras-de-negocio.md) | Funcionalidades escolhidas, regras adotadas (RN01–RN07) e complementares (RC01–RC03), decisões, concorrência |
| [BDD](docs/bdd.md) | Cenários, arquivos `.feature`, execução e evidências |
| [Fault Injection](docs/fault-injection.md) | Pontos de injeção, falhas simuladas, comportamento observado, consistência, melhorias |
| [Desempenho](docs/desempenho.md) | Endpoint, scripts k6, configuração, resultados reais, comparação 10 × 30 VUs, análise |
| [Evidências](docs/evidencias/) | Saídas reais das execuções: relatórios de teste, relatório Cucumber, resultados k6 |

## Funcionalidades

| Requisito | Endpoint |
|---|---|
| RF01: consultar serviços | `GET /services` |
| RF02: realizar agendamento | `POST /appointments` |
| RF03: consultar agendamentos | `GET /appointments?date={aaaa-mm-dd}&status={CONFIRMED\|CANCELLED}` (filtros opcionais) e `GET /appointments/{id}` |
| RF04: cancelar agendamento | `PATCH /appointments/{id}/cancel` |
| RF05: verificar disponibilidade | `GET /appointments/availability?serviceId={id}&date={aaaa-mm-dd}` |

Exemplo de agendamento (use uma data futura; o horário é local, no fuso do estabelecimento, sem indicação de fuso):

```http
POST /appointments
Content-Type: application/json

{ "serviceId": 2, "clientName": "Maria Silva", "clientContact": "(31) 99999-0000", "startAt": "2030-03-11T10:00:00" }
```

Erros são devolvidos no formato ProblemDetail (RFC 7807): `400` (dados inválidos), `404` (inexistente), `409` (horário ocupado ou já cancelado), `422` (regra de negócio), `503` (falha temporária de infraestrutura).

## Tecnologias

| Camada | Tecnologia |
|---|---|
| Linguagem | Java 25 (LTS) |
| Framework | Spring Boot 4.2 (Web MVC, Validation, Data JPA) |
| Banco de dados | PostgreSQL 17, com migrações Flyway |
| Documentação da API | springdoc-openapi (Swagger UI) |
| Build | Maven (via Maven Wrapper, sem instalação) |
| Testes | JUnit 5, Mockito, AssertJ, MockMvc, Testcontainers |
| BDD | Cucumber 8 (cucumber-spring + JUnit Platform) |
| Desempenho | k6 2.4 (imagem Docker `grafana/k6`) |
| Ambiente | Docker e Docker Compose |

Por que **Testcontainers**: a regra de conflito de horários é garantida no banco por uma *exclusion constraint* sobre `tsrange`, recurso específico do PostgreSQL. Um banco em memória (H2) não exercitaria esse comportamento, então todos os testes de integração, BDD e Fault Injection rodam contra o mesmo PostgreSQL usado em produção.

## Arquitetura

Monólito Spring Boot em camadas, com pacotes organizados por funcionalidade:

```
com.agendafacil
├── catalog/       RF01: entidade ServiceOffering, repositório, controller
├── appointment/   RF02–RF05: entidade Appointment, AppointmentService (regras),
│                  AvailabilityService, SlotCalculator (cálculo puro), controller, DTOs
└── shared/        tratamento de erros (ProblemDetail), exceções de domínio,
                   configurações (AgendaProperties, Clock, OpenAPI)
```

- **Controller** (HTTP + Bean Validation) → **Service** (regras de negócio + transação) → **Repository** (Spring Data JPA).
- Não há interfaces ou camadas "por formalidade". O catálogo, que é uma leitura simples, não tem camada de serviço.
- O "agora" vem de um `Clock` injetado, o que torna as regras de data testáveis.
- A concorrência é tratada em duas barreiras: um *advisory lock* por dia na transação de agendamento e uma *exclusion constraint* no banco (ver [regras de negócio](docs/regras-de-negocio.md#concorrência-rn04-sob-carga-simultânea)).

### Estrutura do repositório

```
├── src/main/java/com/agendafacil/      código da aplicação
├── src/main/resources/db/migration/    esquema e seed (Flyway)
├── src/test/java/com/agendafacil/
│   ├── appointment/                    testes unitários (*Test)
│   ├── integration/                    testes de integração (*IT)
│   ├── bdd/                            passos e runner Cucumber (RunCucumberIT)
│   ├── faultinjection/                 testes de Fault Injection (*FaultInjectionIT)
│   └── support/                        infraestrutura de teste compartilhada
├── src/test/resources/features/        cenários BDD (.feature)
├── perf/                               scripts k6, seed e execução dos experimentos
├── docs/                               documentação e evidências
├── Dockerfile, docker-compose.yml
```

## Estratégia de testes

| Categoria | Onde | Como roda | O que valida |
|---|---|---|---|
| **Unitário** (24) | `appointment/*Test` | JUnit + Mockito, sem Spring nem banco | Regras de negócio isoladas (RN01–RN07, RC01), cálculo de horários livres, sobreposição com valores-limite |
| **Integração** (35) | `integration/*IT` | Spring completo + PostgreSQL (Testcontainers) + MockMvc / HTTP real | Contrato HTTP e formato de erros, listagem com filtros, constraint do banco, **concorrência** de agendamentos e de cancelamentos (20 requisições simultâneas, 10 repetições cada) |
| **BDD** (17) | `features/*.feature` + `bdd/` | Cucumber + aplicação em porta real + PostgreSQL | Comportamento observável das funcionalidades (Dado/Quando/Então) |
| **Fault Injection** (4) | `faultinjection/*IT` | Spring completo + PostgreSQL; falhas injetadas por spy do Mockito no repositório e por lock real no banco | Resposta e consistência diante de falhas e lentidão |
| **Desempenho** | `perf/` | k6 contra a aplicação em Docker | Latência média, p95, RPS e taxa de erros com 10 e 30 VUs |

## Execução

### Pré-requisitos

- **Java 25** (JDK) no `PATH`. O Maven não precisa estar instalado: o projeto usa o Maven Wrapper (`mvnw`).
- **Docker** com Docker Compose, em execução. É necessário para os testes (Testcontainers), para subir a aplicação e para o k6.

### Iniciar a aplicação

```powershell
docker compose up -d --build
```

- API: <http://localhost:8080>
- **Swagger UI: <http://localhost:8080/swagger-ui.html>**
- Documento OpenAPI: <http://localhost:8080/v3/api-docs>

Se a porta 8080 ou 5432 estiver ocupada, escolha outra, por exemplo `$env:APP_PORT='8081'; $env:DB_PORT='5433'; docker compose up -d --build`.

Para parar: `docker compose down`. O banco não usa volume persistente, então os dados são descartados.

Alternativa sem Docker para a aplicação: com um PostgreSQL acessível, ajuste `DB_URL`, `DB_USER` e `DB_PASSWORD` e execute `.\mvnw.cmd spring-boot:run`.

### Executar os testes

```powershell
.\mvnw.cmd verify
```

Executa todas as categorias: unitários na fase `test` (Surefire); integração, BDD e Fault Injection na fase `verify` (Failsafe). O Testcontainers sobe o PostgreSQL sozinho.

Execuções seletivas:

```powershell
.\mvnw.cmd test                                           # somente unitários (rápido, sem Docker)
.\mvnw.cmd verify "-Dit.test=RunCucumberIT"               # somente BDD
.\mvnw.cmd verify "-Dit.test=*FaultInjectionIT"           # somente Fault Injection
.\mvnw.cmd verify "-Dit.test=Concurrent*IT"              # somente os testes de concorrência
```

No Linux ou macOS, use `./mvnw` no lugar de `.\mvnw.cmd`.

Relatórios gerados: `target/surefire-reports/`, `target/failsafe-reports/` e `target/cucumber-reports/cucumber.html`.

### Executar os experimentos de desempenho

```powershell
powershell -ExecutionPolicy Bypass -File .\perf\run-experiment.ps1 -Experiment A    # 10 VUs por 1 minuto
powershell -ExecutionPolicy Bypass -File .\perf\run-experiment.ps1 -Experiment B    # 30 VUs por 1 minuto
```

O `-ExecutionPolicy Bypass` vale só para essa execução. Ele é necessário porque o Windows PowerShell bloqueia scripts `.ps1` por padrão (política `Restricted`). Se a sua política já permite scripts locais, `.\perf\run-experiment.ps1 -Experiment A` também funciona.

```bash
./perf/run-experiment.sh A
./perf/run-experiment.sh B
```

Cada execução sobe banco e aplicação, reinicia a aplicação, restaura um estado determinístico do banco, aquece a JVM e executa o experimento. O banco recebe 365 dias de agendamentos a partir de **30 dias após a data atual**, e a mesma data é passada ao k6. Assim os dias consultados estão sempre no futuro, e a carga é a mesma qualquer que seja a data de execução. Os resultados são gravados em `perf/results/`. Detalhes e interpretação em [docs/desempenho.md](docs/desempenho.md).

## Resultados em resumo

- **Testes automatizados:** 24 unitários + 35 de integração + 17 cenários BDD + 4 de Fault Injection, todos passando ([log da execução](docs/evidencias/execucao-mvn-clean-verify.log)).
- **Achados de concorrência:**
  - O teste de agendamentos simultâneos revelou *deadlocks* no PostgreSQL: 19 de 20 clientes recebiam 503 em vez de 409, em 6 de 10 repetições. A correção foi um advisory lock por dia ([detalhes](docs/regras-de-negocio.md#concorrência-rn04-sob-carga-simultânea)).
  - O teste de cancelamentos simultâneos revelou que um mesmo agendamento podia ser "cancelado" por 10 de 20 clientes, violando a RN05. A correção foi bloquear a linha durante o cancelamento ([detalhes](docs/regras-de-negocio.md#concorrência-rn05-cancelamentos-simultâneos)).
- **Fault Injection:** nas 4 falhas injetadas (validação, gravação, cancelamento parcial, tabela bloqueada no banco), a API respondeu 503 sem vazar detalhes, sem efeitos parciais no banco e com recuperação ao remover a falha ([detalhes](docs/fault-injection.md)).
- **Desempenho** (`GET /appointments/availability`, rodada 3, média de 3 execuções de cada experimento, 0% de erros em todas):

  | | Tempo médio | p95 | RPS | Erros |
  |---|---|---|---|---|
  | A: 10 VUs, 1 min | 2,02 ms | 3,09 ms | 4.598,55 | 0,00% |
  | B: 30 VUs, 1 min | 5,24 ms | 11,39 ms | 5.534,95 | 0,00% |

  O triplo de usuários trouxe só +20% de vazão (+25% na rodada anterior) e × 3,7 no p95. A aplicação está perto da saturação da CPU compartilhada entre k6, API e PostgreSQL ([análise completa](docs/desempenho.md#análise)).

## Atendimento ao enunciado

| Exigência | Onde |
|---|---|
| API REST com persistência | `src/main`, PostgreSQL + Flyway |
| Funcionalidades e regras de negócio documentadas | [regras-de-negocio.md](docs/regras-de-negocio.md) |
| ≥ 3 cenários BDD (sucesso, falha, regra de negócio), Dado/Quando/Então | 17 execuções em 4 `.feature` ([bdd.md](docs/bdd.md)) |
| Evidências BDD | [evidencias/bdd](docs/evidencias/bdd/) |
| ≥ 2 cenários de Fault Injection, com análise de consistência e melhorias | 4 cenários ([fault-injection.md](docs/fault-injection.md)) |
| Experimentos A (10 VUs/1 min) e B (30 VUs/1 min) no mesmo endpoint | [desempenho.md](docs/desempenho.md), scripts em `perf/` |
| Tempo médio, p95, RPS, taxa de erros, comparação e melhorias | [desempenho.md](docs/desempenho.md#resultados) |
| Instruções de instalação, configuração e execução | [Execução](#execução) |
| Swagger | `/swagger-ui.html` |
