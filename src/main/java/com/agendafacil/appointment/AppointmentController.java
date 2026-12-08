package com.agendafacil.appointment;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import com.agendafacil.appointment.dto.AppointmentResponse;
import com.agendafacil.appointment.dto.AvailabilityResponse;
import com.agendafacil.appointment.dto.CreateAppointmentRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/appointments")
@Tag(name = "Agendamentos", description = "RF02 a RF05 - agendar, consultar, cancelar e verificar disponibilidade")
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final AvailabilityService availabilityService;

    public AppointmentController(AppointmentService appointmentService, AvailabilityService availabilityService) {
        this.appointmentService = appointmentService;
        this.availabilityService = availabilityService;
    }

    @PostMapping
    @Operation(summary = "RF02 - Realiza um agendamento")
    @ApiResponse(responseCode = "201", description = "Agendamento confirmado")
    @ApiResponse(responseCode = "400", description = "Dados obrigatórios ausentes ou inválidos (RN01)")
    @ApiResponse(responseCode = "409", description = "Horário conflita com outro agendamento ativo (RN04)")
    @ApiResponse(responseCode = "422", description = "Serviço inexistente (RN02), data passada (RN03) ou fora do expediente (RC01)")
    @ApiResponse(responseCode = "503", description = "Falha temporária de infraestrutura; nada foi gravado")
    public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody CreateAppointmentRequest request) {
        Appointment appointment = appointmentService.book(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(appointment.getId()).toUri();
        return ResponseEntity.created(location).body(AppointmentResponse.from(appointment));
    }

    @GetMapping
    @Operation(summary = "RF03 - Lista os agendamentos cadastrados, em ordem de horário")
    @ApiResponse(responseCode = "200", description = "Agendamentos encontrados (podem ser zero)")
    @ApiResponse(responseCode = "400", description = "Data ou status em formato inválido")
    public List<AppointmentResponse> list(
            @Parameter(description = "Somente os agendamentos que começam nesse dia", example = "2030-03-11")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Somente os agendamentos com esse status")
            @RequestParam(required = false) AppointmentStatus status) {
        return appointmentService.list(date, status).stream().map(AppointmentResponse::from).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "RF03 - Consulta um agendamento pelo identificador")
    @ApiResponse(responseCode = "200", description = "Agendamento encontrado")
    @ApiResponse(responseCode = "404", description = "Agendamento inexistente")
    public AppointmentResponse findById(@PathVariable Long id) {
        return AppointmentResponse.from(appointmentService.findById(id));
    }

    @PatchMapping("/{id}/cancel")
    @Operation(summary = "RF04 - Cancela um agendamento ativo e libera o horário")
    @ApiResponse(responseCode = "200", description = "Agendamento cancelado")
    @ApiResponse(responseCode = "404", description = "Agendamento inexistente (RN05)")
    @ApiResponse(responseCode = "409", description = "Agendamento já cancelado (RN05)")
    @ApiResponse(responseCode = "503", description = "Falha temporária de infraestrutura; nada foi alterado")
    public AppointmentResponse cancel(@PathVariable Long id) {
        return AppointmentResponse.from(appointmentService.cancel(id));
    }

    @GetMapping("/availability")
    @Operation(summary = "RF05 - Lista os horários livres de um dia para um serviço")
    @ApiResponse(responseCode = "200", description = "Horários livres (podem ser zero)")
    @ApiResponse(responseCode = "422", description = "Serviço inexistente (RN02)")
    @ApiResponse(responseCode = "503", description = "Falha ou lentidão na consulta ao banco")
    public AvailabilityResponse availability(
            @Parameter(example = "2") @RequestParam Long serviceId,
            @Parameter(example = "2027-03-10") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return availabilityService.findAvailableSlots(serviceId, date);
    }
}
