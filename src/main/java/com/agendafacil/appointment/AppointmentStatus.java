package com.agendafacil.appointment;

/**
 * Não existe estado intermediário ("pendente"): o agendamento só é gravado como CONFIRMED
 * depois de passar por todas as validações (RN07). Apenas os CONFIRMED ocupam a agenda (RN04/RN06).
 */
public enum AppointmentStatus {
    CONFIRMED,
    CANCELLED
}
