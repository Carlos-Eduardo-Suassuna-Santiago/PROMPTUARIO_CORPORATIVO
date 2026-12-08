package br.edu.ifrn.promptuario.modules.clinical.service;

import br.edu.ifrn.promptuario.modules.clinical.model.SpecialtyNames;
import br.edu.ifrn.promptuario.modules.clinical.repository.AppointmentRepository;
import br.edu.ifrn.promptuario.modules.clinical.repository.DoctorScheduleRepository;
import org.springframework.stereotype.Service;

import java.util.stream.Stream;

@Service
public class SpecialtyCatalog {
    private final AppointmentRepository appointments;
    private final DoctorScheduleRepository schedules;

    public SpecialtyCatalog(AppointmentRepository appointments, DoctorScheduleRepository schedules) {
        this.appointments = appointments;
        this.schedules = schedules;
    }

    public String nameForRegistration(String name) {
        String label = SpecialtyNames.displayName(name);
        if (label == null || SpecialtyNames.canonicalLabel(label) != null) {
            return label;
        }
        String key = SpecialtyNames.key(label);
        return Stream.concat(appointments.findDistinctSpecialtyNames().stream(), schedules.findDistinctSpecialtyNames().stream())
                .map(SpecialtyNames::displayName)
                .filter(existing -> existing != null && SpecialtyNames.key(existing).equals(key))
                .reduce(SpecialtyNames::preferredLabel)
                .orElse(label);
    }
}
