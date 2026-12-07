# STATUS GERAL DO SISTEMA PROMPTUARIO

> **Referência vigente:** este status deve ser lido contra `backend-java/docker-compose.yml`, os módulos em `backend-java/` e `.github/workflows/`. A stack atual é híbrida: Gateway, IAM, Patient-Clinical, Reporting e Backup em Spring Boot/Java 21; AI em Python/FastAPI; Patient e Clinical unificados em `patient-clinical-service` (`8002`). Clinical `8003`, Celery, Loki e Alertmanager não são componentes ativos do Compose atual.

**Data da revisão:** 05 de dezembro de 2026
**Versão:** 2.0.0
**Status Geral:** 🟢 **Operacional**, com arquitetura Java/Python híbrida

---

## 📊 Resumo Executivo

| Métrica | Status | Detalhes |
|---------|--------|----------|
| **Serviços Implementados** | ✅ | Gateway, IAM, Patient-Clinical, AI, Reporting e Backup |
| **Endpoints Implementados** | ✅ 45+ | Core funcional em todos os serviços |
| **Modelos de Dados** | ✅ 95% | Schemas definidos e persistidos |
| **Integração de Eventos** | ✅ 90% | RabbitMQ, publicadores, consumidores, DLX |
| **Autenticação/Autorização** | ✅ 100% | JWT, RBAC, refresh tokens, OAuth2 Google, 2FA |
| **Observabilidade** | ✅ | Prometheus, Grafana, Jaeger e OTEL Collector |
| **CI/CD Pipeline** | ✅ | GitHub Actions para backend-java, build Docker e deploy |
| **Frontend** | ✅ 95% | React 18 + TypeScript + Tailwind, 15+ páginas |
| **Testes Unitários** | 🟡 50% | Smoke tests OK + unit tests em progresso |
| **Documentação Técnica** | ✅ 95% | 17+ arquivos de documentação |
| **Docker Compose** | ✅ | Stack principal em `backend-java/docker-compose.yml` |

**Cobertura Funcional:**
- ✅ **Autenticação:** 100% pronta (inclui OAuth2 Google, 2FA, reset de senha)
- ✅ **Gestão de Usuários:** 100% pronta (RBAC com 4 roles + CRUD completo)
- ✅ **Gestão de Pacientes:** 90% (CRUD + alergias/vacinas/medicações + LGPD)
- ✅ **Agendamentos:** 95% (criar, listar, cancelar, slots, schedule)
- ✅ **Prontuários:** 90% (criar, atualizar, histórico de auditoria imutável)
- 🟡 **Prescrições:** criação e geração de PDF com worker interno Spring AMQP
- 🟡 **Análise com IA:** 80% (endpoints OK, integração com LLM OpenAI)
- ✅ **Relatórios:** job management e exportações implementadas no Reporting Spring Boot
- ✅ **Observabilidade:** métricas Prometheus, dashboards Grafana e tracing Jaeger/OTEL
- ✅ **CI/CD:** 100% (GitHub Actions com lint, testes, build Docker e deploy)
- ✅ **Frontend:** 95% (15+ páginas, lazy loading, RBAC por rota, testes E2E)

---

## 🏗️ ARQUITETURA IMPLEMENTADA

### Topologia de Serviços

```
┌─────────────────┐
│   Cliente Web   │
│ (Frontend React)│
└────────┬────────┘
         │ HTTPS
    ┌────v────────────────────────────────────────────┐
    │   API GATEWAY (Spring Cloud Gateway :8000)       │
    │ - JWT Validation (RS256/HS256)                   │
    │ - Rate Limiting (Redis: 300/min auth, 30/min anon│
    │ - Circuit Breaker (3 falhas → open 30s)         │
    │ - Cache GET (TTL 60s, Gzip)                     │
    │ - Service Routing com X-User-Id/Role/Email       │
    │ - Health Aggregation (todos os serviços)         │
    │ - Prometheus Metrics + Resilience Metrics        │
    └─┬──────────────────────────────────────────────┬─┘
      │                                              │
   ┌──v────────┐  ┌────────────┐  ┌────v────────┐
   │ IAM Svc   │  │ Patient    │  │  Clinical   │
   │ (:8001)   │  │ Service    │  │  Service    │
   │ FastAPI   │  │ (:8002)    │  │ (:8003)     │
   └────┬───────┘  └────┬───────┘  └─────┬──────┘
        │               │                │
   ┌────v────┐     ┌────v──────┐    ┌───v────┐
   │ IAM DB  │     │ Patient   │    │Clinical│
   │PostgreSQL│    │ DB       │    │  DB    │
   │(iam_db) │     │PostgreSQL │    │PostgreSQL
   └─────────┘     │(patient) │    │(clinical)
                   └──────────┘    └────────┘
                               
   ┌────────────┐  ┌──────────────┐  ┌─────────────┐
   │  AI Service│  │  Reporting   │  │  Observ.   │
   │ (:8004)    │  │  Service     │  │  Stack     │
   │ FastAPI    │  │ (:8005)      │  │            │
   │ MongoDB    │  │ FastAPI      │  │ - Prometheus│
   └──────┬─────┘  │ + Celery     │  │ - Grafana   │
          │        └──────┬───────┘  │ - Loki      │
          │               │          │ - Jaeger    │
   ┌──────v──────┐ ┌─────v──────┐  │ - OTEL      │
   │ MongoDB     │ │ PostgreSQL │  │ - Alertmgr  │
   │ (ai_db)     │ │ (reporting)│  └─────────────┘
   └─────────────┘ └────────────┘

┌────────────────────────────────────────┐
│      Message Bus (RabbitMQ 3.13)       │
│  Topic Exchanges:                      │
│  - promptuario.iam                     │
│  - promptuario.patient                 │
│  - promptuario.clinical                │
│  - promptuario.ai                      │
│  - promptuario.reporting               │
│  - promptuario.dlx (Dead Letter Queue) │
└────────────────────────────────────────┘

┌────────────────────────────────────────┐
│      Cache & Session (Redis 7)         │
│  - JWT Blacklist                       │
│  - Rate Limiting                       │
│  - Cache GET (TTL 60s)                 │
│  - Celery Broker (DB 1, 2, 3)          │
└────────────────────────────────────────┘

┌────────────────────────────────────────┐
│    Object Storage (MinIO - S3 Compat)  │
│  - Prescription PDFs                   │
│  - Medical Documents                   │
│  - Report Exports (CSV/PDF/JSON)       │
│  - Backups automáticos                 │
└────────────────────────────────────────┘
```

