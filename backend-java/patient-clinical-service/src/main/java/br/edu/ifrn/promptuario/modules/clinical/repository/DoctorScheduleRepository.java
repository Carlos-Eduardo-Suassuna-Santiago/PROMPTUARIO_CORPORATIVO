package br.edu.ifrn.promptuario.modules.clinical.repository;

import br.edu.ifrn.promptuario.modules.clinical.model.DoctorSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface DoctorScheduleRepository extends JpaRepository<DoctorSchedule, String> {

    @EntityGraph(attributePaths = "slots")
    List<DoctorSchedule> findByDoctorId(String doctorId);

    List<DoctorSchedule> findByDoctorIdAndActiveTrue(String doctorId);

    @Query("select distinct s.specialty from DoctorSchedule s where s.specialty is not null")
    List<String> findDistinctSpecialtyNames();
}
