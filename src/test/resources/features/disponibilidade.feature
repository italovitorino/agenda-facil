# language: pt
@RF05
Funcionalidade: Verificar disponibilidade de horários
  Como cliente do estabelecimento
  Quero consultar os horários livres de um dia
  Para escolher um horário que comporte o serviço desejado

  @sucesso @RN04
  Cenário: Horários disponíveis consideram a duração do serviço
    Dado que hoje é "08/03/2027" às "07:00"
    E que existe um agendamento ativo de "Corte e barba" para "10/03/2027" às "10:00"
    Quando o cliente consulta a disponibilidade de "Corte e barba" para "10/03/2027"
    Então os horários "09:00, 11:00" devem estar disponíveis
    Mas os horários "09:30, 10:00, 10:30" não devem estar disponíveis

  @RN03
  Cenário: Horários que já passaram não são oferecidos
    Dado que hoje é "10/03/2027" às "12:10"
    Quando o cliente consulta a disponibilidade de "Corte de cabelo" para "10/03/2027"
    Então o primeiro horário disponível deve ser "12:30"