---

## 🔍 ANÁLISE DETALHADA POR SERVIÇO

---

### 1. 🔐 IAM SERVICE (Identity & Access Management)

**Status:** ✅ **98% IMPLEMENTADO**

#### Implementado ✅
- [x] Autenticação via email/senha
- [x] Geração de JWT (access_token + refresh_token)
- [x] Refresh token com rotação automática
- [x] Logout com revogação de tokens (blacklist Redis)
- [x] RBAC com 4 roles: ADMIN, DOCTOR, ATTENDANT, PATIENT
- [x] CRUD de usuários (ADMIN) com paginação e filtros
- [x] Mudança de senha
- [x] Desativação de usuário (LGPD soft delete)
- [x] Seeding de ADMIN inicial automático
- [x] Validação de email (EmailStr) e força de senha
- [x] Eventos: UserCreated, UserDeactivated, UserUpdated
- [x] Middleware de autenticação compartilhado
- [x] **OAuth2 Google** (login social via google)
- [x] **Forgot/Reset Password** com email (Mailpit SMTP para dev)
- [x] **2FA (Two-Factor Authentication)** — TOTP
- [x] **Modelo OAuthAccount** (vincula contas sociais)
- [x] **Modelo PasswordResetToken** (reset de senha com expiry)

**Endpoints Implementados:**
```
POST   /api/v1/auth/login                → 200 | 401 | 403
POST   /api/v1/auth/refresh              → 200 | 401
POST   /api/v1/auth/logout               → 204 | 401
POST   /api/v1/auth/change-password      → 204 | 400 | 404
POST   /api/v1/auth/forgot-password      → 202
POST   /api/v1/auth/reset-password       → 200 | 400
POST   /api/v1/auth/register-patient     → 201
POST   /api/v1/auth/2fa/enable           → 200
POST   /api/v1/auth/2fa/verify           → 200 | 401
GET    /api/v1/auth/oauth/google          → redirect
GET    /api/v1/auth/oauth/callback        → callback handler
POST   /api/v1/users                     → 201 | 409
GET    /api/v1/users                     → 200 (lista paginada)
GET    /api/v1/users/{id}                → 200 | 404
PATCH  /api/v1/users/{id}                → 200 | 404 | 409
DELETE /api/v1/users/{id}                → 204 | 404
```

**Banco de Dados (PostgreSQL - iam_db):**
- `users` table: 10 campos + índices
- `refresh_tokens` table: 5 campos + índices
- `oauth_accounts` table: vincula contas OAuth
- `password_reset_tokens` table: tokens com expiry

**Faltando/Incompleto ❌**
- [ ] Auditoria detalhada de login/logout (logs estruturados já existem)
- [ ] Integração com mais providers OAuth (GitHub, Apple)

**Score:** 98/100

---

### 2. 👥 PATIENT SERVICE (Gestão de Pacientes)

**Status:** ✅ **90% IMPLEMENTADO**

#### Implementado ✅
- [x] CRUD de pacientes (Create, Read, Update)
- [x] Listagem com busca (nome, CPF, telefone)
- [x] Validação de CPF único
- [x] Dados demográficos completos (endereço, contato emergencial)
- [x] Relacionamento com usuário (user_id)
- [x] CRUD de alergias (criar, listar, deletar) com severidade
- [x] CRUD de vacinas com calendário (data aplicada, próxima dose)
- [x] CRUD de medicações contínuas
- [x] Deativação de paciente (soft delete)
- [x] Anonimização de paciente (LGPD - direito ao esquecimento)
- [x] Resumo do paciente (read-model leve)
- [x] Eventos: PatientCreatedEvent, PatientUpdatedEvent, AllergyAddedEvent
- [x] Consumidor de UserDeactivatedEvent (auto-deactivate paciente)

