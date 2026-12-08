package br.edu.ifrn.promptuario.modules.clinical.controller;

import br.edu.ifrn.promptuario.modules.clinical.dto.DashboardSummaryDto;
import br.edu.ifrn.promptuario.modules.clinical.dto.DashboardSummaryDto.PatientAppointments;
import br.edu.ifrn.promptuario.modules.clinical.service.DashboardService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {
    private final DashboardService dashboard;

    public DashboardController(DashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','ATTENDANT')")
    public ResponseEntity<DashboardSummaryDto> summary() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(dashboard.summary());
    }

    @GetMapping("/my-appointments")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<PatientAppointments> patientAppointments(Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(dashboard.patientAppointments(auth.getName()));
    }
}
