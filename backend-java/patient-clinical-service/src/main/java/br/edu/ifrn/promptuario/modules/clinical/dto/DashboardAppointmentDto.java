package br.edu.ifrn.promptuario.modules.clinical.dto;

import br.edu.ifrn.promptuario.modules.clinical.model.AppointmentStatus;
import br.edu.ifrn.promptuario.modules.clinical.model.AppointmentType;

import java.time.Instant;

public record DashboardAppointmentDto(
        String id, Instant scheduledAt, AppointmentType appointmentType,
        String specialty, AppointmentStatus status) {
}