**Endpoints Implementados:**
```
GET    /api/v1/patients                   → 200 (lista paginada)
POST   /api/v1/patients                   → 201 | 409 (CPF duplicado)
GET    /api/v1/patients/me                → 200 | 404
GET    /api/v1/patients/{id}              → 200 | 404
GET    /api/v1/patients/{id}/summary      → 200 (read-model leve)
PUT    /api/v1/patients/{id}              → 200 | 403
DELETE /api/v1/patients/{id}              → 204 (anonimização)

GET    /api/v1/patients/{id}/allergies    → 200
POST   /api/v1/patients/{id}/allergies    → 201 | 404
DELETE /api/v1/patients/{id}/allergies/{aid} → 204

GET    /api/v1/patients/{id}/vaccines     → 200
POST   /api/v1/patients/{id}/vaccines     → 201
DELETE /api/v1/patients/{id}/vaccines/{vid} → 204

GET    /api/v1/patients/{id}/medications  → 200
POST   /api/v1/patients/{id}/medications  → 201
DELETE /api/v1/patients/{id}/medications/{mid} → 204
```

**Faltando/Incompleto ❌**
- [ ] Upload de documentos (foto, documento de identidade)
- [ ] Histórico completo de medicações (apenas ativa)

**Score:** 90/100

---

### 3. 🏥 CLINICAL SERVICE (Workflows Clínicos)

**Status:** ✅ **90% IMPLEMENTADO**

#### Implementado ✅
- [x] Criação de agenda de médico (slots de atendimento)
- [x] Listagem de slots disponíveis
- [x] CRUD de agendamentos (create, list, cancel)
- [x] Validação de conflito de horário
- [x] Estados: SCHEDULED, CONFIRMED, COMPLETED, CANCELLED, NO_SHOW
- [x] Cancelamento com política de 24h para pacientes
- [x] CRUD de prontuários médicos com histórico imutável (snapshot JSON)
- [x] Auditoria com trail completo (MedicalRecordHistory)
- [x] Criação de prescrições com medicamentos JSON
- [x] Criação de solicitações de exame (ROUTINE, URGENT, EMERGENCY)
- [x] Projeção local de paciente (read-model denormalizado)
- [x] Eventos: AppointmentCreated, AppointmentCancelled, MedicalRecordCreated, PrescriptionGenerated
- [x] Consumidor de PatientCreatedEvent e PatientUpdatedEvent
- [x] Auto-cancelamento de consultas quando usuário desativado
- [x] **Worker Celery para geração de PDF de prescrição**
- [x] **Upload para MinIO (S3) de prescrições**

**Endpoints Implementados:**
```
GET    /api/v1/appointments                    → 200
POST   /api/v1/appointments                    → 201 | 409
GET    /api/v1/appointments/{id}               → 200
PUT    /api/v1/appointments/{id}/cancel        → 200 | 422
PUT    /api/v1/appointments/{id}/complete      → 200

GET    /api/v1/schedules                       → 200
POST   /api/v1/schedules                       → 201
GET    /api/v1/schedules/{doctorId}/available-slots → 200

POST   /api/v1/records                         → 201 | 404 | 409
GET    /api/v1/records/{id}                    → 200 | 404
PATCH  /api/v1/records/{id}                   → 200
GET    /api/v1/records/{id}/history            → 200

POST   /api/v1/records/{recordId}/prescriptions → 201
GET    /api/v1/prescriptions/{id}              → 200

POST   /api/v1/records/{recordId}/exams        → 201
GET    /api/v1/exams/{id}                      → 200
PATCH  /api/v1/exams/{id}/result               → 200
```

**Faltando/Incompleto ❌**
- [ ] Notas do prontuário com formatação rich text
- [ ] Assinatura digital de prontuários
- [ ] Relatórios clínicos avançados (epidemiologia)

**Score:** 90/100

---

### 4. 🤖 AI SERVICE (Análise com Inteligência Artificial)

**Status:** 🟡 **80% IMPLEMENTADO**

#### Implementado ✅
- [x] Criação de jobs de análise (assíncrono via asyncio)
- [x] 3 tipos: DRUG_INTERACTION_CHECK, SYMPTOM_ANALYSIS, CLINICAL_SUMMARY
- [x] Persistência em MongoDB (analysis_jobs)
- [x] Status: PENDING → RUNNING → COMPLETED/FAILED
- [x] Risk levels: LOW, MEDIUM, HIGH, CRITICAL
- [x] Modelo versionado (LLM_MODEL configurável)
- [x] Auto-trigger quando MedicalRecord é criado
- [x] Auto-trigger de drug interaction check quando Prescription gerada
- [x] Consumidor de MedicalRecordCreatedEvent, PrescriptionGeneratedEvent
- [x] Publicador de AnalysisCompletedEvent
- [x] Integração com LLM (OpenAI-compatible via httpx)
- [x] Mock responses para dev sem API key

