package br.edu.ifrn.promptuario.reporting.web;

import br.edu.ifrn.promptuario.reporting.service.AuditQueryService;
import br.edu.ifrn.promptuario.reporting.service.AuditQueryService.AuditFilter;
import br.edu.ifrn.promptuario.reporting.service.AuditQueryService.AuditPage;
import br.edu.ifrn.promptuario.reporting.service.AuditQueryService.AuditSummary;
import br.edu.ifrn.promptuario.reporting.service.AuditQueryService.SuspiciousActivity;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@Validated
@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {
    private final AuditQueryService service;

    public AuditController(AuditQueryService service) {
        this.service = service;
    }

    @GetMapping("/logs")
    public AuditPage logs(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(name = "service", required = false) String source,
            @RequestParam(name = "table_name", required = false) String tableName,
            @RequestParam(required = false) String operation,
            @RequestParam(name = "user_id", required = false) String userId,
            @RequestParam(name = "from_date", required = false) String fromDate,
            @RequestParam(name = "to_date", required = false) String toDate,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        requireAdmin(role);
        return service.logs(new AuditFilter(source, tableName, operation, userId, fromDate, toDate), page, size);
    }

    @GetMapping("/summary")
    public AuditSummary summary(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(name = "from_date", required = false) String fromDate,
            @RequestParam(name = "to_date", required = false) String toDate) {
        requireAdmin(role);
        return service.summary(fromDate, toDate);
    }

    @GetMapping("/suspicious")
    public SuspiciousActivity suspicious(
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireAdmin(role);
        return service.suspicious();
    }

    @GetMapping(value = "/export", produces = "text/csv")
    public ResponseEntity<byte[]> export(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(name = "service", required = false) String source,
            @RequestParam(name = "table_name", required = false) String tableName,
            @RequestParam(required = false) String operation,
            @RequestParam(name = "user_id", required = false) String userId,
            @RequestParam(name = "from_date", required = false) String fromDate,
            @RequestParam(name = "to_date", required = false) String toDate) {
        requireAdmin(role);
        byte[] csv = this.service.exportCsv(new AuditFilter(
                source, tableName, operation, userId, fromDate, toDate));
        String filename = "audit_report_" + LocalDate.now() + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(csv);
    }

    private static void requireAdmin(String role) {
        if (!"ADMIN".equalsIgnoreCase(role)) throw new AuditForbiddenException();
    }
}
