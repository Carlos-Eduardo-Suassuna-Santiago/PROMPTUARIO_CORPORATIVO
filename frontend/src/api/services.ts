import api from './client'
import type {
  AuthTokens, LoginRequest, User, UserCreate, UserUpdate, PaginatedResponse,
  Patient, PatientCreate, PatientSummary, Allergy, AllergyCreate,
  Vaccine, ContinuousMedication, PatientDocument,
  Appointment, AppointmentCreate,
  MedicalRecord, MedicalRecordCreate, Prescription, ExamRequest, MedicalCertificate,
  AnalysisJob, AnalysisType,
  ReportJob, ReportType, OutputFormat, DashboardSummary, DashboardPatientAppointments,
  AuditLogPage, AuditSummary, SuspiciousAuditActivity,
} from '@/types'

// ─── Auth ──────────────────────────────────────────────────────────────────
export const authApi = {
  login: (data: LoginRequest) =>
    api.post<AuthTokens>('/auth/login', data).then(r => r.data),

  logout: (refresh_token: string) =>
    api.post('/auth/logout', { refresh_token }),

  refresh: (refresh_token: string) =>
    api.post<AuthTokens>('/auth/refresh', { refresh_token }).then(r => r.data),

  changePassword: (current_password: string, new_password: string) =>
    api.post('/auth/change-password', { current_password, new_password }),

  requestPasswordReset: (email: string) =>
    api.post('/auth/password/reset', { email }),

  verifyTwoFactor: (email: string, code: string) =>
    api.post('/auth/2fa/verify', { email, code }),

  me: () => api.get<User>('/users/me').then(r => r.data),

  // OAuth — list linked accounts
  listOAuthAccounts: () =>
    api.get<{ accounts: Array<{ provider: string; email: string }> }>('/auth/oauth/accounts').then(r => r.data),

  // Password reset
  forgotPassword: (email: string) =>
    api.post<{ message: string; reset_token?: string }>('/auth/forgot-password', { email }).then(r => r.data),

  resetPassword: (token: string, new_password: string) =>
    api.post<{ message: string }>('/auth/reset-password', { token, new_password }).then(r => r.data),

  // Patient self-registration
  registerPatient: (data: {
    email: string
    password: string
    full_name: string
    cpf?: string
    date_of_birth?: string
    gender?: string
    phone?: string
  }) => api.post<User>('/auth/register-patient', data).then(r => r.data),
}

// ─── Users ─────────────────────────────────────────────────────────────────
export const usersApi = {
  list: (params?: { page?: number; size?: number; role?: string; is_active?: boolean }) =>
    api.get<PaginatedResponse<User>>('/users', { params }).then(r => r.data),

  get: (id: string) => api.get<User>(`/users/${id}`).then(r => r.data),

  create: (data: UserCreate) => api.post<User>('/users', data).then(r => r.data),

  update: (id: string, data: UserUpdate) =>
    api.put<User>(`/users/${id}`, data).then(r => r.data),

  assignRole: (id: string, role: string) =>
    api.put<User>(`/users/${id}/role`, { role }).then(r => r.data),

  deactivateUser: (userId: string, reason: string) =>
    api.delete(`/users/${userId}`, { data: { reason } }).then(r => r.data),

  reactivateUser: (userId: string) =>
    api.post(`/users/${userId}/reactivate`).then(r => r.data),

  // Doctors listing — accessible for patients
  listDoctors: () =>
    api.get<{ items: User[]; total: number }>('/users/doctors').then(r => r.data),

  appointmentProfessionals: (ids: string[], signal: AbortSignal) =>
    api.get<Pick<User, 'id' | 'full_name'>[]>('/users/appointment-professionals', {
      params: { ids: ids.join(',') }, signal,
    }).then(r => r.data),
}