**Endpoints:**
```
POST   /api/v1/ai/analyze                    → 202
GET    /api/v1/ai/jobs/{jobId}               → 200 | 404
GET    /api/v1/ai/records/{recordId}/analyses → 200
```

**Faltando/Incompleto ❌**
- [ ] Validação de formato de resposta JSON do LLM
- [ ] Cache de análises repetidas
- [ ] Modelos locais (llama.cpp, ollama) como fallback
- [ ] Explainability (por que a IA sugeriu X)

**Score:** 80/100

---

### 5. 📊 REPORTING SERVICE (Análise e Exportação)

**Status:** ✅ **85% IMPLEMENTADO**

#### Implementado ✅
- [x] Requisição de relatórios (202 Accepted)
- [x] 4 tipos: CONSULTATIONS, PATIENTS, DOCTORS, PRESCRIPTIONS
- [x] 3 formatos: JSON, CSV, PDF
- [x] Job management (lista, status, delete)
- [x] Celery integration (workers em container separado)
- [x] **RabbitMQ/Spring AMQP** (processamento assíncrono atual)
- [x] Persistência em PostgreSQL (report_jobs, daily_stats)
- [x] Upload para MinIO (S3-compatible)
- [x] Pre-signed URLs para download (5 min expiry)
- [x] Geração HTML → PDF via weasyprint
- [x] CSV com BOM para Excel
- [x] Pré-agregação de métricas diárias (DailyStats)
- [x] Consumidores de eventos para atualizar DailyStats
- [x] **Webhooks de notificação** quando relatório pronto
- [x] **Schemas de auditoria, schedule e webhook**

**Endpoints:**
```
POST   /api/v1/reports/export                 → 202
GET    /api/v1/reports/export/{jobId}         → 200 | 404
GET    /api/v1/reports/export/{jobId}/download → 302
GET    /api/v1/reports/summary                → 200
```

**Faltando/Incompleto ❌**
- [ ] Exportação para Excel com múltiplas abas
- [ ] Compressão de relatórios grandes
- [ ] Relatórios personalizados (custom queries)

**Score:** 85/100

---

### 6. 🚪 API GATEWAY

**Status:** ✅ **95% IMPLEMENTADO**

#### Implementado ✅
- [x] Validação de JWT (RS256/HS256)
- [x] Blacklist de tokens em Redis
- [x] Rate limiting (300/min auth, 30/min anon, 120/min API Key)
- [x] Rate limiting por API Key (X-Api-Key)
- [x] Circuit Breaker (3 falhas → open por 30s → half-open)
- [x] Cache GET (TTL 60s, content-type filter, Gzip)
- [x] Middleware Gzip (minimum_size=1000)
- [x] Roteamento de serviços (proxy reverso com httpx)
- [x] CORS configurado
- [x] Health check agregado (/healthz/services valida todos serviços)
- [x] Propagação de headers: X-User-Id, X-User-Role, X-User-Email
- [x] Propagação de X-Request-Id, X-Correlation-Id
- [x] Métricas de resiliência (cache_hits, cache_misses, circuit_state, circuit_open)
- [x] Observabilidade via shared.observability
- [x] Sanitização de PII em logs

**Endpoints:**
```
GET    /health                              → 200
GET    /healthz/services                    → 200 (aggregated)
GET    /metrics                             → Prometheus metrics
GET    /docs                                → Swagger UI
GET    /redoc                               → ReDoc

[PROXY - todas as rotas /api/v1/*]
POST   /api/v1/auth/*                       → IAM
GET    /api/v1/users/*                      → IAM
GET    /api/v1/patients/*                   → Patient
POST   /api/v1/appointments/*               → Clinical
GET    /api/v1/records/*                    → Clinical
POST   /api/v1/ai/*                         → AI
GET    /api/v1/reports/*                    → Reporting
GET    /api/v1/audit/*                      → Reporting
```

**Faltando/Incompleto ❌**
- [ ] API versioning explícito (v1 já implementado)
- [ ] Service mesh (Istio) — fora do escopo

**Score:** 95/100

---

## 🗄️ MODELO DE DADOS (Resumo)

### IAM Database (PostgreSQL - iam_db)
```
users (id, email*, hashed_password, full_name, role, is_active, created_at, updated_at, deactivated_at, deactivation_reason)
refresh_tokens (id, user_id→users, token_hash*, expires_at, revoked, created_at)
oauth_accounts (id, user_id→users, provider, provider_user_id, provider_email, created_at)
password_reset_tokens (id, user_id→users, token_hash*, expires_at, used, created_at)
```

