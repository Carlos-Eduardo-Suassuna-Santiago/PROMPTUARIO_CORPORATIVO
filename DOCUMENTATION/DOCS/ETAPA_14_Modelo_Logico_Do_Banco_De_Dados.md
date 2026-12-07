# ETAPA 14 — MODELO LÓGICO UNIFICADO DE DADOS

> **Documento canônico atualizado:** este arquivo consolida os modelos lógicos realmente implementados em `backend-java`. Patient e Clinical compartilham o mesmo PostgreSQL e o mesmo serviço `patient-clinical-service`; IAM, Reporting e Patient-Clinical possuem bancos PostgreSQL próprios; AI usa MongoDB. Os documentos específicos da Etapa 14 apontam para este modelo unificado.

## 0. Hierarquia real dos repositórios

```text
Integrador_Corporativo/
├── backend-java/
│   ├── iam-service/
│   │   └── src/main/resources/db/migration/
│   │       ├── V1__init_iam_schema.sql
│   │       ├── V2__update_default_admin_password.sql
│   │       └── V3__init_iam_audit_logs.sql
│   ├── patient-clinical-service/
│   │   └── src/main/resources/db/migration/
│   │       ├── V1__init_patient_clinical_schema.sql
│   │       └── V2__complete_appointment_when_record_created.sql
│   ├── reporting-service/
│   │   └── src/main/resources/db/migration/V1__init_reporting_schema.sql
│   ├── ai-service/
│   │   └── MongoDB: coleção analysis_jobs
│   ├── gateway/
│   ├── backup-service/
│   ├── shared/
│   └── docker-compose.yml
├── frontend/
└── DOCUMENTATION/
```

## 1. Arquitetura lógica implementada

```mermaid
flowchart TB
    APP[Frontend React] --> GW[Gateway :8000]

    GW --> IAM[IAM Service :8001]
    GW --> PC[Patient-Clinical :8002]
    GW --> AI[AI Service :8004]
    GW --> REP[Reporting :8005]

    IAM --> IAMDB[(PostgreSQL\niam_db)]
    PC --> PCDB[(PostgreSQL\npatient_clinical_db)]
    REP --> REPDB[(PostgreSQL\nreporting_db)]
    AI --> AIDB[(MongoDB\nai_db)]

    IAM --> REDIS[(Redis)]
    GW --> REDIS
    AI --> REDIS
    IAM --> MQ[RabbitMQ]
    PC --> MQ
    AI --> MQ
    PC --> S3[MinIO/S3]

    IAM -. user_id .-> PC
    PC -. patient_id / record_id .-> AI
    REP -. estatísticas e IDs lógicos .-> PC
```

### Bancos físicos

| Serviço proprietário | Banco | Tecnologia | Migrações |
|---|---|---|---|
| IAM | `iam_db` | PostgreSQL | `iam-service/src/main/resources/db/migration` |
| Patient + Clinical | `patient_clinical_db` | PostgreSQL | `patient-clinical-service/src/main/resources/db/migration` |
| Reporting | `reporting_db` | PostgreSQL | `reporting-service/src/main/resources/db/migration` |
| AI | `ai_db` | MongoDB | índices criados no startup de `app/main.py` |

Não existem `patient_db`, `clinical_db` ou foreign keys entre bancos de serviços diferentes. As referências entre contextos são IDs lógicos e eventos.

## 2. IAM — PostgreSQL `iam_db`

Migração: `backend-java/iam-service/src/main/resources/db/migration/V1__init_iam_schema.sql` e `V3__init_iam_audit_logs.sql`.

| Tabela | Papel |
|---|---|
| `users` | Usuários, e-mail, senha, role, ativação e desativação |
| `refresh_tokens` | Refresh tokens persistidos, hash, expiração e revogação |
| `password_reset_tokens` | Tokens de recuperação de senha |
| `oauth_accounts` | Contas OAuth associadas ao usuário |
| `audit_logs` | Auditoria de ações do IAM |

Tipos e índices relevantes: enum PostgreSQL `user_role` com `ADMIN`, `DOCTOR`, `ATTENDANT` e `PATIENT`; índices por role, ativação, usuário, operação, timestamp e correlation ID. Blacklist de access tokens fica no Redis, não em uma tabela IAM.

## 3. Patient e Clinical — PostgreSQL `patient_clinical_db`

Migração: `backend-java/patient-clinical-service/src/main/resources/db/migration/V1__init_patient_clinical_schema.sql`. A migração V2 cria a regra de conclusão automática da consulta quando um prontuário é criado.

### Cadastro e histórico do paciente

