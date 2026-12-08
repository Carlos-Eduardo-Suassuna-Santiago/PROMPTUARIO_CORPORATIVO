package br.edu.ifrn.promptuario.modules.clinical.service;

import br.edu.ifrn.promptuario.modules.clinical.dto.DashboardSummaryDto.SpecialtyCount;
import br.edu.ifrn.promptuario.modules.clinical.model.AppointmentStatus;
import br.edu.ifrn.promptuario.modules.clinical.repository.AppointmentRepository;
import br.edu.ifrn.promptuario.modules.clinical.repository.AppointmentRepository.DailyCount;
import br.edu.ifrn.promptuario.modules.clinical.repository.MedicalRecordRepository;
import br.edu.ifrn.promptuario.modules.patient.repository.PatientRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DashboardServiceTest {
    @Test
    void observesLocalMidnightAndComparesWithAnEquivalentPreviousPeriod() {
        var appointments = mock(AppointmentRepository.class);
        var patients = mock(PatientRepository.class);
        var records = mock(MedicalRecordRepository.class);
        var dashboard = new DashboardService(appointments, patients, records, "America/Fortaleza");
        // UTC already shows April, but it is still Monday, March 31 in Fortaleza.
        Instant now = Instant.parse("2025-04-01T01:00:00Z");
        Instant marchStart = Instant.parse("2025-03-01T03:00:00Z");
        var counts = List.of(day("2025-03-30", 4), day("2025-03-31", 6), day("2025-04-06", 1));
        when(appointments.countConsultationsByDay(Instant.parse("2025-03-30T03:00:00Z"),
                Instant.parse("2025-04-07T03:00:00Z"), "America/Fortaleza"))
                .thenReturn(counts);
        when(patients.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(marchStart, now)).thenReturn(2L);
        when(patients.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                Instant.parse("2025-02-01T03:00:00Z"), marchStart)).thenReturn(4L);
        when(appointments.countConsultationsBySpecialty(
                Instant.parse("2025-03-02T03:00:00Z"), now, AppointmentStatus.CANCELLED))
                .thenReturn(List.of(
                        new SpecialtyCount("  clínico   geral ", 3),
                        new SpecialtyCount("Clínica Geral", 1),
                        new SpecialtyCount("CLINICA MEDICA", 2),
                        new SpecialtyCount("Clínica Médica", 1),
                        new SpecialtyCount(null, 1)));

        var summary = dashboard.summaryAt(now);

        assertThat(summary.consultationsToday()).isEqualTo(6);
        assertThat(summary.consultationsGrowth()).isEqualTo(50.0);
        assertThat(summary.newPatientsGrowth()).isEqualTo(-50.0);
        assertThat(summary.weeklyConsultations()).hasSize(7);
        assertThat(summary.weeklyConsultations().getFirst().date()).isEqualTo(LocalDate.of(2025, 3, 31));
        assertThat(summary.weeklyConsultations().getLast().consultations()).isEqualTo(1);
        assertThat(summary.specialties()).containsExactly(
                new SpecialtyCount("Clínica Geral", 4),
                new SpecialtyCount("Clínica Médica", 3),
                new SpecialtyCount("Sem especialidade", 1));
        verify(appointments).countByStatusAndCancelledAtGreaterThanEqualAndCancelledAtLessThan(
                AppointmentStatus.CANCELLED, Instant.parse("2025-03-31T03:00:00Z"), Instant.parse("2025-04-01T03:00:00Z"));
        verify(appointments).countConsultationsBySpecialty(
                Instant.parse("2025-03-02T03:00:00Z"), now, AppointmentStatus.CANCELLED);
        verify(appointments).findUpcomingForDashboard(
                now, List.of(AppointmentStatus.SCHEDULED, AppointmentStatus.CONFIRMED), PageRequest.of(0, 10));
    }

    private DailyCount day(String date, long total) {
        var count = mock(DailyCount.class);
        when(count.getDay()).thenReturn(date);
        when(count.getTotal()).thenReturn(total);
        return count;
    }
}