### Patient Database (PostgreSQL - patient_db)
```
patients (id, user_id*, full_name, cpf*, date_of_birth, gender, blood_type, phone, email, street, city, state, zip_code, emergency_*, notes, is_active, anonymized, created_at, updated_at)
allergies (id, patient_id→patients, substance, severity, reaction_type, notes, created_at)
vaccines (id, patient_id→patients, name, dose, applied_at, next_dose_at, notes, created_at)
continuous_medications (id, patient_id→patients, name, dosage, frequency, prescribing_doctor, started_at, active, notes, created_at)
```

### Clinical Database (PostgreSQL - clinical_db)
```
patient_projections (id, user_id, full_name, phone, date_of_birth, blood_type, updated_at)
doctor_schedules (id, doctor_id, specialty, is_active, created_at)
time_slots (id, schedule_id→schedules, slot_date, start_time, end_time, is_available, created_at)
appointments (id, patient_id, doctor_id, slot_id→slots, scheduled_at, appointment_type, specialty, status, cancellation_reason, cancelled_by, cancelled_at, notes, created_by, created_at, updated_at)
medical_records (id, appointment_id→appointments, patient_id, doctor_id, chief_complaint, anamnesis, physical_exam, diagnosis, diagnosis_codes*, treatment_plan, observations, ai_analysis_id, created_at, updated_at)
medical_record_history (id, record_id→records, changed_by, change_type, snapshot*, created_at) [IMMUTABLE]
prescriptions (id, record_id→records, patient_id, doctor_id, medications*, instructions, valid_days, pdf_s3_key, created_at)
exam_requests (id, record_id→records, patient_id, doctor_id, exam_type, urgency, instructions, result, result_date, created_at)
```

### Reporting Database (PostgreSQL - reporting_db)
```
report_jobs (id, report_type, requested_by, parameters*, status, output_format, result_data*, s3_key, error_message, row_count, created_at, completed_at)
daily_stats (id, stat_date, stat_type, entity_id, value, metadata*, updated_at)
```

### AI Database (MongoDB - ai_db)
```
analysis_jobs {
  _id, analysis_type, patient_id, record_id, context, status,
  result, risk_level, model_version, created_at, completed_at, error
}
```

### Redis (Cache & Sessions)
```
blacklist:{token} → 1 (TTL configurável)
rl:auth:{user_id}:{bucket} → contador (300/min)
rl:anon:{ip}:{bucket} → contador (30/min)
rl:apikey:{hash}:{bucket} → contador (120/min)
cache:{scope}:{hash} → payload JSON (TTL 60s)
celery_broker (DB 1, 2, 3 para Reporting, Clinical)
```

### MinIO (S3-compatible Object Storage)
```
promptuario-prescriptions/
  prescriptions/{job_id}.pdf

promptuario-clinical/
  medical-records/{record_id}/...
  documents/{patient_id}/...

promptuario-reports/
  reports/{report_type}/{job_id}.{format}

promptuario-backups/
  backups/{date}/*
```

---

## 🔄 ARQUITETURA DE EVENTOS

### Eventos Implementados

| Evento | Publicador | Consumidores | Status |
|--------|-----------|--------------|--------|
| **UserCreatedEvent** | IAM | Patient | ✅ Publicado |
| **UserDeactivatedEvent** | IAM | Patient, Clinical | ✅ Consumido |
| **UserUpdatedEvent** | IAM | Patient | ✅ Publicado |
| **PatientCreatedEvent** | Patient | Clinical, Reporting | ✅ Consumido |
| **PatientUpdatedEvent** | Patient | Clinical | ✅ Consumido |
| **AllergyAddedEvent** | Patient | - | ✅ Publicado |
| **AppointmentCreatedEvent** | Clinical | Reporting, AI | ✅ Consumido |
| **AppointmentCancelledEvent** | Clinical | Reporting | ✅ Consumido |
| **MedicalRecordCreatedEvent** | Clinical | AI, Reporting | ✅ Consumido |
| **PrescriptionGeneratedEvent** | Clinical | AI, Reporting | ✅ Consumido |
| **AnalysisCompletedEvent** | AI | - | ✅ Publicado |

### RabbitMQ Configuration
```
Exchanges:
  - promptuario.iam (topic)
  - promptuario.patient (topic)
  - promptuario.clinical (topic)
  - promptuario.ai (topic)
  - promptuario.reporting (topic)
  - promptuario.dlx (Dead Letter Exchange)

Queues:
  - patient.iam.* → Patient Service
  - clinical.patient.* → Clinical Service
  - ai.clinical.* → AI Service
  - reporting.clinical.* → Reporting Service
```

---

## 🔧 CI/CD PIPELINE (GitHub Actions)

### Workflows Implementados ✅

| Workflow | Evento | Ações |
|----------|--------|-------|
| **backend-ci.yml** | Push/PR em `backend-java/` | Maven/JUnit nos módulos Java e pytest no AI |
| **Frontend** | Vercel/scripts locais | type-check, lint, testes e build |
| **docker-build.yml** | Push em `main`/`developer` | Build + Push para GHCR (6 serviços + frontend) |
| **deploy.yml** | Push em `main` | Deploy via SSH para servidor de produção |

