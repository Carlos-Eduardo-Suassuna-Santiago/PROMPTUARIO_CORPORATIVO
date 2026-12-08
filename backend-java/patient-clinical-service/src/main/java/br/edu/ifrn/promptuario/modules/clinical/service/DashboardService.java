package br.edu.ifrn.promptuario.modules.clinical.service;

import br.edu.ifrn.promptuario.modules.clinical.dto.DashboardSummaryDto;
import br.edu.ifrn.promptuario.modules.clinical.dto.DashboardSummaryDto.DailyConsultations;
import br.edu.ifrn.promptuario.modules.clinical.dto.DashboardSummaryDto.PatientAppointments;
import br.edu.ifrn.promptuario.modules.clinical.dto.DashboardSummaryDto.SpecialtyCount;
import br.edu.ifrn.promptuario.modules.clinical.model.AppointmentStatus;
import br.edu.ifrn.promptuario.modules.clinical.model.SpecialtyNames;
import br.edu.ifrn.promptuario.modules.clinical.repository.AppointmentRepository;
import br.edu.ifrn.promptuario.modules.clinical.repository.AppointmentRepository.DailyCount;
import br.edu.ifrn.promptuario.modules.clinical.repository.MedicalRecordRepository;
import br.edu.ifrn.promptuario.modules.patient.repository.PatientRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class DashboardService {
    private final AppointmentRepository appointments;
    private final PatientRepository patients;
    private final MedicalRecordRepository records;
    private final ZoneId timeZone;

    public DashboardService(AppointmentRepository appointments, PatientRepository patients,
                            MedicalRecordRepository records, @Value("${app.dashboard.time-zone}") String timeZone) {
        this.appointments = appointments;
        this.patients = patients;
        this.records = records;
        this.timeZone = ZoneId.of(timeZone);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardSummaryDto summary() {
        return summaryAt(Instant.now());
    }

    DashboardSummaryDto summaryAt(Instant now) {
        var localNow = now.atZone(timeZone);
        LocalDate today = localNow.toLocalDate();
        LocalDate yesterday = today.minusDays(1);
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate afterWeek = monday.plusWeeks(1);
        LocalDate countFrom = yesterday.isBefore(monday) ? yesterday : monday;
        var counts = appointments.countConsultationsByDay(startOfDay(countFrom), startOfDay(afterWeek), timeZone.getId())
                .stream().collect(Collectors.toMap(DailyCount::getDay, DailyCount::getTotal));
        var week = monday.datesUntil(afterWeek)
                .map(day -> new DailyConsultations(day, counts.getOrDefault(day.toString(), 0L)))
                .toList();
        long consultationsToday = counts.getOrDefault(today.toString(), 0L);
        long consultationsYesterday = counts.getOrDefault(yesterday.toString(), 0L);

        LocalDate month = today.withDayOfMonth(1);
        Instant previousMonthEnd = startOfDay(month);
        Instant comparisonEnd = localNow.toLocalDateTime().minusMonths(1).atZone(timeZone).toInstant();
        if (today.getDayOfMonth() > month.minusMonths(1).lengthOfMonth()) {
            comparisonEnd = previousMonthEnd;
        }
        long newPatients = patients.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(previousMonthEnd, now);
        long previousPatients = patients.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                startOfDay(month.minusMonths(1)), comparisonEnd);
        long cancellations = appointments.countByStatusAndCancelledAtGreaterThanEqualAndCancelledAtLessThan(
                AppointmentStatus.CANCELLED, startOfDay(today), startOfDay(today.plusDays(1)));
        var specialties = groupSpecialties(appointments.countConsultationsBySpecialty(
                startOfDay(today.minusDays(29)), now, AppointmentStatus.CANCELLED));
        var upcoming = appointments.findUpcomingForDashboard(
                now, List.of(AppointmentStatus.SCHEDULED, AppointmentStatus.CONFIRMED), PageRequest.of(0, 10));

        return new DashboardSummaryDto(consultationsToday, newPatients, cancellations, records.count(),
                growth(consultationsToday, consultationsYesterday), growth(newPatients, previousPatients),
                week, specialties, upcoming, now, timeZone.getId());
    }

    @Transactional(readOnly = true)
    public PatientAppointments patientAppointments(String userId) {
        LocalDate today = LocalDate.now(timeZone);
        var items = appointments
                .findByPatient_UserIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThanOrderByScheduledAtAscIdAsc(
                        userId, startOfDay(today), startOfDay(today.plusDays(1)), PageRequest.of(0, 100));
        return new PatientAppointments(timeZone.getId(), items);
    }

    private Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(timeZone).toInstant();
    }

    private static List<SpecialtyCount> groupSpecialties(List<SpecialtyCount> rawCounts) {
        var groups = new HashMap<String, SpecialtyCount>();
        for (var raw : rawCounts) {
            String label = SpecialtyNames.displayName(raw.name());
            if (label == null) label = "Sem especialidade";
            groups.merge(SpecialtyNames.key(label), new SpecialtyCount(label, raw.value()), (first, second) ->
                    new SpecialtyCount(SpecialtyNames.preferredLabel(first.name(), second.name()), first.value() + second.value()));
        }
        return groups.values().stream()
                .sorted(Comparator.comparingLong(SpecialtyCount::value).reversed().thenComparing(SpecialtyCount::name))
                .toList();
    }

    private static Double growth(long current, long previous) {
        return previous == 0 ? null : (current - previous) * 100.0 / previous;
    }
}