// ─── Patients ───────────────────────────────────────────────────────────────
export const patientsApi = {
  list: (params?: { page?: number; size?: number; search?: string }) =>
    api.get<PaginatedResponse<Patient>>('/patients', { params }).then(r => r.data),

  get: (id: string) => api.get<Patient>(`/patients/${id}`).then(r => r.data),

  me: () => api.get<Patient>('/patients/me').then(r => r.data),

  summary: (id: string) =>
    api.get<PatientSummary>(`/patients/${id}/summary`).then(r => r.data),

  create: (data: PatientCreate) =>
    api.post<Patient>('/patients', data).then(r => r.data),

  update: (id: string, data: Partial<PatientCreate>) =>
    api.patch<Patient>(`/patients/${id}`, data).then(r => r.data),

  deactivate: (id: string) => api.delete(`/patients/${id}`),

  // Allergies
  listAllergies: (patientId: string) =>
    api.get<Allergy[]>(`/patients/${patientId}/allergies`).then(r => r.data),

  addAllergy: (patientId: string, data: AllergyCreate) =>
    api.post<Allergy>(`/patients/${patientId}/allergies`, data).then(r => r.data),

  deleteAllergy: (patientId: string, allergyId: string) =>
    api.delete(`/patients/${patientId}/allergies/${allergyId}`),

  // Vaccines
  listVaccines: (patientId: string) =>
    api.get<Vaccine[]>(`/patients/${patientId}/vaccines`).then(r => r.data),

  addVaccine: (patientId: string, data: Partial<Vaccine>) =>
    api.post<Vaccine>(`/patients/${patientId}/vaccines`, data).then(r => r.data),

  // Medications
  listMedications: (patientId: string, active_only = false) =>
    api.get<ContinuousMedication[]>(`/patients/${patientId}/medications`, {
      params: { activeOnly: active_only },
    }).then(r => r.data),

  addMedication: (patientId: string, data: { name: string; dosage: string; frequency: string; prescribing_doctor?: string; started_at?: string; notes?: string }) =>
    api.post<ContinuousMedication>(`/patients/${patientId}/medications`, data).then(r => r.data),

  deleteMedication: (patientId: string, medId: string) =>
    api.delete(`/patients/${patientId}/medications/${medId}`),

  listDocuments: (patientId: string) =>
    api.get<PatientDocument[]>(`/patients/${patientId}/documents`).then(r => r.data),

  uploadDocument: (patientId: string, file: File, title?: string, category?: string) => {
    const form = new FormData()
    form.append('file', file)
    if (title) form.append('title', title)
    if (category) form.append('category', category)
    return api.post<PatientDocument>(`/patients/${patientId}/documents/upload`, form, {
      headers: { 'Content-Type': 'multipart/form-data' },
    }).then(r => r.data)
  },
}

// ─── Appointments ───────────────────────────────────────────────────────────
export const appointmentsApi = {
  specialties: () => api.get<string[]>('/appointments/specialties').then(r => r.data),

  list: (params?: {
    page?: number; size?: number; patient_id?: string;
    doctor_id?: string; status?: string; from_date?: string; to_date?: string;
    patient_name?: string;
  }) => api.get<PaginatedResponse<Appointment>>('/appointments', { params: {
    page: params?.page, size: params?.size, patientId: params?.patient_id,
    doctorId: params?.doctor_id, status: params?.status,
    fromDate: params?.from_date, toDate: params?.to_date,
    patientName: params?.patient_name,
  }}).then(r => r.data),

  get: (id: string) => api.get<Appointment>(`/appointments/${id}`).then(r => r.data),

  create: (data: AppointmentCreate) =>
    api.post<Appointment>('/appointments', data).then(r => r.data),

  cancel: (id: string, reason: string) =>
    api.patch<Appointment>(`/appointments/${id}/cancel`, { reason }).then(r => r.data),

  confirm: (id: string) =>
    api.patch<Appointment>(`/appointments/${id}/confirm`).then(r => r.data),

  complete: (id: string) =>
    api.patch<Appointment>(`/appointments/${id}/complete`).then(r => r.data),
}