| Tabela | Papel |
|---|---|
| `patients` | Dados demográficos, contato, endereço, anonimização e vínculo lógico `user_id` |
| `allergies` | Alergias e severidade por paciente |
| `vaccines` | Vacinas, doses, fabricante e datas |
| `continuous_medications` | Medicamentos contínuos e estado ativo |
| `medication_history` | Histórico de alterações de medicamentos |
| `patient_documents` | Metadados de documentos armazenados no MinIO/S3 |

### Agenda e atendimento

| Tabela | Papel |
|---|---|
| `doctor_schedules` | Agendas e disponibilidade médica |
| `time_slots` | Slots vinculados às agendas |
| `appointments` | Consultas, paciente, médico, slot e status |
| `medical_records` | Prontuários SOAP e dados clínicos |
| `medical_record_history` | Histórico de alterações do prontuário |

### Prescrições, exames e atestados

| Tabela | Papel |
|---|---|
| `prescriptions` | Prescrições vinculadas ao prontuário e chaves de PDF |
| `prescription_history` | Histórico da prescrição |
| `exam_requests` | Solicitações e resultados de exames |
| `exam_request_history` | Histórico de exames |
| `medical_certificates` | Atestados vinculados ao prontuário |
| `medical_certificate_history` | Histórico de atestados |
| `audit_logs` | Auditoria do serviço Patient-Clinical |

As relações internas desse banco usam foreign keys. A relação com `iam_db` é lógica por `patients.user_id`, `doctor_id`, `created_by` e campos equivalentes; não há FK cruzada para `users`.

## 4. AI — MongoDB `ai_db`

O AI Service usa a coleção `analysis_jobs`, implementada em `backend-java/ai-service/app/domain/services/ai_service.py`.

| Campo | Papel |
|---|---|
| `_id` | UUID textual do job |
| `analysis_type` | `DRUG_INTERACTION_CHECK`, `SYMPTOM_ANALYSIS` ou `CLINICAL_SUMMARY` |
| `patient_id` / `record_id` | IDs lógicos do Patient-Clinical |
| `context` | Dados contextuais da análise |
| `status` | `PENDING`, `RUNNING`, `COMPLETED` ou `FAILED` |
| `result` | Resultado validado pelo schema Pydantic |
| `risk_level` | Risco calculado |
| `explanation` | Explicação para apresentação ao usuário |
| `model_version` | Modelo LLM usado |
| `attempts`, `latency_seconds`, `cached` | Metadados de execução |
| `source_event_id` | Deduplicação de eventos |
| `created_at`, `completed_at`, `error_message` | Ciclo de vida do job |

Índices são criados no startup para `patient_id`, `record_id`, `status`, `created_at` e `source_event_id` único/esparso. Resultados em cache ficam no Redis; não há foreign key MongoDB para os bancos relacionais.

## 5. Reporting — PostgreSQL `reporting_db`

Migração: `backend-java/reporting-service/src/main/resources/db/migration/V1__init_reporting_schema.sql`.

| Tabela | Papel |
|---|---|
| `report_jobs` | Jobs de relatório, parâmetros, status, formato e resultado JSON |
| `report_schedules` | Configurações de agendamento e destinatários |
| `daily_stats` | Agregados diários para consultas, pacientes, médicos e prescrições |
| `webhook_configs` | Configurações de webhooks |
| `webhook_delivery_logs` | Histórico de entregas |
| `report_audit_logs` | Auditoria de solicitações e conclusões |

O Reporting usa `JdbcTemplate` e processamento `@Async`. A coluna `s3_key` existe no schema, mas o fluxo atual retorna `result_data` e não implementa geração física de arquivos/integração S3 no módulo.

## 6. Integrações lógicas

```mermaid
flowchart LR
    U[users: IAM] -. user_id .-> P[patients: Patient-Clinical]
    P -. patient_id .-> M[medical_records: Patient-Clinical]
    M -. record_id .-> J[analysis_jobs: AI MongoDB]
    M --> PR[prescriptions]
    PR -. event .-> J
    P -. estatísticas .-> D[daily_stats: Reporting]
    IAM_EVENTS[UserCreated/UserDeactivated] --> PC_CONSUMER[Patient-Clinical]
    CLIN_EVENTS[MedicalRecordCreated/PrescriptionGenerated] --> AI_CONSUMER[AI]
    AI_EVENT[AnalysisCompleted] --> EVENT_BUS[RabbitMQ]
```

Eventos e IDs mantêm a integração entre bounded contexts sem criar FKs entre bancos.

## 7. Regras de integridade e evolução

