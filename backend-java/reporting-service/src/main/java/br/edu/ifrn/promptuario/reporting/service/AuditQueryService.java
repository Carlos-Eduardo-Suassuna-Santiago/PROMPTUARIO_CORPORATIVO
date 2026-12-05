package br.edu.ifrn.promptuario.reporting.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@Service
public class AuditQueryService {
    private static final int MAX_EXPORT_ROWS = 10_000;
    private static final String LOG_COLUMNS = """
            id, service_name, table_name, operation, record_id, user_id, user_role,
            user_email, session_id, ip_address, request_id, correlation_id, timestamp
            """;

    private final Map<String, JdbcTemplate> sources;

    public AuditQueryService(
            @Value("${app.audit.iam.url}") String iamUrl,
            @Value("${app.audit.iam.username}") String iamUsername,
            @Value("${app.audit.iam.password}") String iamPassword,
            @Value("${app.audit.clinical.url}") String clinicalUrl,
            @Value("${app.audit.clinical.username}") String clinicalUsername,
            @Value("${app.audit.clinical.password}") String clinicalPassword) {
        this.sources = Map.of(
                "iam", jdbc(iamUrl, iamUsername, iamPassword),
                "clinical", jdbc(clinicalUrl, clinicalUsername, clinicalPassword));
    }

    public AuditPage logs(AuditFilter filter, int page, int size) {
        if (page < 1) throw new IllegalArgumentException("A página deve ser maior ou igual a 1.");
        if (page > 1_000) throw new IllegalArgumentException("A página solicitada excede o limite permitido.");
        if (size < 1 || size > 200) throw new IllegalArgumentException("O tamanho da página deve estar entre 1 e 200.");

        int offset = Math.multiplyExact(page - 1, size);
        int perSourceLimit = Math.addExact(offset, size);
        long total = 0;
        List<AuditLogEntry> merged = new ArrayList<>();

        for (Source source : selectedSources(filter.service())) {
            SqlFilter sqlFilter = sqlFilter(filter.withoutService());
            try {
                Long count = source.jdbc().queryForObject(
                        "SELECT COUNT(*) FROM audit_logs" + sqlFilter.where(),
                        Long.class,
                        sqlFilter.args().toArray());
                total += count == null ? 0 : count;

                List<Object> args = new ArrayList<>(sqlFilter.args());
                args.add(perSourceLimit);
                merged.addAll(source.jdbc().query(
                        "SELECT " + LOG_COLUMNS + " FROM audit_logs" + sqlFilter.where()
                                + " ORDER BY timestamp DESC LIMIT ?",
                        AuditQueryService::mapLog,
                        args.toArray()));
            } catch (DataAccessException exception) {
                throw new AuditUnavailableException(source.name(), exception);
            }
        }

        merged.sort(Comparator.comparing(AuditLogEntry::timestamp).reversed());
        List<AuditLogEntry> items = offset >= merged.size()
                ? List.of()
                : List.copyOf(merged.subList(offset, Math.min(offset + size, merged.size())));
        return new AuditPage(items, total, page, size);
    }

    public AuditSummary summary(String fromDate, String toDate) {
        LocalDate from = dateOrDefault(fromDate, LocalDate.now(ZoneOffset.UTC).minusDays(30), "from_date");
        LocalDate to = dateOrDefault(toDate, LocalDate.now(ZoneOffset.UTC), "to_date");
        validatePeriod(from, to);

        Map<String, Long> byOperation = new LinkedHashMap<>();
        Map<String, Long> byService = new LinkedHashMap<>();
        Map<String, Long> byTable = new LinkedHashMap<>();
        long total = 0;

        for (Source source : selectedSources(null)) {
            try {
                List<SummaryRow> rows = source.jdbc().query("""
                                SELECT service_name, operation, table_name, COUNT(*) AS event_count
                                FROM audit_logs
                                WHERE timestamp >= ? AND timestamp < ?
                                GROUP BY service_name, operation, table_name
                                """,
                        (rs, rowNum) -> new SummaryRow(
                                rs.getString("service_name"), rs.getString("operation"),
                                rs.getString("table_name"), rs.getLong("event_count")),
                        Date.valueOf(from), Date.valueOf(to.plusDays(1)));
                for (SummaryRow row : rows) {
                    total += row.count();
                    byOperation.merge(row.operation(), row.count(), Long::sum);
                    byService.merge(row.service(), row.count(), Long::sum);
                    byTable.merge(row.table(), row.count(), Long::sum);
                }
            } catch (DataAccessException exception) {
                throw new AuditUnavailableException(source.name(), exception);
            }
        }
        return new AuditSummary(new AuditPeriod(from, to), total, byOperation, byService, byTable);
    }

