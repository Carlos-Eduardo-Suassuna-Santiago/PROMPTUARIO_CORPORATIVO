package br.edu.ifrn.promptuario.modules.clinical.dto;

import br.edu.ifrn.promptuario.modules.clinical.model.AppointmentStatus;
import br.edu.ifrn.promptuario.modules.clinical.model.AppointmentType;
import br.edu.ifrn.promptuario.modules.clinical.model.SpecialtyNames;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record DashboardSummaryDto(
        long consultationsToday,
        long newPatientsThisMonth,
        long cancellationsToday,
        long medicalRecordsTotal,
        Double consultationsGrowth,
        Double newPatientsGrowth,
        List<DailyConsultations> weeklyConsultations,
        List<SpecialtyCount> specialties,
        List<UpcomingAppointment> upcomingAppointments,
        Instant asOf,
        String timeZone) {

    public record DailyConsultations(LocalDate date, long consultations) {}

    public record SpecialtyCount(String name, long value) {}

    public record UpcomingAppointment(
            String id, Instant scheduledAt, AppointmentType appointmentType, String specialty,
            AppointmentStatus status, String patientName, String doctorId) {
        public UpcomingAppointment {
            specialty = SpecialtyNames.displayName(specialty);
        }
    }

    public record PatientAppointments(String timeZone, List<DashboardAppointmentDto> items) {}
}