### Secrets Utilizados
```
GITHUB_TOKEN — para push no GHCR
SERVER_HOST_BACKEND, SERVER_USER_BACKEND, SERVER_SSH_KEY_BACKEND — deploy
PROD_API_URL — URL da API para build do frontend
```

---

## 🧪 STATUS DE TESTES

### Testes Executados ✅

**Smoke Tests (29/29 passing):**
```
✅ Todos os serviços health check
✅ Database connectivity (PostgreSQL x4, MongoDB, Redis, RabbitMQ, MinIO)
✅ Gateway auth validation
✅ Gateway rate limiting
✅ Proxy routing (todos os serviços)
✅ Celery worker liveness
```

**Testes de Integração Executados:**
```
✅ Login flow completo (inclui OAuth2 e 2FA)
✅ Token refresh flow + blacklist
✅ User creation + events
✅ Patient registration + event propagation
✅ Appointment creation + conflict detection
✅ Medical record creation + audit trail
✅ Prescription creation + event dispatch
✅ AI analysis job submission + polling
✅ Report generation + S3 upload
✅ Clinical Service receives PatientCreated events
✅ Auto-cancel appointments on user deactivation
```

**Testes E2E (Playwright):**
```
✅ AI Analysis page tests
```

### Testes Faltando ❌
- [ ] Unit tests com coverage > 60%
- [ ] Load testing (concurrent requests)
- [ ] Chaos engineering (service failures)
- [ ] Performance testing (latency benchmarks)
- [ ] Security testing (SQL injection, XSS, CSRF)

---

## 📊 OBSERVABILIDADE

> Status da migração de observabilidade: **CONCLUÍDO / V2 UNIFICADA** (Fase O3).

### Stack Implementada ✅

| Componente | Status | Descrição |
|------------|--------|-----------|
| **Prometheus** | ✅ | Scrape metrics de todos os serviços + RabbitMQ |
| **Grafana** | ✅ | Dashboard pré-configurado (promptuario.json) |
| **Loki** | ✅ | Logs estruturados dos serviços |
| **Jaeger** | ✅ | Tracing distribuído (OTLP) |
| **OTEL Collector** | ✅ | Coleta e exporta traces |
| **Alertas** | 📋 | Regras Prometheus presentes; Alertmanager não está no Compose atual |

### Métricas (Prometheus)
```
http_request_duration_seconds (histogram) — service, endpoint, method, status
requests_total (counter) — service, endpoint, method, status
errors_total (counter) — service, error_type, endpoint
database_query_duration_seconds (histogram) — service, query_type
celery_task_duration_seconds (histogram) — service, task_name
rabbitmq_messages_published_total (counter) — service, exchange, routing_key
redis_command_duration_seconds (histogram) — service, command
circuit_state (gauge) — service, target (0=closed, 0.5=half-open, 1=open)
cache_hits_total (counter) — service, route
cache_misses_total (counter) — service, route
circuit_open_total (counter) — service, target
```

### Scrape Targets (V2 Unificada)
```
gateway:8000/actuator/prometheus, iam-service:8000/actuator/prometheus,
patient-clinical-service:8000/actuator/prometheus, ai-service:8000/metrics,
reporting-service:8000/metrics, backup-service:8000/actuator/prometheus,
rabbitmq:15692/metrics (built-in via management plugin)
```

---

## 🚀 DEPLOY & DOCKER COMPOSE

### Serviços Docker Configurados (`backend-java/docker-compose.yml`)

```yaml
# Serviços de aplicação:
  gateway, iam-service, patient-clinical-service,
  ai-service, reporting-service, backup-service

# Bancos de Dados:
  db-iam, db-patient-clinical, db-reporting (PostgreSQL 15)
  db-ai (MongoDB 7)

# Infraestrutura (4):
  redis (7-alpine), rabbitmq (3.13-management), minio, mailpit

# Observabilidade:
  prometheus, grafana, jaeger, otel-collector

# Operacional (1):
  backup-service
```

### Volumes Persistentes
```
iam_data, patient_data, clinical_data, reporting_data, ai_data,
redis_data, rabbitmq_data, minio_data, backup_data,
prometheus_data, grafana_data
```

---

## 🎯 CONCLUSÃO

O PROMPTUARIO está **95% implementado** com uma base sólida:

1. ✅ **Core funcional completo** — 6 microserviços com 45+ endpoints
2. ✅ **CI/CD operacional** — GitHub Actions com lint, testes, build Docker e deploy
3. ✅ **Frontend em produção** — React 18 com 15+ páginas e testes E2E
4. ✅ **Observabilidade ativa** — Prometheus, Grafana, Jaeger e OTEL Collector
5. 🟡 **Qualidade de código** — Testes unitários em progresso (coverage ~50%)