    public SuspiciousActivity suspicious() {
        Instant cutoff = Instant.now().minusSeconds(7L * 24 * 60 * 60);
        List<AuditAlert> alerts = new ArrayList<>();

        for (Source source : selectedSources(null)) {
            try {
                alerts.addAll(source.jdbc().query("""
                                SELECT user_id, user_email, COUNT(*) AS event_count,
                                       date_trunc('hour', timestamp) AS period_hour
                                FROM audit_logs
                                WHERE operation = 'DELETE' AND timestamp > ?
                                GROUP BY user_id, user_email, date_trunc('hour', timestamp)
                                HAVING COUNT(*) > 10
                                """,
                        (rs, rowNum) -> new AuditAlert(
                                "EXCESSIVE_DELETES", "HIGH", source.name(),
                                rs.getString("user_id"), rs.getString("user_email"),
                                rs.getLong("event_count"), instant(rs, "period_hour")),
                        Timestamp.from(cutoff)));
                alerts.addAll(source.jdbc().query("""
                                SELECT user_email, COUNT(*) AS event_count
                                FROM audit_logs
                                WHERE operation = 'AUTH_LOGIN_FAILED' AND timestamp > ?
                                GROUP BY user_email
                                HAVING COUNT(*) > 5
                                """,
                        (rs, rowNum) -> new AuditAlert(
                                "BRUTE_FORCE_ATTEMPT", "CRITICAL", source.name(),
                                null, rs.getString("user_email"), rs.getLong("event_count"), null),
                        Timestamp.from(cutoff)));
            } catch (DataAccessException exception) {
                throw new AuditUnavailableException(source.name(), exception);
            }
        }
        alerts.sort(Comparator.comparing(AuditAlert::severity).thenComparing(AuditAlert::count).reversed());
        return new SuspiciousActivity(List.copyOf(alerts), alerts.size(), 7, Instant.now());
    }

