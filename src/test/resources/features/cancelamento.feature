# language: pt
@RF04
Funcionalidade: Cancelar agendamento
  Como cliente do estabelecimento
  Quero cancelar um agendamento que não poderei comparecer
  Para liberar o horário para outras pessoas

  Contexto:
    Dado que hoje é "08/03/2027" às "07:00"

  @sucesso @RN05 @RN06
  Cenário: Cancelamento atualiza o status e libera o horário
    Dado que existe um agendamento ativo de "Corte e barba" para "10/03/2027" às "10:00"
    Quando o cliente solicita o cancelamento desse agendamento
    Então o agendamento deve constar como cancelado
    E uma nova solicitação de "Corte e barba" para "10/03/2027" às "10:00" deve ser confirmada

  @falha @RN05
  Cenário: Não é possível cancelar um agendamento já cancelado
    Dado que existe um agendamento cancelado de "Corte e barba" para "10/03/2027" às "10:00"
    Quando o cliente solicita o cancelamento desse agendamento
    Então a solicitação deve ser rejeitada com status 409
    E a resposta deve conter a mensagem "já está cancelado"

  @falha @RN05
  Cenário: Não é possível cancelar um agendamento inexistente
    Quando o cliente solicita o cancelamento do agendamento 9999
    Então a solicitação deve ser rejeitada com status 404
    E a resposta deve conter a mensagem "não encontrado"