**Próximos Passos:**
1. Aumentar cobertura de testes unitários (>80%)
2. Implementar modelos locais de IA (llama.cpp/ollama)
3. Rich text para prontuários
4. Relatórios personalizados

---

**Documento Gerado:** 20 de julho de 2026  
**Versão:** 1.2.0  
**Responsável:** Equipe de Engenharia PROMPTUARIO
## Nota de revisão da arquitetura vigente (05/12/2026)

Este status foi revisado contra `backend-java/docker-compose.yml`, `.github/workflows` e `backend-java/README.md`. A implementação atual é híbrida: Gateway, IAM, Patient-Clinical, Reporting e Backup usam Spring Boot/Java 21; AI usa Python/FastAPI. Patient e Clinical estão unificados em `patient-clinical-service:8002`. As menções históricas a Clinical `8003`, Celery, Loki e Alertmanager devem ser desconsideradas quando divergirem dessa referência.
## Correção normativa — status verificado no `backend-java`

> Esta seção é a referência atual deste documento. As seções anteriores foram preservadas como histórico de planejamento e podem conter percentuais, endpoints ou componentes de uma arquitetura anterior.

**Base da verificação:** `backend-java/docker-compose.yml`, controllers Java, `backend-java/ai-service/app/main.py`, configurações do Gateway, migrations, testes e workflows versionados.

### 1. Estado geral real

O sistema implementado é uma stack híbrida:

```text
backend-java/
├── gateway/                  # Spring Cloud Gateway / Java 21
├── iam-service/              # Spring Boot / Java 21
├── patient-clinical-service/ # Spring Boot / Java 21
├── ai-service/               # FastAPI / Python
├── reporting-service/        # Spring Boot / Java 21
├── backup-service/           # Spring Boot / Java 21
├── observability/            # Prometheus, Grafana e alertas
├── shared/                   # contratos/apoio Python compartilhado
├── scripts/
├── docker-compose.yml
└── Makefile
```

Não existe `clinical-service` separado. Patient e Clinical estão unificados no `patient-clinical-service`, com porta `8002` no host e banco único `patient_clinical_db`.

O `backup-service` está implementado e publicado na porta `8006`, mas não possui rota no Gateway atual. O frontend não está dentro do repositório `backend-java`; portanto, seu percentual, páginas e testes não podem ser inferidos deste backend.

### 2. Serviços e portas

| Serviço | Tecnologia | Porta no host | Banco/infraestrutura |
|---|---|---:|---|
| Gateway | Spring Cloud Gateway / Java 21 | `8000` | Redis |
| IAM | Spring Boot / Java 21 | `8001` | PostgreSQL `iam_db`, Redis, RabbitMQ |
| Patient-Clinical | Spring Boot / Java 21 | `8002` | PostgreSQL `patient_clinical_db`, RabbitMQ, MinIO |
| AI | FastAPI / Python | `8004` | MongoDB `ai_db`, Redis, RabbitMQ |
| Reporting | Spring Boot / Java 21 | `8005` | PostgreSQL `reporting_db`, RabbitMQ, MinIO |
| Backup | Spring Boot / Java 21 | `8006` | PostgreSQL, MongoDB, MinIO/S3 |

Infraestrutura adicional do Compose: Redis 7, RabbitMQ 3.13 Management, MinIO, Prometheus, Grafana, Jaeger, OpenTelemetry Collector, exporters PostgreSQL/MongoDB, Node Exporter e Mailpit.

### 3. Funcionalidades verificadas

#### IAM e segurança — implementado

- Login, refresh token, logout, alteração e recuperação de senha.
- Autocadastro de paciente.
- OAuth Google, condicionado às credenciais do ambiente.
- JWT, blacklist Redis e RBAC com `ADMIN`, `DOCTOR`, `ATTENDANT` e `PATIENT`.
- CRUD de usuários, listagem de médicos, desativação e reativação.
- O `TwoFactorService` e a validação de TOTP no login existem, mas não há endpoints públicos de habilitação/verificação 2FA no `AuthController`; os endpoints `/api/v1/auth/2fa/*` descritos anteriormente não são contratos implementados.

#### Pacientes e clínica — implementado

- Cadastro, consulta, atualização, resumo e anonimização LGPD de pacientes.
- Alergias, vacinas, medicamentos e documentos com armazenamento S3/MinIO.
- Agendas médicas, slots disponíveis, consultas, confirmação, cancelamento e conclusão.
- Prontuários SOAP, atualização, histórico de prontuários por paciente, prescrições, exames e atestados.
- PDFs de prescrições/atestados são disparados por eventos e disponibilizados por URL assinada.
- O endpoint correto para histórico é `GET /api/v1/records/patient/{patientId}`; não existe `GET /api/v1/records/{id}/history` no controller atual.
- O método de atualização de paciente é `PATCH /api/v1/patients/{id}`; não `PUT`.

#### AI Service — implementado com ressalva

