# language: pt
@RF03
Funcionalidade: Consultar agendamentos
  Como responsável pela agenda do estabelecimento
  Quero consultar os agendamentos cadastrados
  Para organizar os atendimentos de cada dia

  Contexto:
    Dado que hoje é "08/03/2027" às "07:00"

  @sucesso
  Cenário: Agendamentos de um dia listados em ordem de horário, com o status de cada um
    Dado que existe um agendamento ativo de "Corte e barba" para "10/03/2027" às "14:00"
    E que existe um agendamento cancelado de "Corte de cabelo" para "10/03/2027" às "09:00"
    E que existe um agendamento ativo de "Coloração" para "11/03/2027" às "10:00"
    Quando o responsável consulta os agendamentos de "10/03/2027"
    Então devem ser listados os agendamentos:
      | horário | serviço         | status    |
      | 09:00   | Corte de cabelo | CANCELLED |
      | 14:00   | Corte e barba   | CONFIRMED |
