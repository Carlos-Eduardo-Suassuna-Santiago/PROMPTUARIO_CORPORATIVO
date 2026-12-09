package br.edu.ifrn.promptuario.modules.clinical.service;

import br.edu.ifrn.promptuario.modules.clinical.model.MedicalRecord;
import br.edu.ifrn.promptuario.modules.clinical.model.Prescription;
import br.edu.ifrn.promptuario.modules.clinical.repository.PrescriptionRepository;
import br.edu.ifrn.promptuario.modules.patient.model.Patient;
import br.edu.ifrn.promptuario.modules.patient.repository.PatientRepository;
import br.edu.ifrn.promptuario.shared.event.DomainEvent;
import br.edu.ifrn.promptuario.shared.messaging.EventPublisher;
import br.edu.ifrn.promptuario.shared.storage.S3StorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.thymeleaf.TemplateEngine;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PrescriptionPdfWorkerTest {

    @Mock PrescriptionRepository prescriptionRepository;
    @Mock PatientRepository patientRepository;
    @Mock S3StorageService storageService;
    @Mock EventPublisher eventPublisher;
    @Mock TemplateEngine templateEngine;

    @Test
    void generatesPdfStoresKeyAndPublishesDomainEvent() {
        String prescriptionId = "prescription-1";
        Patient patient = new Patient();
        patient.setId("patient-1");
        patient.setFullName("Maria da Silva");

        MedicalRecord record = new MedicalRecord();
        record.setId("record-1");

        Prescription prescription = new Prescription();
        prescription.setId(prescriptionId);
        prescription.setRecord(record);
        prescription.setPatientId(patient.getId());
        prescription.setDoctorId("doctor-1");
        prescription.setValidDays(30);

        when(prescriptionRepository.findById(prescriptionId)).thenReturn(Optional.of(prescription));
        when(patientRepository.findById(patient.getId())).thenReturn(Optional.of(patient));
        when(templateEngine.process(eq("prescription-template"), any())).thenReturn(
                "<html><body><h1>Prescription</h1><p>Patient</p></body></html>");
        when(prescriptionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        PrescriptionPdfWorker worker = new PrescriptionPdfWorker(new ObjectMapper(), templateEngine,
                prescriptionRepository, patientRepository, storageService, eventPublisher, "prescriptions-test");

        worker.generatePrescriptionPdf(prescriptionId);

        assertThat(prescription.getPdfS3Key()).isEqualTo("prescriptions/patient-1/prescription-1.pdf");
        assertThat(prescription.getPdfGeneratedAt()).isNotNull();
        ArgumentCaptor<byte[]> pdfCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(storageService).uploadFile(eq("prescriptions-test"), eq(prescription.getPdfS3Key()),
                pdfCaptor.capture(), eq("application/pdf"));
        assertThat(pdfCaptor.getValue()).startsWith(new byte[]{0x25, 0x50, 0x44, 0x46});

        ArgumentCaptor<DomainEvent> eventCaptor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(eventPublisher).publish(eq("domain.events"), eq("prescription.generated"), eventCaptor.capture());
        assertThat(eventCaptor.getValue().eventType()).isEqualTo("PrescriptionGenerated");
        assertThat(eventCaptor.getValue().correlationId()).isNotBlank();
    }

    @Test
    void rejectsUnknownPrescriptionWithoutTouchingStorage() {
        when(prescriptionRepository.findById("missing")).thenReturn(Optional.empty());
        PrescriptionPdfWorker worker = new PrescriptionPdfWorker(new ObjectMapper(), templateEngine,
                prescriptionRepository, patientRepository, storageService, eventPublisher, "prescriptions-test");

        assertThatThrownBy(() -> worker.generatePrescriptionPdf("missing"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Prescription not found: missing");
    }
}