    public byte[] exportCsv(AuditFilter filter) {
        List<AuditLogEntry> merged = new ArrayList<>();
        for (Source source : selectedSources(filter.service())) {
            SqlFilter sqlFilter = sqlFilter(filter.withoutService());
            List<Object> args = new ArrayList<>(sqlFilter.args());
            args.add(MAX_EXPORT_ROWS);
            try {
                merged.addAll(source.jdbc().query(
                        "SELECT " + LOG_COLUMNS + " FROM audit_logs" + sqlFilter.where()
                                + " ORDER BY timestamp DESC LIMIT ?",
                        AuditQueryService::mapLog,
                        args.toArray()));
            } catch (DataAccessException exception) {
                throw new AuditUnavailableException(source.name(), exception);
            }
        }
        merged.sort(Comparator.comparing(AuditLogEntry::timestamp).reversed());

        StringBuilder csv = new StringBuilder("\uFEFFID Evento,Data/Hora,Serviço,Operação,Tabela,ID Registro,ID Sessão,ID Usuário,Identificação do Usuário,Endereço IP,Request ID,Correlation ID\r\n");
        merged.stream().limit(MAX_EXPORT_ROWS).forEach(log -> csv.append(csvRow(
                log.id(), log.timestamp(), log.serviceName(), log.operation(), log.tableName(), log.recordId(),
                log.sessionId(), log.userId(), log.userEmail(), log.ipAddress(), log.requestId(), log.correlationId())));
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    public SessionDetails sessionDetails(String sessionId) {
        validateUuid(sessionId, "session_id");
        JdbcTemplate iam = sources.get("iam");
        SessionInfo info;
        try {
            info = iam.queryForObject("""
                            SELECT s.id, s.user_id, u.email, u.full_name, s.started_at,
                                   s.last_activity_at, s.ended_at, s.expires_at, s.ip_address,
                                   s.user_agent, s.status, s.closure_reason, s.organization_id
                            FROM user_sessions s
                            JOIN users u ON u.id = s.user_id
                            WHERE s.id = ?
                            """,
                    (rs, rowNum) -> new SessionInfo(
                            rs.getString("id"), rs.getString("user_id"), rs.getString("email"),
                            rs.getString("full_name"), instant(rs, "started_at"),
                            instant(rs, "last_activity_at"), instant(rs, "ended_at"),
                            instant(rs, "expires_at"), rs.getString("ip_address"),
                            rs.getString("user_agent"), rs.getString("status"),
                            rs.getString("closure_reason"), rs.getString("organization_id")),
                    sessionId);
        } catch (EmptyResultDataAccessException exception) {
            throw new AuditSessionNotFoundException();
        } catch (DataAccessException exception) {
            throw new AuditUnavailableException("iam", exception);
        }

        AuditPage activity = logs(new AuditFilter(
                null, null, null, null, null, sessionId, null, null), 1, 200);
        Set<String> services = new TreeSet<>();
        Instant lastActivity = info.lastActivityAt();
        for (AuditLogEntry entry : activity.items()) {
            services.add(entry.serviceName());
            if (entry.timestamp() != null && (lastActivity == null || entry.timestamp().isAfter(lastActivity))) {
                lastActivity = entry.timestamp();
            }
        }
        return new SessionDetails(
                info.id(), info.userId(), info.userEmail(), info.userName(), info.startedAt(),
                lastActivity, info.endedAt(), info.expiresAt(), info.status(), info.ipAddress(),
                info.userAgent(), info.closureReason(), info.organizationId(), activity.total(),
                List.copyOf(services), activity.items());
    }

    public void recordExport(AuditActor actor) {
        if (actor == null || actor.userId() == null || actor.sessionId() == null) {
            throw new IllegalArgumentException("Contexto autenticado da exportação está incompleto.");
        }
        try {
            sources.get("iam").update("""
                            INSERT INTO audit_logs (
                                id, service_name, table_name, operation, record_id, session_id,
                                user_id, user_role, user_email, ip_address, request_id,
                                correlation_id, timestamp
                            ) VALUES (?, 'reporting-service', 'audit_logs', 'AUDIT_EXPORT', NULL, ?,
                                      ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                            """,
                    UUID.randomUUID().toString(), actor.sessionId(), actor.userId(), actor.userRole(),
                    actor.userEmail(), actor.ipAddress(), actor.requestId(), actor.correlationId());
        } catch (DataAccessException exception) {
            throw new AuditUnavailableException("iam", exception);
        }
    }

    private List<Source> selectedSources(String requestedService) {
        String normalized = normalizeService(requestedService);
        if (normalized == null || "all".equals(normalized)) {
            return sources.entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .map(entry -> new Source(entry.getKey(), entry.getValue())).toList();
        }
        JdbcTemplate jdbc = sources.get(normalized);
        if (jdbc == null) throw new IllegalArgumentException("Serviço de auditoria inválido.");
        return List.of(new Source(normalized, jdbc));
    }

    private static String normalizeService(String service) {
        if (service == null || service.isBlank()) return null;
        return switch (service.toLowerCase(Locale.ROOT)) {
            case "iam", "iam-service" -> "iam";
            case "clinical", "clinical-service", "patient", "patient-service", "patient-clinical-service" -> "clinical";
            case "all" -> "all";
            default -> service.toLowerCase(Locale.ROOT);
        };
    }

    private static SqlFilter sqlFilter(AuditFilter filter) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        addEquals(where, args, "table_name", filter.tableName());
        addEquals(where, args, "operation", filter.operation());
        addEquals(where, args, "user_id", filter.userId());
        addEquals(where, args, "record_id", filter.recordId());
        addEquals(where, args, "session_id", filter.sessionId());
        LocalDate from = dateOrNull(filter.fromDate(), "from_date");
        LocalDate to = dateOrNull(filter.toDate(), "to_date");
        if (from != null && to != null) validatePeriod(from, to);
        if (from != null) { where.append(" AND timestamp >= ?"); args.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND timestamp < ?"); args.add(Date.valueOf(to.plusDays(1))); }
        return new SqlFilter(where.toString(), args);
    }

    private static void addEquals(StringBuilder where, List<Object> args, String column, String value) {
        if (value == null || value.isBlank()) return;
        where.append(" AND ").append(column).append(" = ?");
        args.add(value.trim());
    }

    private static LocalDate dateOrDefault(String value, LocalDate fallback, String parameter) {
        LocalDate parsed = dateOrNull(value, parameter);
        return parsed == null ? fallback : parsed;
    }

    private static LocalDate dateOrNull(String value, String parameter) {
        if (value == null || value.isBlank()) return null;
        try { return LocalDate.parse(value); }
        catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(parameter + " deve usar o formato AAAA-MM-DD.");
        }
    }

