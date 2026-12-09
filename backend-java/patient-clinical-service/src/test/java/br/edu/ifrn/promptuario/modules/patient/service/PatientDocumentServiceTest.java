package br.edu.ifrn.promptuario.modules.patient.service;

import br.edu.ifrn.promptuario.modules.patient.model.Patient;
import br.edu.ifrn.promptuario.modules.patient.repository.PatientDocumentRepository;
import br.edu.ifrn.promptuario.modules.patient.repository.PatientRepository;
import br.edu.ifrn.promptuario.shared.storage.S3StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatientDocumentServiceTest {

    @Mock PatientRepository patientRepository;
    @Mock PatientDocumentRepository documentRepository;
    @Mock S3StorageService storageService;

    private PatientDocumentService service;

    @BeforeEach
    void setUp() {
        service = new PatientDocumentService(patientRepository, documentRepository, storageService,
                1024, "patient-documents-test");
    }

    @Test
    void rejectsEmptyFileBeforeAccessingPatientOrStorage() {
        MockMultipartFile file = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);

        assertThatThrownBy(() -> service.uploadPatientDocument("patient-1", file, null, null, "doctor-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Document file is required");

        verifyNoInteractions(patientRepository, storageService, documentRepository);
    }

    @Test
    void rejectsUnsupportedMimeTypeAndOversizedFile() {
        MockMultipartFile executable = new MockMultipartFile("file", "malware.exe",
                "application/x-msdownload", new byte[]{1, 2, 3});
        MockMultipartFile oversized = new MockMultipartFile("file", "large.pdf",
                "application/pdf", new byte[1025]);

        assertThatThrownBy(() -> service.uploadPatientDocument("patient-1", executable, null, null, "doctor-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Only PDF");
        assertThatThrownBy(() -> service.uploadPatientDocument("patient-1", oversized, null, null, "doctor-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maximum allowed size");

        verifyNoInteractions(patientRepository, storageService, documentRepository);
    }

    @Test
    void storesSanitizedMetadataHashAndObjectForAllowedPdf() {
        Patient patient = new Patient();
        patient.setId("patient-1");
        when(patientRepository.findById("patient-1")).thenReturn(Optional.of(patient));
        when(documentRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        byte[] content = "pdf-content".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "../laudo final.pdf",
                "application/pdf", content);

        var response = service.uploadPatientDocument("patient-1", file, "Laudo", "medical", "doctor-1");

        assertThat(response.patientId()).isEqualTo("patient-1");
        assertThat(response.fileName()).isEqualTo("laudo_final.pdf");
        assertThat(response.mimeType()).isEqualTo("application/pdf");
        assertThat(response.fileHash()).hasSize(64);
        assertThat(response.description()).isEqualTo("Laudo [medical]");
        assertThat(response.uploadedBy()).isEqualTo("doctor-1");

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(storageService).uploadFile(eq("patient-documents-test"), keyCaptor.capture(),
                eq(content), eq("application/pdf"));
        assertThat(keyCaptor.getValue()).startsWith("patients/patient-1/").endsWith("_laudo_final.pdf");
        verify(documentRepository).save(any());
    }

    @Test
    void deletesUploadedObjectWhenDatabaseSaveFails() {
        Patient patient = new Patient();
        patient.setId("patient-1");
        when(patientRepository.findById("patient-1")).thenReturn(Optional.of(patient));
        when(documentRepository.save(any())).thenThrow(new IllegalStateException("database unavailable"));
        MockMultipartFile file = new MockMultipartFile("file", "report.png", "image/png", new byte[]{1, 2});

        assertThatThrownBy(() -> service.uploadPatientDocument("patient-1", file, null, "identity", "doctor-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("database unavailable");

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(storageService).uploadFile(eq("patient-documents-test"), keyCaptor.capture(), any(), eq("image/png"));
        verify(storageService).deleteFile(eq("patient-documents-test"), eq(keyCaptor.getValue()));
    }
}
