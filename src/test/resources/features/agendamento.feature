# language: pt
@RF02
Funcionalidade: Realizar agendamento
  Como cliente do estabelecimento
  Quero agendar um serviço em um horário livre
  Para garantir meu atendimento sem conflito com outros clientes

  Contexto:
    Dado que hoje é "08/03/2027" às "07:00"
    E que o catálogo possui os serviços:
      | serviço         | duração |
      | Corte de cabelo | 30      |
      | Corte e barba   | 60      |

  @sucesso @RN07
  Cenário: Agendamento confirmado com sucesso
    Dado que não há agendamentos para "10/03/2027"
    Quando o cliente "Maria Silva" solicita o serviço "Corte e barba" para "10/03/2027" às "10:00"
    Então o agendamento deve ser confirmado
    E o atendimento deve terminar às "11:00"
    E o agendamento deve estar registrado no sistema

  @falha @RN04
  Cenário: Impedir agendamento em horário ocupado, considerando a duração do serviço
    Dado que existe um agendamento ativo de "Corte e barba" para "10/03/2027" às "10:00"
    Quando o cliente "João Souza" solicita o serviço "Corte de cabelo" para "10/03/2027" às "10:30"
    Então a solicitação deve ser rejeitada com status 409
    E a resposta deve conter a mensagem "não está disponível"
    E deve existir apenas 1 agendamento ativo

  @RN04
  Esquema do Cenário: Limites de sobreposição com um atendimento das 10:00 às 11:00 (<situação>)
    Dado que existe um agendamento ativo de "Corte e barba" para "10/03/2027" às "10:00"
    Quando o cliente "João Souza" solicita o serviço "<serviço>" para "10/03/2027" às "<horário>"
    Então a resposta deve ter status <status>

    Exemplos:
      | serviço         | horário | status | situação                                  |
      | Corte de cabelo | 09:30   | 201    | termina exatamente quando o outro começa  |
      | Corte e barba   | 09:01   | 409    | invade 1 minuto do início                 |
      | Corte de cabelo | 10:59   | 409    | começa 1 minuto antes do fim              |
      | Corte de cabelo | 11:00   | 201    | começa exatamente quando o outro termina  |

  @falha
  Esquema do Cenário: Rejeitar solicitação que viola a regra <regra>
    Quando é solicitado o serviço "<serviço>" para o cliente "<nome>" com contato "<contato>" em "<data>" às "<horário>"
    Então a solicitação deve ser rejeitada com status <status>
    E a resposta deve conter a mensagem "<mensagem>"
    E nenhum agendamento deve ter sido registrado

    Exemplos:
      | regra | serviço         | nome     | contato         | data       | horário | status | mensagem                          |
      | RN01  | Corte de cabelo |          | (31) 99999-0000 | 10/03/2027 | 10:00   | 400    | nome do cliente é obrigatório     |
      | RN01  | Corte de cabelo | Ana Lima |                 | 10/03/2027 | 10:00   | 400    | contato do cliente é obrigatório  |
      | RN02  | Massagem        | Ana Lima | (31) 99999-0000 | 10/03/2027 | 10:00   | 422    | não está cadastrado               |
      | RN03  | Corte de cabelo | Ana Lima | (31) 99999-0000 | 05/03/2027 | 10:00   | 422    | data ou horário passado           |
      | RC01  | Corte e barba   | Ana Lima | (31) 99999-0000 | 10/03/2027 | 17:30   | 422    | horário de funcionamento          |