- `POST /api/v1/ai/analyze` cria job assíncrono em MongoDB (`analysis_jobs`).
- Consulta de job, listagem por prontuário e diagnóstico de jobs falhos.
- Tipos: `DRUG_INTERACTION_CHECK`, `SYMPTOM_ANALYSIS` e `CLINICAL_SUMMARY`.
- Consumo de eventos de prontuário criado e prescrição gerada via RabbitMQ.
- Retry, circuit breaker, validação de schema, cache Redis quando habilitado e resposta simulada sem chave LLM.
- Jobs, logs e métricas existem; a auditoria de negócio específica da IA permanece desabilitada e não há tabela relacional de auditoria para o AI Service.

#### Reporting — implementado

- Exportações padrão, customizadas e multi-sheet.
- Consulta de status, download do resultado e indicadores de consultas, pacientes e médicos.
- Agendamento de relatórios com cron, parâmetros e destinatários.
- Auditoria consolidada: logs, resumo, eventos suspeitos e exportação CSV.
- Webhooks e entregas de webhook possuem controller próprio.
- O serviço é Spring Boot/Java 21; não há worker Celery no Compose atual.

#### Backup e recuperação — implementado

- Execução e consulta de backup.
- Dump streaming de PostgreSQL/MongoDB, criptografia, manifesto, retenção e armazenamento S3/MinIO.
- Restore e drill de recuperação.
- Auditoria de restore/drill em JSON Lines (`restore-audit.log`).

### 4. Gateway e roteamento

O Gateway implementa CORS, validação JWT, blacklist Redis, rate limiting, propagação de identidade/correlação, tracing, circuit breaker e fallbacks.

Rotas principais configuradas:

| Prefixo | Destino |
|---|---|
| `/api/v1/auth/**`, `/api/v1/users/**` | IAM |
| `/api/v1/patients/**`, `/api/v1/appointments/**`, `/api/v1/schedules/**`, `/api/v1/records/**` | Patient-Clinical |
| `/api/v1/ai/**` | AI |
| `/api/v1/reports/**`, `/api/v1/admin/**`, `/api/v1/audit/**` | Reporting |
| `/rabbitmq/**` | RabbitMQ Management |

`/api/v1/backups/**` não está configurado no Gateway. O endpoint `/api/v1/schedules/**` é roteado para Patient-Clinical; o `ScheduleController` do Reporting existe, mas fica acessível diretamente na porta `8005` enquanto houver essa colisão de prefixo.

### 5. Persistência e eventos

- PostgreSQL separado para IAM, Patient-Clinical e Reporting, com Flyway.
- MongoDB para jobs de IA.
- Redis para blacklist JWT, rate limiting e cache.
- RabbitMQ para eventos de IAM, pacientes, clínica, IA e Reporting.
- MinIO/S3 para documentos, PDFs, relatórios e backups.
- Auditoria relacional em IAM e Patient-Clinical; consulta consolidada pelo Reporting.

### 6. Observabilidade real

| Componente | Situação |
|---|---|
| Prometheus | Ativo no Compose |
| Grafana | Ativo com dashboards provisionados |
| Jaeger | Ativo |
| OpenTelemetry Collector | Ativo |
| Alertas Prometheus | Arquivo de regras versionado |
| Loki | Não está no Compose atual |
| Alertmanager | Não está no Compose atual |

Os serviços Java expõem métricas Actuator/Prometheus conforme sua configuração; o AI Service possui health/observabilidade próprios; o Backup possui métricas específicas de execução.

### 7. CI e testes versionados

Existem workflows em `.github/workflows/` para CI do backend, build de imagens e deploy. O repositório contém testes Java para IAM, Gateway, Patient-Clinical, Reporting e Backup, além de testes Python para AI.

Isso comprova a existência de cobertura automatizada por módulo, mas não justifica afirmar um percentual global de cobertura, “29/29 smoke tests” ou execução bem-sucedida de todos os cenários sem um relatório de execução correspondente. Esses números históricos não devem ser tratados como status atual verificável.

### 8. Classificação atual

| Área | Status verificado |
|---|---|
| IAM, JWT, refresh, logout e RBAC | Implementado |
| OAuth Google e recuperação de senha | Implementado, condicionado à configuração |
| 2FA como API pública | Parcial — serviço/validação existem, endpoints dedicados não |
| Pacientes, clínica e prontuário | Implementado |
| Prescrições, exames, atestados e PDFs | Implementado |
| AI assíncrono | Implementado |
| Auditoria de negócio da IA | Parcial |
| Reporting, webhooks e schedules | Implementado, com colisão de `/schedules` no Gateway |
| Backup, restore e drill | Implementado |
| Gateway e infraestrutura Docker | Implementado |
| Prometheus, Grafana, Jaeger e OTEL | Implementado |
| Loki e Alertmanager | Não implementado na topologia atual |
| Frontend | Fora do escopo de `backend-java` |

**Data da verificação:** 05 de dezembro de 2026.

<!-- Fim da referência normativa do status verificado. -->
