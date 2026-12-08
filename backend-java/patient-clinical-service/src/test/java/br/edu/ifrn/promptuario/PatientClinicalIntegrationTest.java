package br.edu.ifrn.promptuario;

import br.edu.ifrn.promptuario.config.PdfWorkerConfig;
import br.edu.ifrn.promptuario.modules.clinical.model.Prescription;
import br.edu.ifrn.promptuario.modules.clinical.repository.PrescriptionRepository;
import br.edu.ifrn.promptuario.shared.event.MedicalRecordCreatedEvent;
import br.edu.ifrn.promptuario.shared.messaging.EventPublisher;
import br.edu.ifrn.promptuario.shared.repository.AuditLogRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static br.edu.ifrn.promptuario.config.RabbitMQConfig.DOMAIN_EVENTS_EXCHANGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PatientClinicalIntegrationTest {

    private static final String RABBIT_USER = "promptuario";
    private static final String RABBIT_PASSWORD = "promptuario_pass";
    private static final String JWT_SECRET = "integration-test-secret-key-with-at-least-32-bytes";
    private static final String PRESCRIPTIONS_BUCKET = "prescriptions";
    private static final String DOCTOR_ID = UUID.randomUUID().toString();
    private static final String ADMIN_ID = UUID.randomUUID().toString();
    private static final String ADMIN_SESSION_ID = UUID.randomUUID().toString();
    private static final String DOCTOR_SESSION_ID = UUID.randomUUID().toString();
    private static final String CPF = "12345678901";
    private static final Instant APPOINTMENT_TIME = Instant.now().plus(7, ChronoUnit.DAYS)
            .truncatedTo(ChronoUnit.SECONDS);

    private static final String RECORD_CANONICAL_QUEUE = "test.record.canonical." + UUID.randomUUID();
    private static final String PRESCRIPTION_CANONICAL_QUEUE = "test.prescription.canonical." + UUID.randomUUID();

    // Kept only for compatibility with the disabled legacy-AI assertions below.
    private static final String LEGACY_CLINICAL_EXCHANGE = DOMAIN_EVENTS_EXCHANGE;
    private static final GenericContainer<?> MONGO = null;

    private static final Network NETWORK = Network.newNetwork();

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("patient_clinical_db")
            .withUsername("clinical")
            .withPassword("clinical_pass")
            .withNetwork(NETWORK)
            .withNetworkAliases("postgres");

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management-alpine")
            .withAdminUser(RABBIT_USER)
            .withAdminPassword(RABBIT_PASSWORD)
            .withNetwork(NETWORK)
            .withNetworkAliases("rabbitmq")
            .withStartupTimeout(Duration.ofMinutes(3));

    @Container
    static final LocalStackContainer S3 = new LocalStackContainer(
            DockerImageName.parse("localstack/localstack:3.4.0"))
            .withServices(LocalStackContainer.Service.S3)
            .withNetwork(NETWORK)
            .withNetworkAliases("localstack");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withNetwork(NETWORK)
            .withNetworkAliases("redis")
            .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*", 1));

    @Autowired
    TestRestTemplate http;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    RabbitTemplate rabbitTemplate;

    @Autowired
    AmqpAdmin rabbitAdmin;

    @Autowired
    PrescriptionRepository prescriptionRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Autowired
    S3Client s3Client;

    private static String patientId;
    private static String appointmentId;
    private static String recordId;
    private static String prescriptionId;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");

        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", () -> RABBIT_USER);
        registry.add("spring.rabbitmq.password", () -> RABBIT_PASSWORD);

        registry.add("app.storage.s3.endpoint",
                () -> S3.getEndpointOverride(LocalStackContainer.Service.S3).toString());
        registry.add("app.storage.s3.access-key", S3::getAccessKey);
        registry.add("app.storage.s3.secret-key", S3::getSecretKey);
        registry.add("app.storage.s3.region", S3::getRegion);
        registry.add("app.storage.s3.bucket-prescriptions", () -> PRESCRIPTIONS_BUCKET);
        registry.add("app.security.jwt.secret", () -> JWT_SECRET);
    }

    /* Legacy AI container is intentionally not part of the Java integration suite.
    @BeforeAll
    static void startPythonAi() {
        Path repositoryRoot = locateRepositoryRoot();
        Assumptions.assumeTrue(
                Files.isRegularFile(repositoryRoot.resolve("backend-java/ai-service/Dockerfile")),
                "Teste E2E ignorado: fontes do AI Python não foram encontrados no checkout");

        ImageFromDockerfile image = new ImageFromDockerfile("promptuario-ai-e2e:latest", false)
                .withFileFromPath("Dockerfile", repositoryRoot.resolve("backend-java/ai-service/Dockerfile"))
                .withFileFromPath("ai-service", repositoryRoot.resolve("backend-java/ai-service"))
                .withFileFromPath("shared", repositoryRoot.resolve("backend-java/shared"));

        aiPython = new GenericContainer<>(image)
                .withNetwork(NETWORK)
                .withNetworkAliases("ai-python")
                .withExposedPorts(8000)
                .withEnv("MONGODB_URL", "mongodb://ai:ai_pass@mongo:27017/ai_db?authSource=admin")
                .withEnv("REDIS_URL", "redis://redis:6379/2")
                .withEnv("RABBITMQ_URL", "amqp://" + RABBIT_USER + ":" + RABBIT_PASSWORD + "@rabbitmq:5672/")
                .withEnv("JWT_SECRET_KEY", JWT_SECRET)
                .withEnv("LLM_API_KEY", "")
                .withEnv("OTEL_SDK_DISABLED", "true")
                .waitingFor(Wait.forHttp("/healthz")
                        .forPort(8000)
                        .forStatusCode(200)
                        .withStartupTimeout(Duration.ofMinutes(2)));
        aiPython.start();
    }

    */

    @BeforeEach
    void declareCaptureQueues() throws Exception {
        http.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
        awaitCondition("consumidor do worker PDF ficar pronto", Duration.ofSeconds(120),
                () -> rabbitConsumerCount(PdfWorkerConfig.PDF_QUEUE) > 0);
        declareCaptureQueue(RECORD_CANONICAL_QUEUE, DOMAIN_EVENTS_EXCHANGE, "medical_record.created");
        declareCaptureQueue(PRESCRIPTION_CANONICAL_QUEUE, DOMAIN_EVENTS_EXCHANGE, "prescription.generated");
    }

    @AfterAll
    static void stopPythonAi() {
        NETWORK.close();
    }

    @Test
    @Order(0)
    void dashboardReturnsEmptyDataAndEnforcesRoles() {
        String summaryPath = "/api/v1/dashboard/summary";
        String patientPath = "/api/v1/dashboard/my-appointments";
        String patientToken = token(UUID.randomUUID().toString(), "PATIENT");
        String adminToken = token(ADMIN_ID, "ADMIN");

        assertThat(http.getForEntity(summaryPath, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get(summaryPath, patientToken).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get(patientPath, adminToken).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        var summary = get(summaryPath, adminToken);
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(summary.getHeaders().getCacheControl()).isEqualTo("no-store");
        var body = summary.getBody();
        assertThat(body.path("consultations_today").asInt(-1)).isZero();
        assertThat(body.path("new_patients_this_month").asInt(-1)).isZero();
        assertThat(body.path("cancellations_today").asInt(-1)).isZero();
        assertThat(body.path("medical_records_total").asInt(-1)).isZero();
        assertThat(body.path("consultations_growth").isNull()).isTrue();
        assertThat(body.path("new_patients_growth").isNull()).isTrue();
        assertThat(body.path("specialties")).isEmpty();
        assertThat(body.path("upcoming_appointments")).isEmpty();
        assertThat(body.path("weekly_consultations")).hasSize(7)
                .allSatisfy(day -> assertThat(day.path("consultations").asInt(-1)).isZero());

        var patient = get(patientPath, patientToken);
        assertThat(patient.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(patient.getBody().path("items")).isEmpty();
    }

    @Test
    @Order(1)
    void completesClinicalFlowWithDualEventsAiAndPdf() throws Exception {
        ResponseEntity<JsonNode> health = http.getForEntity("/healthz", JsonNode.class);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).isNotNull();
        assertThat(health.getBody().path("status").asText()).isEqualTo("ok");

        ResponseEntity<JsonNode> patient = post("/api/v1/patients", Map.of(
                "full_name", "Maria da Silva",
                "cpf", CPF,
                "date_of_birth", "1985-04-12",
                "gender", "F",
                "email", "maria.integration@example.com",
                "user_id", UUID.randomUUID().toString()), token(ADMIN_ID, "ADMIN"));
        assertCreated(patient);
        patientId = patient.getBody().path("id").asText();

        ResponseEntity<JsonNode> appointment = post("/api/v1/appointments", Map.of(
                "patient_id", patientId,
                "doctor_id", DOCTOR_ID,
                "scheduled_at", APPOINTMENT_TIME.toString(),
                "appointment_type", "CONSULTATION",
                "specialty", "Clínica médica"), token(DOCTOR_ID, "DOCTOR"));
        assertCreated(appointment);
        appointmentId = appointment.getBody().path("id").asText();

        ResponseEntity<JsonNode> record = post("/api/v1/records", Map.of(
                "appointment_id", appointmentId,
                "patient_id", patientId,
             "chief_complaint", "Dor de cabeça persistente",
                "anamnesis", "Sintomas há três dias",
             "physical_exam", "Sem sinais de alarme",
                "diagnosis", "Cefaleia a esclarecer",
             "diagnosis_codes", new String[]{"R51.9"},
                "treatment_plan", "Analgesia e acompanhamento"), token(DOCTOR_ID, "DOCTOR"));
        assertCreated(record);
        recordId = record.getBody().path("id").asText();

        ResponseEntity<JsonNode> updatedRecord = patch("/api/v1/records/" + recordId, Map.of(
                "observations", "Evolução clínica estável"), token(DOCTOR_ID, "DOCTOR"));
        assertThat(updatedRecord.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertAudit("patients", "INSERT", patientId, ADMIN_SESSION_ID);
        assertAudit("appointments", "INSERT", appointmentId, DOCTOR_SESSION_ID);
        assertAudit("medical_records", "INSERT", recordId, DOCTOR_SESSION_ID);
        assertAudit("medical_records", "UPDATE", recordId, DOCTOR_SESSION_ID);

        Message canonicalRecord = receiveRequired(RECORD_CANONICAL_QUEUE, Duration.ofSeconds(15));
        /* Legacy dual-publication assertions removed after canonical cutover.
        legacyRecordEvent = receiveRequired(RECORD_LEGACY_QUEUE, Duration.ofSeconds(15));
        assertEquivalentDualPublication(canonicalRecord, legacyRecordEvent, "MedicalRecordCreated");
        assertThat(rabbitTemplate.receive(RECORD_CANONICAL_QUEUE, 500)).isNull();
        assertThat(rabbitTemplate.receive(RECORD_LEGACY_QUEUE, 500)).isNull();

        awaitCondition("AI Python consumir o prontuário", Duration.ofSeconds(30),
                () -> mongoJobCount(recordId, "SYMPTOM_ANALYSIS") == 1);
        publishDuplicate(legacyRecordEvent, "clinical.medical_record.created");
        publishDuplicate(legacyRecordEvent, "clinical.medical_record.created");
        Thread.sleep(1500);
        assertThat(mongoJobCount(recordId, "SYMPTOM_ANALYSIS"))
                .as("o mesmo eventId deve ser processado somente uma vez")
                .isEqualTo(1);
        */

        ResponseEntity<JsonNode> prescription = createPrescription();
        assertCreated(prescription);
        prescriptionId = prescription.getBody().path("id").asText();

        awaitCondition("worker gerar e persistir o PDF", Duration.ofSeconds(30), () ->
                prescriptionRepository.findById(prescriptionId)
                        .map(value -> value.getPdfS3Key() != null && value.getPdfGeneratedAt() != null)
                        .orElse(false));

        Prescription generated = prescriptionRepository.findById(prescriptionId).orElseThrow();
        assertThat(generated.getPdfS3Key()).isEqualTo("prescriptions/" + patientId + "/" + prescriptionId + ".pdf");
        assertThat(generated.getPdfGeneratedAt()).isNotNull();
        assertThat(s3Client.headObject(HeadObjectRequest.builder()
                .bucket(PRESCRIPTIONS_BUCKET)
                .key(generated.getPdfS3Key())
                .build()).contentLength()).isPositive();

        Message canonicalPrescription = receiveRequired(PRESCRIPTION_CANONICAL_QUEUE, Duration.ofSeconds(15));
        /* Legacy dual-publication assertions removed after canonical cutover.
        Message legacyPrescription = receiveRequired(PRESCRIPTION_LEGACY_QUEUE, Duration.ofSeconds(15));
        assertEquivalentDualPublication(canonicalPrescription, legacyPrescription, "PrescriptionGenerated");
        assertThat(rabbitTemplate.receive(PRESCRIPTION_CANONICAL_QUEUE, 500)).isNull();
        assertThat(rabbitTemplate.receive(PRESCRIPTION_LEGACY_QUEUE, 500)).isNull();

        awaitCondition("AI Python consumir a prescrição", Duration.ofSeconds(30),
                () -> mongoJobCount(recordId, "DRUG_INTERACTION_CHECK") == 1);
        */
    }

    @Test
    @Order(2)
    void rejectsDuplicateCpf() {
        ResponseEntity<JsonNode> response = post("/api/v1/patients", Map.of(
                "full_name", "Outra Pessoa",
                "cpf", CPF,
                "user_id", UUID.randomUUID().toString()), token(ADMIN_ID, "ADMIN"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    @Order(3)
    void rejectsAppointmentForMissingPatient() {
        ResponseEntity<JsonNode> response = post("/api/v1/appointments", Map.of(
                "patient_id", UUID.randomUUID().toString(),
                "doctor_id", UUID.randomUUID().toString(),
                "scheduled_at", APPOINTMENT_TIME.plus(1, ChronoUnit.DAYS).toString()),
                token(DOCTOR_ID, "DOCTOR"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @Order(4)
    void rejectsScheduleConflict() {
        ResponseEntity<JsonNode> response = post("/api/v1/appointments", Map.of(
                "patient_id", patientId,
                "doctor_id", DOCTOR_ID,
                "scheduled_at", APPOINTMENT_TIME.toString()), token(DOCTOR_ID, "DOCTOR"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().path("message").asText()).contains("Horário indisponível");
    }

    @Test
    @Order(5)
    void sendsWorkerFailureToDlqWhenBucketIsMissing() throws Exception {
        rabbitAdmin.purgeQueue(PdfWorkerConfig.PDF_DLQ, true);
        emptyAndDeletePrescriptionsBucket();
        try {
            ResponseEntity<JsonNode> response = createPrescription();
            assertCreated(response);
            String failedPrescriptionId = response.getBody().path("id").asText();

            Message deadLetter = receiveRequired(PdfWorkerConfig.PDF_DLQ, Duration.ofSeconds(60));
            JsonNode body = objectMapper.readTree(deadLetter.getBody());
            assertThat(body.path("prescriptionId").asText()).isEqualTo(failedPrescriptionId);

            Prescription failed = prescriptionRepository.findById(failedPrescriptionId).orElseThrow();
            assertThat(failed.getPdfS3Key()).isNull();
            assertThat(failed.getPdfGeneratedAt()).isNull();
        } finally {
            s3Client.createBucket(CreateBucketRequest.builder().bucket(PRESCRIPTIONS_BUCKET).build());
        }
    }

    @Test
    @Order(6)
    void rejectsInvalidHttpAndRabbitPayloads() {
        ResponseEntity<JsonNode> invalidHttp = post("/api/v1/patients", Map.of(), token(ADMIN_ID, "ADMIN"));
        assertThat(invalidHttp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        rabbitAdmin.purgeQueue(PdfWorkerConfig.PDF_DLQ, true);
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MediaType.APPLICATION_JSON_VALUE);
        rabbitTemplate.send(DOMAIN_EVENTS_EXCHANGE, PdfWorkerConfig.PDF_ROUTING_KEY,
                new Message("{invalid-json".getBytes(StandardCharsets.UTF_8), properties));

        Message deadLetter = receiveRequired(PdfWorkerConfig.PDF_DLQ, Duration.ofSeconds(60));
        assertThat(new String(deadLetter.getBody(), StandardCharsets.UTF_8)).isEqualTo("{invalid-json");
    }

    @Test
    @Order(7)
    void retriesAndReportsRabbitMqUnavailable() throws Exception {
        int unavailablePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            unavailablePort = socket.getLocalPort();
        }

        CachingConnectionFactory connectionFactory = new CachingConnectionFactory("127.0.0.1", unavailablePort);
        connectionFactory.setConnectionTimeout(250);
        RabbitTemplate unavailableRabbit = new RabbitTemplate(connectionFactory);
        unavailableRabbit.setMessageConverter(new Jackson2JsonMessageConverter(objectMapper));
        RetryTemplate retry = RetryTemplate.builder()
                .maxAttempts(2)
                .fixedBackoff(10)
                .retryOn(AmqpException.class)
                .build();
        EventPublisher publisher = new EventPublisher(unavailableRabbit, retry);
        MedicalRecordCreatedEvent event = new MedicalRecordCreatedEvent(
                UUID.randomUUID(), Instant.now(), "MedicalRecordCreated", UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                DOCTOR_ID, "Teste de indisponibilidade", java.util.List.of(), 0, 0);

        try {
            assertThatThrownBy(() -> publisher.publish(DOMAIN_EVENTS_EXCHANGE, "medical_record.created", event))
                    .isInstanceOf(AmqpException.class);
        } finally {
            connectionFactory.destroy();
        }
    }

    private ResponseEntity<JsonNode> createPrescription() {
        Map<String, Object> medication = new LinkedHashMap<>();
        medication.put("name", "Dipirona");
        medication.put("dosage", "500 mg");
        medication.put("frequency", "A cada 8 horas");
        medication.put("duration_days", 3);
        medication.put("instructions", "Tomar após alimentação");
        return post("/api/v1/records/" + recordId + "/prescriptions", Map.of(
                "medications", new Object[]{medication},
                "instructions", "Suspender em caso de reação adversa",
                "valid_days", 30), token(DOCTOR_ID, "DOCTOR"));
    }

    @Test
    @Order(8)
    void dashboardReflectsPersistenceAndAppointmentChanges() {
        String adminToken = token(ADMIN_ID, "ADMIN");
        String doctorToken = token(DOCTOR_ID, "DOCTOR");
        String patientUser = UUID.randomUUID().toString();
        String summaryPath = "/api/v1/dashboard/summary";
        var baseline = get(summaryPath, doctorToken).getBody();
        ZoneId zone = ZoneId.of(baseline.path("time_zone").asText());
        LocalDate today = LocalDate.now(zone);
        Instant startOfDay = today.atStartOfDay(zone).toInstant();

        var patient = post("/api/v1/patients", Map.of(
                "full_name", "Paciente Dashboard", "user_id", patientUser), adminToken);
        assertCreated(patient);
        String dashboardPatientId = patient.getBody().path("id").asText();
        String past = createDashboardAppointment(dashboardPatientId, startOfDay, "Clínica Dashboard", adminToken);
        String cancelled = createDashboardAppointment(
                dashboardPatientId, Instant.now().plus(1, ChronoUnit.DAYS), "Clínica Dashboard", adminToken);
        String later = createDashboardAppointment(
                dashboardPatientId, Instant.now().plus(2, ChronoUnit.DAYS), "Clínica Dashboard", adminToken);
        String sooner = createDashboardAppointment(
                dashboardPatientId, Instant.now().plus(3, ChronoUnit.HOURS), "", adminToken);
        assertThat(patch("/api/v1/appointments/" + sooner + "/confirm", null, doctorToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(patch("/api/v1/appointments/" + cancelled + "/cancel", Map.of("reason", "Teste"), adminToken)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertCreated(post("/api/v1/records", Map.of(
                "appointment_id", past, "patient_id", dashboardPatientId,
                "chief_complaint", "Teste de integração"), doctorToken));

        var summary = get(summaryPath, token(ADMIN_ID, "ATTENDANT"));
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        var body = summary.getBody();
        assertThat(body.path("new_patients_this_month").asLong()).isEqualTo(baseline.path("new_patients_this_month").asLong() + 1);
        assertThat(body.path("medical_records_total").asLong()).isEqualTo(baseline.path("medical_records_total").asLong() + 1);
        assertThat(body.path("cancellations_today").asLong()).isEqualTo(baseline.path("cancellations_today").asLong() + 1);
        assertThat(body.path("consultations_today").asLong()).isGreaterThan(baseline.path("consultations_today").asLong());
        var monday = LocalDate.parse(body.path("weekly_consultations").get(0).path("date").asText());
        assertThat(monday.getDayOfWeek()).isEqualTo(java.time.DayOfWeek.MONDAY);
        assertThat(body.path("weekly_consultations").get(6).path("date").asText()).isEqualTo(monday.plusDays(6).toString());
        assertThat(body.path("specialties")).anySatisfy(specialty -> {
            assertThat(specialty.path("name").asText()).isEqualTo("Clínica Dashboard");
            assertThat(specialty.path("value").asLong()).isEqualTo(1);
        });
        assertThat(body.path("upcoming_appointments"))
                .extracting(item -> item.path("id").asText())
                .containsSubsequence(sooner, later)
                .doesNotContain(past, cancelled);
        assertThat(body.path("upcoming_appointments")).anySatisfy(item -> {
            assertThat(item.path("id").asText()).isEqualTo(sooner);
            assertThat(item.path("status").asText()).isEqualTo("CONFIRMED");
            assertThat(item.path("patient_name").asText()).isEqualTo("Paciente Dashboard");
            assertThat(item.path("doctor_id").asText()).isEqualTo(DOCTOR_ID);
            assertThat(item.has("notes")).isFalse();
        });

        var myAppointments = "/api/v1/dashboard/my-appointments";
        assertThat(get(myAppointments, token(patientUser, "PATIENT")).getBody().path("items"))
                .anySatisfy(item -> {
                    assertThat(item.path("id").asText()).isEqualTo(past);
                    assertThat(item.has("patient_name")).isFalse();
                    assertThat(item.has("doctor_id")).isFalse();
                });
        assertThat(get(myAppointments, token(UUID.randomUUID().toString(), "PATIENT")).getBody().path("items")).isEmpty();
    }

    @Test
    @Order(9)
    void dashboardKeepsTheNextTenEligibleAppointmentsAcrossMonthsAndYears() {
        String bearer = token(ADMIN_ID, "ADMIN");
        String summaryPath = "/api/v1/dashboard/summary";
        Instant now = Instant.now();
        String past = createDashboardAppointment(patientId, now.minus(1, ChronoUnit.DAYS), "Clínica Geral", bearer);
        String completed = createDashboardAppointment(patientId, now.plus(20, ChronoUnit.DAYS), "Clínica Geral", bearer);
        assertThat(patch("/api/v1/appointments/" + completed + "/complete", null, bearer).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String nextMonth = createDashboardAppointment(patientId, now.plus(40, ChronoUnit.DAYS), " CLINICO   GERAL ", bearer);
        String nextYear = createDashboardAppointment(patientId, now.plus(370, ChronoUnit.DAYS), "", bearer);
        assertThat(get("/api/v1/appointments/" + past, bearer).getBody().path("status").asText()).isEqualTo("SCHEDULED");
        assertThat(get("/api/v1/appointments/" + nextMonth, bearer).getBody().path("specialty").asText()).isEqualTo("Clínica Geral");
        assertThat(get("/api/v1/appointments/specialties", bearer).getBody())
                .extracting(JsonNode::asText).contains("Clínica Geral");
        assertThat(get(summaryPath, bearer).getBody().path("upcoming_appointments"))
                .extracting(item -> item.path("id").asText())
                .containsSubsequence(nextMonth, nextYear)
                .doesNotContain(past, completed);

        for (int day = 371; day < 382; day++) {
            createDashboardAppointment(patientId, now.plus(day, ChronoUnit.DAYS), "", bearer);
        }
        var upcoming = get(summaryPath, bearer).getBody().path("upcoming_appointments");
        assertThat(upcoming).hasSize(10)
                .extracting(item -> Instant.parse(item.path("scheduled_at").asText()))
                .isSorted();
    }

    private String createDashboardAppointment(String forPatient, Instant at, String specialty, String bearer) {
        var appointment = post("/api/v1/appointments", Map.of(
                "patient_id", forPatient, "doctor_id", DOCTOR_ID, "scheduled_at", at.toString(),
                "appointment_type", "CONSULTATION", "specialty", specialty), bearer);
        assertCreated(appointment);
        return appointment.getBody().path("id").asText();
    }

    private ResponseEntity<JsonNode> get(String path, String bearer) {
        var headers = new HttpHeaders();
        headers.setBearerAuth(bearer);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private ResponseEntity<JsonNode> post(String path, Object body, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(bearerToken);
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private ResponseEntity<JsonNode> patch(String path, Object body, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(bearerToken);
        return http.exchange(path, HttpMethod.PATCH, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private void assertAudit(String tableName, String operation, String affectedRecordId, String sessionId) {
        assertThat(auditLogRepository.findAll()).anySatisfy(log -> {
            assertThat(log.getTableName()).isEqualTo(tableName);
            assertThat(log.getOperation()).isEqualTo(operation);
            assertThat(log.getRecordId()).isEqualTo(affectedRecordId);
            assertThat(log.getSessionId()).isEqualTo(sessionId);
        });
    }

    private void assertCreated(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode())
                .withFailMessage("Esperado HTTP 201, recebido %s com corpo %s", response.getStatusCode(), response.getBody())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().path("id").asText()).isNotBlank();
    }

    private void declareCaptureQueue(String queueName, String exchange, String routingKey) {
        rabbitAdmin.declareQueue(new Queue(queueName, false, false, false));
        rabbitAdmin.declareBinding(new Binding(
                queueName, Binding.DestinationType.QUEUE, exchange, routingKey, null));
    }

    private int rabbitConsumerCount(String queueName) {
        Properties properties = rabbitAdmin.getQueueProperties(queueName);
        if (properties == null) {
            return 0;
        }
        Object count = properties.get("QUEUE_CONSUMER_COUNT");
        return count instanceof Number ? ((Number) count).intValue() : 0;
    }

    private Message receiveRequired(String queue, Duration timeout) {
        Message message = rabbitTemplate.receive(queue, timeout.toMillis());
        assertThat(message)
                .withFailMessage("Nenhuma mensagem recebida em %s dentro de %s", queue, timeout)
                .isNotNull();
        return message;
    }

    private void assertEquivalentDualPublication(Message canonical, Message legacy, String eventType) throws Exception {
        JsonNode canonicalJson = objectMapper.readTree(canonical.getBody());
        JsonNode legacyJson = objectMapper.readTree(legacy.getBody());
        assertThat(legacyJson).isEqualTo(canonicalJson);

        String eventId = canonicalJson.path("event_id").asText();
        String timestamp = canonicalJson.path("timestamp").asText();
        String correlationId = canonicalJson.path("correlation_id").asText();
        assertThat(eventId).isNotBlank();
        assertThat(timestamp).isNotBlank();
        assertThat(correlationId).isNotBlank();
        assertThat(canonicalJson.path("event_type").asText()).isEqualTo(eventType);

        assertHeaders(canonical, eventId, eventType, timestamp, correlationId);
        assertHeaders(legacy, eventId, eventType, timestamp, correlationId);
    }

    private void assertHeaders(Message message, String eventId, String eventType,
                               String timestamp, String correlationId) {
        Map<String, Object> headers = message.getMessageProperties().getHeaders();
        assertThat(headers.get("eventId")).hasToString(eventId);
        assertThat(headers.get("eventType")).hasToString(eventType);
        assertThat(headers.get("timestamp")).hasToString(timestamp);
        assertThat(headers.get("correlationId")).hasToString(correlationId);
    }

    private long mongoJobCount(String targetRecordId, String analysisType) throws Exception {
        String script = "db.analysis_jobs.countDocuments({record_id: '" + targetRecordId
                + "', analysis_type: '" + analysisType + "'})";
        org.testcontainers.containers.Container.ExecResult result = MONGO.execInContainer(
                "mongosh", "--quiet", "--username", "ai", "--password", "ai_pass",
                "--authenticationDatabase", "admin", "ai_db", "--eval", script);
        assertThat(result.getExitCode())
                .withFailMessage("mongosh falhou: %s", result.getStderr())
                .isZero();
        Matcher matcher = Pattern.compile("(?m)^\\s*(\\d+)\\s*$").matcher(result.getStdout());
        long count = -1;
        while (matcher.find()) {
            count = Long.parseLong(matcher.group(1));
        }
        assertThat(count).withFailMessage("Contagem MongoDB inválida: %s", result.getStdout()).isNotNegative();
        return count;
    }

    private void emptyAndDeletePrescriptionsBucket() {
        s3Client.listObjectsV2(ListObjectsV2Request.builder().bucket(PRESCRIPTIONS_BUCKET).build())
                .contents()
                .forEach(object -> s3Client.deleteObject(DeleteObjectRequest.builder()
                        .bucket(PRESCRIPTIONS_BUCKET)
                        .key(object.key())
                        .build()));
        s3Client.deleteBucket(DeleteBucketRequest.builder().bucket(PRESCRIPTIONS_BUCKET).build());
    }

    private void awaitCondition(String description, Duration timeout, CheckedCondition condition) throws Exception {
        Instant deadline = Instant.now().plus(timeout);
        Throwable lastFailure = null;
        while (Instant.now().isBefore(deadline)) {
            try {
                if (condition.evaluate()) {
                    return;
                }
            } catch (Throwable failure) {
                lastFailure = failure;
            }
            Thread.sleep(250);
        }
        AssertionError timeoutFailure = new AssertionError("Tempo excedido aguardando: " + description);
        if (lastFailure != null) {
            timeoutFailure.initCause(lastFailure);
        }
        throw timeoutFailure;
    }

    /*
    private static Path locateRepositoryRoot() {
        Path candidate = Path.of("").toAbsolutePath().normalize();
        while (candidate != null) {
            if (Files.isDirectory(candidate.resolve("backend"))
                    && Files.isDirectory(candidate.resolve("backend-java"))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }
        return Path.of("").toAbsolutePath().normalize();
    }
    */

    private String token(String subject, String role) {
        try {
            String header = base64Url(objectMapper.writeValueAsBytes(Map.of("alg", "HS256", "typ", "JWT")));
            Instant now = Instant.now();
            String payload = base64Url(objectMapper.writeValueAsBytes(Map.of(
                    "sub", subject,
                    "role", role,
                    "sid", "ADMIN".equals(role) ? ADMIN_SESSION_ID : DOCTOR_SESSION_ID,
                    "iat", now.getEpochSecond(),
                    "exp", now.plus(1, ChronoUnit.HOURS).getEpochSecond())));
            String unsigned = header + "." + payload;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(JWT_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return unsigned + "." + base64Url(mac.doFinal(unsigned.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Não foi possível criar o JWT de teste", exception);
        }
    }

    private static String base64Url(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    @FunctionalInterface
    private interface CheckedCondition {
        boolean evaluate() throws Exception;
    }
}
