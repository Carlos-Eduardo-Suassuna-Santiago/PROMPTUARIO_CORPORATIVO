// ─── Auth ──────────────────────────────────────────────────────────────────

export type Role = 'ADMIN' | 'DOCTOR' | 'ATTENDANT' | 'PATIENT'

export interface TokenPayload {
  sub: string
  role: Role
  email: string
  exp: number
  iat: number
  type: 'access' | 'refresh'
  sid: string
  jti: string
}

export interface AuthTokens {
  access_token: string
  refresh_token: string
  token_type: string
  expires_in: number
  session_id: string
}

export interface LoginRequest {
  email: string
  password: string
}

// ─── Users ─────────────────────────────────────────────────────────────────

export interface User {
  id: string
  email: string
  full_name: string
  role: Role
  is_active: boolean
  created_at: string
  updated_at: string
}

export interface UserCreate {
  email: string
  password: string
  full_name: string
  role: Role
}

export interface UserUpdate {
  full_name?: string
  email?: string
}

export interface PaginatedResponse<T> {
  items: T[]
  total: number
  page: number
  size: number
}

// ─── Patients ───────────────────────────────────────────────────────────────

export interface Patient {
  id: string
  user_id: string
  full_name: string
  cpf: string | null
  date_of_birth: string | null
  gender: 'M' | 'F' | 'OTHER' | null
  blood_type: string | null
  phone: string | null
  email: string | null
  street: string | null
  city: string | null
  state: string | null
  zip_code: string | null
  emergency_name: string | null
  emergency_phone: string | null
  emergency_relation: string | null
  notes: string | null
  active: boolean
  created_at: string
  updated_at: string
}

export interface PatientSummary extends Patient {
  allergies: Allergy[]
  medications: ContinuousMedication[]
}

export interface PatientCreate {
  user_id: string
  full_name: string
  cpf?: string
  date_of_birth?: string
  gender?: 'M' | 'F' | 'OTHER'
  blood_type?: string
  phone?: string
  email?: string
  street?: string
  city?: string
  state?: string
  zip_code?: string
  emergency_name?: string
  emergency_phone?: string
  emergency_relation?: string
  notes?: string
}

export interface Allergy {
  id: string
  patient_id: string
  substance: string
  severity: 'MILD' | 'MODERATE' | 'SEVERE'
  reaction_type: string | null
  notes: string | null
  created_at: string
}

export interface AllergyCreate {
  substance: string
  severity: 'MILD' | 'MODERATE' | 'SEVERE'
  reaction_type?: string
  notes?: string
}

export interface Vaccine {
  id: string
  patient_id: string
  name: string
  dose: string | null
  applied_at: string | null
  next_dose_at: string | null
  notes: string | null
  created_at: string
}

export interface VaccineCreate {
  name: string
  dose?: string
  applied_at?: string
  next_dose_at?: string
  notes?: string
}

export interface ContinuousMedication {
  id: string
  patient_id: string
  name: string
  dosage: string
  frequency: string
  prescribing_doctor: string | null
  started_at: string | null
  ended_at: string | null
  end_reason: string | null
  active: boolean
  version: number
  notes: string | null
  created_at: string
  updated_at: string
}

export interface PatientDocument {
  id: string
  patient_id: string
  document_type: string
  file_name: string
  file_size: number
  mime_type: string
  file_hash: string
  description: string | null
  uploaded_by: string
  active: boolean
  created_at: string
  updated_at: string
}

// ─── Appointments ───────────────────────────────────────────────────────────

export type AppointmentType = 'CONSULTATION' | 'RETURN' | 'EXAM' | 'URGENT'
export type AppointmentStatus = 'SCHEDULED' | 'CONFIRMED' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW'

export interface Appointment {
  id: string
  patient_id: string
  patient_name?: string | null
  doctor_id: string
  scheduled_at: string
  appointment_type: AppointmentType
  specialty: string | null
  status: AppointmentStatus
  cancellation_reason: string | null
  notes: string | null
  created_at: string
}

export interface AppointmentCreate {
  patient_id?: string  // Auto-atribuído pelo backend quando perfil for PATIENT
  doctor_id: string
  scheduled_at: string
  appointment_type: AppointmentType
  specialty?: string
  notes?: string
  slot_id?: string
}

// ─── Medical Records ────────────────────────────────────────────────────────

export interface RecordHistory {
  id: string
  record_id: string
  changed_by: string
  change_type: string
  snapshot: Record<string, unknown>
  created_at: string
}

export interface MedicalCertificate {
  id: string
  record_id: string
  patient_id: string
  doctor_id: string
  reason: string
  days_off: number
  start_date: string
  notes?: string
  pdf_s3_key?: string
  pdf_generated_at?: string
  signature_hash?: string
  signed_by?: string
  signed_at?: string
  created_at: string
}

