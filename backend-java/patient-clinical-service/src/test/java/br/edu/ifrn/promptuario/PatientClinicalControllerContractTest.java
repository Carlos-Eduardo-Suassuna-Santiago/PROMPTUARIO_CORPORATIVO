package br.edu.ifrn.promptuario;

import br.edu.ifrn.promptuario.modules.clinical.controller.AppointmentController;
import br.edu.ifrn.promptuario.modules.clinical.controller.DoctorScheduleController;
import br.edu.ifrn.promptuario.modules.clinical.controller.MedicalRecordController;
import br.edu.ifrn.promptuario.modules.patient.controller.PatientController;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class PatientClinicalControllerContractTest {

    @Test
    void patientEndpointsExposeExpectedRoles() throws Exception {
        assertThat(preAuthorize(PatientController.class, "create")).contains("ADMIN", "ATTENDANT");
        assertThat(preAuthorize(PatientController.class, "anonymize")).contains("ADMIN");
        assertThat(preAuthorize(PatientController.class, "upload")).contains("ADMIN", "DOCTOR", "ATTENDANT");
    }

    @Test
    void clinicalEndpointsKeepPublicSlotsAndProtectedMutations() {
        assertThat(preAuthorize(DoctorScheduleController.class, "available")).isEqualTo("permitAll()");
        assertThat(preAuthorize(DoctorScheduleController.class, "create")).contains("ADMIN", "DOCTOR");
        assertThat(preAuthorize(AppointmentController.class, "complete")).contains("ADMIN", "DOCTOR");
        assertThat(preAuthorize(AppointmentController.class, "cancel")).contains("ADMIN", "DOCTOR", "PATIENT");
    }

    @Test
    void controllerMappingsContainImplementedHistoryAndPdfRoutes() {
        assertThat(hasMapping(MedicalRecordController.class, GetMapping.class, "/patient/{patientId}")).isTrue();
        assertThat(hasMapping(MedicalRecordController.class, GetMapping.class,
                "/{recordId}/prescriptions/{prescriptionId}/pdf")).isTrue();
        assertThat(hasMapping(MedicalRecordController.class, GetMapping.class,
                "/{recordId}/certificates/{certificateId}/pdf")).isTrue();
        assertThat(hasMapping(PatientController.class, PostMapping.class, "/{id}/documents/upload")).isTrue();
        assertThat(hasMapping(PatientController.class, DeleteMapping.class, "/{id}")).isTrue();
    }

    private static String preAuthorize(Class<?> type, String methodName) {
        return Arrays.stream(type.getDeclaredMethods())
                .filter(method -> method.getName().equals(methodName))
                .map(method -> method.getAnnotation(PreAuthorize.class))
                .filter(annotation -> annotation != null)
                .map(PreAuthorize::value)
                .findFirst()
                .orElseThrow();
    }

    private static boolean hasMapping(Class<?> type, Class<?> annotationType, String path) {
        return Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> {
            var annotation = method.getAnnotation((Class) annotationType);
            if (annotation == null) return false;
            try {
                String[] paths = (String[]) annotationType.getMethod("value").invoke(annotation);
                return Arrays.asList(paths).contains(path);
            } catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }
        });
    }
}