    private static void validatePeriod(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) throw new IllegalArgumentException("A data inicial não pode ser posterior à data final.");
        if (to.isAfter(LocalDate.now(ZoneOffset.UTC))) {
            throw new IllegalArgumentException("A data final não pode estar no futuro.");
        }
    }

    private static AuditLogEntry mapLog(ResultSet rs, int rowNum) throws SQLException {
        return new AuditLogEntry(
                rs.getString("id"), rs.getString("service_name"), rs.getString("table_name"),
                rs.getString("operation"), rs.getString("record_id"), rs.getString("user_id"),
                rs.getString("user_role"), rs.getString("user_email"), rs.getString("session_id"), rs.getString("ip_address"),
                rs.getString("request_id"), rs.getString("correlation_id"), instant(rs, "timestamp"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static JdbcTemplate jdbc(String url, String username, String password) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, username, password);
        dataSource.setDriverClassName("org.postgresql.Driver");
        Properties properties = new Properties();
        properties.setProperty("connectTimeout", "5");
        properties.setProperty("socketTimeout", "15");
        dataSource.setConnectionProperties(properties);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.setQueryTimeout(15);
        return jdbc;
    }

    private static String csvRow(Object... values) {
        StringBuilder row = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) row.append(',');
            row.append(csvCell(values[i]));
        }
        return row.append("\r\n").toString();
    }

    private static String csvCell(Object value) {
        String cell = value == null ? "" : String.valueOf(value);
        if (!cell.isEmpty() && "=+-@\t\r".indexOf(cell.charAt(0)) >= 0) cell = "'" + cell;
        return '"' + cell.replace("\"", "\"\"") + '"';
    }

    private static void validateUuid(String value, String parameter) {
        try { UUID.fromString(value); }
        catch (RuntimeException exception) {
            throw new IllegalArgumentException(parameter + " deve ser um UUID válido.");
        }
    }

    private record Source(String name, JdbcTemplate jdbc) { }
    private record SqlFilter(String where, List<Object> args) { }
    private record SummaryRow(String service, String operation, String table, long count) { }

    public record AuditFilter(String service, String tableName, String operation, String userId,
                              String recordId, String sessionId, String fromDate, String toDate) {
        public AuditFilter withoutService() {
            return new AuditFilter(null, tableName, operation, userId, recordId, sessionId, fromDate, toDate);
        }
    }

    public record AuditLogEntry(String id, String serviceName, String tableName, String operation,
                                String recordId, String userId, String userRole, String userEmail,
                                String sessionId, String ipAddress, String requestId, String correlationId,
                                Instant timestamp) { }
    public record AuditPage(List<AuditLogEntry> items, long total, int page, int size) { }
    public record AuditPeriod(LocalDate from, LocalDate to) { }
    public record AuditSummary(AuditPeriod period, long total, Map<String, Long> byOperation,
                               Map<String, Long> byService, Map<String, Long> byTable) { }
    public record AuditAlert(String type, String severity, String service, String userId,
                             String userEmail, long count, Instant periodHour) { }
    public record SuspiciousActivity(List<AuditAlert> alerts, int totalAlerts, int periodDays,
                                     Instant generatedAt) { }
    private record SessionInfo(String id, String userId, String userEmail, String userName,
                               Instant startedAt, Instant lastActivityAt, Instant endedAt,
                               Instant expiresAt, String ipAddress, String userAgent, String status,
                               String closureReason, String organizationId) { }
    public record SessionDetails(String id, String userId, String userEmail, String userName,
                                 Instant startedAt, Instant lastActivityAt, Instant endedAt,
                                 Instant expiresAt, String status, String ipAddress, String userAgent,
                                 String closureReason, String organizationId, long operationCount,
                                 List<String> services, List<AuditLogEntry> activities) { }
    public record AuditActor(String userId, String userRole, String userEmail, String sessionId,
                             String ipAddress, String requestId, String correlationId) { }
}