export interface MedicalRecord {
  id: string
  appointment_id: string
  patient_id: string
  patient_name?: string
  doctor_id: string
  chief_complaint: string
  anamnesis: string | null
  physical_exam: string | null
  diagnosis: string | null
  diagnosis_codes: string[]
  treatment_plan: string | null
  observations: string | null
  rich_notes?: Record<string, unknown>
  signature_hash?: string
  signed_by?: string
  signed_at?: string
  ai_analysis_id: string | null
  prescriptions: Prescription[]
  exam_requests: ExamRequest[]
  certificates: MedicalCertificate[]
  history: RecordHistory[]
  created_at: string
  updated_at: string
}

export interface MedicalRecordCreate {
  appointment_id: string
  patient_id: string
  chief_complaint: string
  anamnesis?: string
  physical_exam?: string
  diagnosis?: string
  diagnosis_codes?: string[]
  treatment_plan?: string
  observations?: string
}

export interface Prescription {
  id: string
  record_id: string
  patient_id: string
  doctor_id: string
  medications: MedicationItem[]
  instructions: string | null
  valid_days: number
  pdf_s3_key: string | null
  created_at: string
}

export interface MedicationItem {
  name: string
  dosage: string
  frequency: string
  duration_days: number
  instructions?: string
}

export interface ExamRequest {
  id: string
  record_id: string
  patient_id: string
  doctor_id: string
  exam_type: string
  urgency: 'ROUTINE' | 'URGENT' | 'EMERGENCY'
  instructions: string | null
  result: string | null
  result_date: string | null
  created_at: string
}

// ─── AI ─────────────────────────────────────────────────────────────────────

export type AnalysisType = 'DRUG_INTERACTION_CHECK' | 'SYMPTOM_ANALYSIS' | 'CLINICAL_SUMMARY'
export type JobStatus = 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED'

export interface AnalysisJob {
  id: string
  analysis_type: AnalysisType
  patient_id: string
  record_id: string | null
  status: JobStatus
  risk_level: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL' | null
  result: Record<string, unknown> | null
  model_version: string
  created_at: string
  completed_at: string | null
}

// ─── Reports ────────────────────────────────────────────────────────────────

export type ReportType = 'CONSULTATIONS' | 'PATIENTS' | 'DOCTORS' | 'PRESCRIPTIONS' | 'FULL_SYSTEM'
export type OutputFormat = 'JSON' | 'CSV' | 'PDF' | 'XLSX'

export interface ReportJob {
  id: string
  report_type: ReportType
  status: JobStatus
  output_format: OutputFormat
  row_count: number
  s3_key: string | null
  result_data: unknown | null
  error_message: string | null
  created_at: string
  completed_at: string | null
}

export interface DashboardSummary {
  consultations_today: number
  new_patients_this_month: number
  cancellations_today: number
  medical_records_total: number
  consultations_growth: number | null
  new_patients_growth: number | null
  weekly_consultations: { date: string; consultations: number }[]
  specialties: { name: string; value: number }[]
  upcoming_appointments: DashboardUpcomingAppointment[]
  as_of: string
  time_zone: string
}

export type DashboardAppointment = Pick<Appointment, 'id' | 'scheduled_at' | 'appointment_type' | 'specialty' | 'status'>

export type DashboardUpcomingAppointment = DashboardAppointment & {
  patient_name: string
  doctor_id: string
}

export interface DashboardPatientAppointments {
  time_zone: string
  items: DashboardAppointment[]
}

// ─── Audit ──────────────────────────────────────────────────────────────────

export interface AuditLogEntry {
  id: string
  service_name: string
  table_name: string
  operation: string
  record_id: string | null
  session_id: string | null
  user_id: string | null
  user_role: string | null
  user_email: string | null
  ip_address: string | null
  request_id: string | null
  correlation_id: string | null
  timestamp: string
}

export interface AuditLogPage {
  items: AuditLogEntry[]
  total: number
  page: number
  size: number
}

export interface AuditSessionDetails {
  id: string
  user_id: string
  user_email: string
  user_name: string
  started_at: string
  last_activity_at: string
  ended_at: string | null
  expires_at: string
  status: 'ACTIVE' | 'ENDED' | 'EXPIRED' | 'REVOKED'
  ip_address: string | null
  user_agent: string | null
  closure_reason: string | null
  organization_id: string | null
  operation_count: number
  services: string[]
  activities: AuditLogEntry[]
}

export interface AuditSummary {
  period: { from: string; to: string }
  total: number
  by_operation: Record<string, number>
  by_service: Record<string, number>
  by_table: Record<string, number>
}

export interface AuditAlert {
  type: string
  severity: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL'
  service: string
  user_id: string | null
  user_email: string | null
  count: number
  period_hour: string | null
}

export interface SuspiciousAuditActivity {
  alerts: AuditAlert[]
  total_alerts: number
  period_days: number
  generated_at: string
}

// ─── API Errors ─────────────────────────────────────────────────────────────

export interface ApiError {
  detail: string
  status?: number
}