- `ddl-auto=validate` nos serviços JPA; alterações estruturais devem ser migrações Flyway.
- Não criar tabelas em `patient_db` ou `clinical_db`; o banco correto é `patient_clinical_db`.
- Não tratar Redis como banco de domínio: ele atende blacklist, rate limit e cache.
- Não tratar MinIO como banco relacional: ele armazena documentos/PDFs do Patient-Clinical.
- IDs interserviços são referências lógicas e devem ser acompanhados por contratos/eventos.
- O backup-service cobre PostgreSQL, MongoDB e artefatos MinIO conforme sua configuração.

## 8. Fontes de verdade

```text
backend-java/iam-service/src/main/resources/db/migration/
backend-java/patient-clinical-service/src/main/resources/db/migration/
backend-java/reporting-service/src/main/resources/db/migration/
backend-java/ai-service/app/domain/services/ai_service.py
backend-java/docker-compose.yml
```

Os cinco documentos específicos abaixo são aliases de compatibilidade para esta consolidação. O conteúdo antigo deles não deve ser usado para inferir bancos, tabelas ou serviços separados.

## Conteúdo histórico — índice e modelos anteriores

As seções abaixo são preservadas somente para rastreabilidade. Elas podem conter o modelo anterior com Patient e Clinical separados e não prevalecem sobre a seção unificada acima.

Este índice organiza o modelo lógico de dados do PROMPTUARIO Backend em documentos separados por serviço. A abordagem continua sendo **database-per-service**, com integração entre domínios por IDs lógicos, eventos e projeções locais quando necessário.

## 1. Documentos por Serviço

- [IAM Service](ETAPA_14_Modelo_Logico_IAM_Service.md)
- [Patient Service](ETAPA_14_Modelo_Logico_Patient_Service.md)
- [Clinical Service](ETAPA_14_Modelo_Logico_Clinical_Service.md)
- [Reporting Service](ETAPA_14_Modelo_Logico_Reporting_Service.md)
- [AI Service](ETAPA_14_Modelo_Logico_AI_Service.md)

## 2. Princípios do Modelo

- Cada serviço é dono dos seus dados físicos.
- Relações entre serviços são feitas por identificadores lógicos, não por foreign keys entre bancos distintos.
- Projeções locais são usadas quando um serviço precisa ler dados de outro contexto com menor acoplamento.
- O modelo prioriza rastreabilidade, isolamento e evolução independente.

## 3. Visão Geral

```mermaid
flowchart TD
    IAM[(IAM DB - PostgreSQL)]
    PATIENT[(Patient DB - PostgreSQL)]
    CLINICAL[(Clinical DB - PostgreSQL)]
    REPORTING[(Reporting DB - PostgreSQL)]
    AI[(AI DB - MongoDB)]

    USER[users]
    TOKEN[refresh_tokens]
    P[patients]
    A[allergies]
    V[vaccines]
    M[continuous_medications]
    PS[patient_projections]
    DS[doctor_schedules]
    TS[time_slots]
    AP[appointments]
    MR[medical_records]
    H[medical_record_history]
    PR[prescriptions]
    ER[exam_requests]
    RJ[report_jobs]
    ST[daily_stats]
    AJ[analysis_jobs]

    IAM --> USER
    IAM --> TOKEN
    PATIENT --> P
    PATIENT --> A
    PATIENT --> V
    PATIENT --> M
    CLINICAL --> PS
    CLINICAL --> DS
    CLINICAL --> TS
    CLINICAL --> AP
    CLINICAL --> MR
    CLINICAL --> H
    CLINICAL --> PR
    CLINICAL --> ER
    REPORTING --> RJ
    REPORTING --> ST
    AI --> AJ
```

## 4. Regras Gerais

- IDs são predominantemente UUIDs em formato string de 36 caracteres.
- Campos históricos e de auditoria devem ser append-only quando possível.
- Enumerações controlam estados e tipos sensíveis a domínio.
- JSON é usado apenas em pontos onde a estrutura é naturalmente variável, como diagnósticos, parâmetros de relatório e resultados de IA.
- Relações interserviços nunca devem ser implementadas como foreign key física entre bancos distintos.

## 5. Atualização

**Última atualização:** 11 de maio de 2026  
**Versão:** 1.0  
**Escopo:** Modelo lógico de dados do backend distribuído PROMPTUARIO
> **Atualização de arquitetura (05/12/2026):** a implementação vigente possui PostgreSQL para IAM, Patient-Clinical e Reporting, além de MongoDB para AI. As divisões Patient/Clinical e bancos separados descritas nas seções históricas foram unificadas em `backend-java/patient-clinical-service`.