// ─── Medical Records ────────────────────────────────────────────────────────
export const recordsApi = {
  list: (params?: { page?: number; size?: number }) =>
    api.get<{ items: MedicalRecord[]; total: number; page: number; size: number }>(
      '/records', { params }
    ).then(r => r.data),

  listByPatient: (patientId: string, params?: { page?: number; size?: number }) =>
    api.get<{ items: MedicalRecord[]; total: number; page: number; size: number }>(
      `/records/patient/${patientId}`,
      { params: { ...params, t: Date.now() } }
    ).then(r => r.data),

  get: (id: string) => api.get<MedicalRecord>(`/records/${id}`).then(r => r.data),

  create: (data: MedicalRecordCreate) =>
    api.post<MedicalRecord>('/records', data).then(r => r.data),

  update: (id: string, data: Partial<MedicalRecordCreate>) =>
    api.patch<MedicalRecord>(`/records/${id}`, data).then(r => r.data),

  // Prescriptions
  createPrescription: (recordId: string, data: {
    medications: Array<{ name: string; dosage: string; frequency: string; duration_days: number; instructions?: string }>
    instructions?: string; valid_days?: number
  }) => api.post<Prescription>(`/records/${recordId}/prescriptions`, data).then(r => r.data),

  downloadPrescription: (recordId: string, prescriptionId: string) =>
    api.get<{ download_url: string }>(`/records/${recordId}/prescriptions/${prescriptionId}/pdf`).then(r => r.data),

  // Certificates
  createCertificate: (recordId: string, data: { reason: string; days_off: number; start_date: string; notes?: string }) =>
    api.post<MedicalCertificate>(`/records/${recordId}/certificates`, data).then(r => r.data),

  downloadCertificate: (recordId: string, certificateId: string) =>
    api.get<{ download_url: string }>(`/records/${recordId}/certificates/${certificateId}/pdf`).then(r => r.data),

  // Exams
  createExam: (recordId: string, data: { exam_type: string; urgency: string; instructions?: string }) =>
    api.post<ExamRequest>(`/records/${recordId}/exams`, data).then(r => r.data),

  recordResult: (recordId: string, examId: string, data: { result: string; result_date?: string }) =>
    api.put<ExamRequest>(`/records/${recordId}/exams/${examId}/result`, data).then(r => r.data),
}

// ─── AI ─────────────────────────────────────────────────────────────────────
export const aiApi = {
  analyze: (data: { analysis_type: AnalysisType; patient_id: string; record_id?: string; context?: object }) =>
    api.post<{ job_id: string; status: string }>('/ai/analyze', data).then(r => r.data),

  getJob: (jobId: string) => api.get<AnalysisJob>(`/ai/jobs/${jobId}`).then(r => r.data),

  listByRecord: (recordId: string) =>
    api.get<{ items: AnalysisJob[]; total: number }>(`/ai/records/${recordId}/analyses`).then(r => r.data),
}

// ─── Reports ────────────────────────────────────────────────────────────────
export const reportsApi = {
  consultations: (params?: { from_date?: string; to_date?: string }) =>
    api.get('/reports/consultations', { params }).then(r => r.data),

  patients: (params?: { from_date?: string; to_date?: string }) =>
    api.get('/reports/patients', { params }).then(r => r.data),

  doctors: (params?: { doctor_id?: string; from_date?: string; to_date?: string }) =>
    api.get('/reports/doctors', { params }).then(r => r.data),

  requestExport: (data: { report_type: ReportType; output_format: OutputFormat; parameters?: object }) =>
    api.post<{ job_id: string; status: string }>('/reports/export', data).then(r => r.data),

  getExportJob: (jobId: string) =>
    api.get<ReportJob>(`/reports/export/${jobId}`).then(r => r.data),

  downloadExport: (jobId: string) =>
    api.get(`/reports/export/${jobId}/download`),
}

export const dashboardApi = {
  summary: (signal: AbortSignal) =>
    api.get<DashboardSummary>('/dashboard/summary', { signal }).then(r => r.data),

  patientAppointments: (signal: AbortSignal) =>
    api.get<DashboardPatientAppointments>('/dashboard/my-appointments', { signal }).then(r => r.data),
}

// ─── Audit ──────────────────────────────────────────────────────────────────

export const auditApi = {
  logs: (params?: {
    service?: string; table_name?: string; operation?: string;
    user_id?: string; record_id?: string; session_id?: string;
    from_date?: string; to_date?: string;
    page?: number; size?: number;
  }) => api.get<AuditLogPage>(
    '/audit/logs', { params }
  ).then(r => r.data),

  exportLogs: async (params?: {
    service?: string; table_name?: string; operation?: string;
    user_id?: string; record_id?: string; session_id?: string;
    from_date?: string; to_date?: string;
  }) => {
    const response = await api.get('/audit/export', { params, responseType: 'blob' })
    const url = window.URL.createObjectURL(new Blob([response.data]))
    const link = document.createElement('a')
    link.href = url
    link.setAttribute('download', `audit_report_${new Date().toISOString().slice(0, 10)}.csv`)
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
  },

  summary: (params?: { from_date?: string; to_date?: string }) =>
    api.get<AuditSummary>('/audit/summary', { params }).then(r => r.data),

  suspicious: () =>
    api.get<SuspiciousAuditActivity>('/audit/suspicious').then(r => r.data),

  session: (sessionId: string) =>
    api.get<import('@/types').AuditSessionDetails>(`/audit/sessions/${encodeURIComponent(sessionId)}`).then(r => r.data),
}
