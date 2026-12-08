package br.edu.ifrn.promptuario.modules.clinical.controller;

import br.edu.ifrn.promptuario.modules.clinical.dto.*;
import br.edu.ifrn.promptuario.modules.clinical.model.*;
import br.edu.ifrn.promptuario.modules.clinical.repository.*;
import br.edu.ifrn.promptuario.modules.clinical.service.SpecialtyCatalog;
import br.edu.ifrn.promptuario.shared.exception.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

@RestController @RequestMapping("/api/v1/schedules") @Tag(name="Doctor schedules")
public class DoctorScheduleController {
    private final DoctorScheduleRepository schedules; private final TimeSlotRepository slots;
    private final SpecialtyCatalog specialties;
    public DoctorScheduleController(DoctorScheduleRepository schedules, TimeSlotRepository slots, SpecialtyCatalog specialties) {
        this.schedules = schedules;
        this.slots = slots;
        this.specialties = specialties;
    }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAnyRole('ADMIN','DOCTOR')") @Operation(summary="Create doctor availability")
    public List<TimeSlotDto> create(@Valid @RequestBody ScheduleCreateDto dto, Authentication auth) {
        DoctorSchedule schedule = dto.toEntity(auth.getName());
        schedule.setSpecialty(specialties.nameForRegistration(dto.specialty()));
        if (dto.slots() != null) {
            for (TimeSlotDto slot : dto.slots()) {
                TimeSlot time = new TimeSlot();
                time.setSchedule(schedule);
                time.setSlotDate(slot.slotDate());
                time.setStartTime(slot.startTime());
                time.setEndTime(slot.endTime());
                time.setAvailable(slot.available());
                schedule.getSlots().add(time);
            }
        }
        DoctorSchedule saved = schedules.save(schedule);
        return saved.getSlots().stream().map(TimeSlotDto::fromEntity).toList();
    }
    @GetMapping @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','ATTENDANT')") public List<Map<String,Object>> list(Authentication auth){return schedules.findByDoctorId(auth.getName()).stream().map(s -> {Map<String,Object> response=new LinkedHashMap<>();response.put("id",s.getId());response.put("doctorId",s.getDoctorId());response.put("specialty",s.getSpecialty());response.put("active",s.isActive());response.put("createdAt",s.getCreatedAt());response.put("slots",s.getSlots().stream().map(TimeSlotDto::fromEntity).toList());return response;}).toList();}
    @GetMapping("/{id}/available-slots") @PreAuthorize("permitAll()") @Operation(summary="List available slots") public List<TimeSlotDto> available(@PathVariable String id,@RequestParam(required=false) LocalDate date){DoctorSchedule s=schedules.findById(id).orElseThrow(()->new ResourceNotFoundException("Grade não encontrada"));List<TimeSlot> result=date==null?s.getSlots():s.getSlots().stream().filter(x->date.equals(x.getSlotDate())).toList();return result.stream().filter(TimeSlot::isAvailable).map(TimeSlotDto::fromEntity).toList();}
}
