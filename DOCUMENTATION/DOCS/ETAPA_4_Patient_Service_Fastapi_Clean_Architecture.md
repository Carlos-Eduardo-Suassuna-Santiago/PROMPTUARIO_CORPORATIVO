# ETAPA 4 — PATIENT DOMAIN (PATIENT-CLINICAL SERVICE / SPRING BOOT)

> **Implementação vigente:** o domínio Patient está em `backend-java/patient-clinical-service`, com Spring Boot/Java 21, PostgreSQL `patient_clinical_db`, Flyway, JPA, Redis, RabbitMQ e MinIO conforme o compose atual. Patient não é mais um serviço FastAPI separado.
>
> As seções FastAPI abaixo são históricas. Para estrutura, rotas, entidades e configuração, prevalecem o código, `pom.xml`, `application.yml`, migrações e `backend-java/docker-compose.yml`.

## 0. Referência canônica

Esta etapa descreve o serviço efetivamente implementado em `backend-java/patient-clinical-service`. Apesar do nome histórico do arquivo, não existe um `patient-service` FastAPI separado. Os domínios Patient e Clinical estão no mesmo serviço Spring Boot/Java 21, com a aplicação ouvindo em `8000` dentro do container e publicada em `8002` pelo compose (`8002:8000`).

O serviço é acessado externamente pelo Gateway em `http://localhost:8000`. A porta `8002` é útil para diagnóstico local direto.

## 1. Stack implementada

| Categoria | Implementação |
|---|---|
| Runtime | Java 21, Spring Boot 3.3.4, Maven |
| HTTP | Spring Web, validação Jakarta e SpringDoc/OpenAPI |
| Persistência | Spring Data JPA, PostgreSQL e Flyway |
| Segurança | Spring Security, OAuth2 Resource Server e JWT HMAC-SHA256 |
| Mensageria | Spring AMQP/RabbitMQ, eventos de domínio e workers internos |
| Arquivos | AWS SDK S3 compatível com MinIO |
| PDFs | Thymeleaf, OpenPDF e Flying Saucer |
| Observabilidade | Actuator, Micrometer Prometheus e OpenTelemetry conforme o ambiente |
| Resiliência | Spring Retry |
| Testes | Spring Boot Test, JUnit, Testcontainers PostgreSQL/RabbitMQ/LocalStack |

## 2. Estrutura real do módulo

```text
backend-java/patient-clinical-service/
├── Dockerfile
├── Dockerfile.runtime
├── pom.xml
├── README.md
└── src/
    ├── main/
    │   ├── java/br/edu/ifrn/promptuario/
    │   │   ├── PatientClinicalApplication.java
    │   │   ├── config/
    │   │   │   ├── AuditWebMvcConfig.java
    │   │   │   ├── JwtAuthenticationConverter.java
    │   │   │   ├── PdfWorkerConfig.java
    │   │   │   ├── RabbitMQConfig.java
    │   │   │   ├── S3Config.java
    │   │   │   └── SecurityConfig.java
    │   │   ├── modules/patient/
    │   │   │   ├── controller/PatientController.java
    │   │   │   ├── dto/
    │   │   │   ├── model/
    │   │   │   ├── repository/
    │   │   │   └── service/
    │   │   ├── modules/clinical/
    │   │   │   ├── controller/
    │   │   │   │   ├── AppointmentController.java
    │   │   │   │   ├── DoctorScheduleController.java
    │   │   │   │   └── MedicalRecordController.java
    │   │   │   ├── dto/
    │   │   │   ├── event/
    │   │   │   ├── model/
    │   │   │   ├── repository/
    │   │   │   └── service/
    │   │   └── shared/
    │   │       ├── audit/
    │   │       ├── controller/HealthController.java
    │   │       ├── event/
    │   │       ├── exception/
    │   │       ├── messaging/
    │   │       ├── model/
    │   │       ├── repository/
    │   │       └── storage/S3StorageService.java
    │   └── resources/
    │       ├── application.yml
    │       ├── application-dev.yml
    │       ├── application-test.yml
    │       ├── db/migration/
    │       │   ├── V1__init_patient_clinical_schema.sql
    │       │   └── V2__complete_appointment_when_record_created.sql
    │       └── templates/
    │           ├── certificate-template.html
    │           └── prescription-template.html
    └── test/
        ├── java/br/edu/ifrn/promptuario/
        │   ├── PatientClinicalIntegrationTest.java
        │   ├── config/RabbitMQConfigTest.java
        │   ├── shared/event/ClinicalEventContractTest.java
        │   └── shared/messaging/EventPublisherTest.java
        └── resources/contracts/
            ├── medical-record-created.json
            └── prescription-generated.json
```

## 3. Domínio Patient

O módulo `modules/patient` implementa cadastro e consulta de pacientes, atualização do próprio cadastro, anonimização administrativa, alergias, vacinas, medicamentos contínuos e documentos.

Entidades principais: `Patient`, `Allergy`, `Vaccine`, `ContinuousMedication`, `MedicationHistory`, `PatientDocument`, além dos tipos `GenderType`, `DocumentType`, `AllergySeverity` e `MedicationChangeType`.

Serviços principais: `PatientService`, `AllergyService`, `VaccineService`, `MedicationService` e `PatientDocumentService`. A exclusão do paciente é anonimização lógica, não remoção física imediata.

## 4. Domínio Clinical unificado

O módulo `modules/clinical` implementa agenda médica, horários disponíveis, consultas, prontuários SOAP, prescrições, solicitações de exames, atestados e histórico/auditoria clínica.

Entidades principais: `Appointment`, `DoctorSchedule`, `TimeSlot`, `MedicalRecord`, `Prescription`, `ExamRequest`, `MedicalCertificate` e seus históricos. A geração de PDFs usa eventos e workers internos Spring AMQP (`PrescriptionPdfWorker` e `CertificatePdfWorker`), com armazenamento dos arquivos no MinIO via S3.

## 5. Rotas implementadas

Todas as rotas usam o prefixo `/api/v1` e são protegidas por JWT/RBAC conforme `SecurityConfig` e as anotações `@PreAuthorize` dos controllers.

### Pacientes — `/api/v1/patients`

| Método | Rota | Finalidade |
|---|---|---|
| `GET` | `/` | Lista pacientes para ADMIN, DOCTOR e ATTENDANT |
| `POST` | `/` | Cria paciente para ADMIN/ATTENDANT |
| `GET` | `/me` | Obtém o paciente autenticado |
| `GET` | `/{id}` | Consulta paciente com validação de acesso |
| `PATCH` | `/{id}` | Atualiza dados do paciente |
| `DELETE` | `/{id}` | Anonimiza paciente; ADMIN |
| `POST/GET` | `/{id}/allergies` | Cria e lista alergias |
| `POST/GET` | `/{id}/vaccines` | Cria e lista vacinas |
| `POST/GET` | `/{id}/medications` | Cria e lista medicamentos |
| `POST` | `/{id}/documents/upload` | Envia documento multipart para S3/MinIO |
| `GET` | `/{id}/documents` | Lista documentos ativos |
| `GET` | `/{id}/summary` | Retorna resumo do paciente |

### Consultas e agenda

| Método | Rota | Finalidade |
|---|---|---|
| `GET/POST` | `/api/v1/appointments` | Lista e cria consultas |
| `GET` | `/api/v1/appointments/{id}` | Consulta uma consulta com controle de acesso |
| `PATCH` | `/api/v1/appointments/{id}/cancel` | Cancela consulta |
| `PATCH` | `/api/v1/appointments/{id}/confirm` | Confirma consulta; ADMIN/DOCTOR |
| `PATCH` | `/api/v1/appointments/{id}/complete` | Conclui consulta; ADMIN/DOCTOR |
| `POST` | `/api/v1/schedules` | Cria disponibilidade médica |
| `GET` | `/api/v1/schedules` | Lista agendas do médico autenticado |
| `GET` | `/api/v1/schedules/{id}/available-slots` | Lista horários disponíveis |

### Prontuários e documentos clínicos

| Método | Rota | Finalidade |
|---|---|---|
| `POST/GET` | `/api/v1/records` | Cria e lista prontuários |
| `GET/PATCH` | `/api/v1/records/{id}` | Consulta e atualiza prontuário |
| `GET` | `/api/v1/records/patient/{patientId}` | Histórico do paciente |
| `POST/GET` | `/api/v1/records/{recordId}/prescriptions` | Cria e lista prescrições |
| `GET` | `/api/v1/records/{recordId}/prescriptions/{prescriptionId}/pdf` | URL temporária do PDF |
| `POST` | `/api/v1/records/{recordId}/exams` | Solicita exame |
| `PUT` | `/api/v1/records/{recordId}/exams/{examId}/result` | Registra resultado |
| `POST` | `/api/v1/records/{recordId}/certificates` | Emite atestado |
| `GET` | `/api/v1/records/{recordId}/certificates/{certificateId}/pdf` | URL temporária do PDF |

Também existem `GET /healthz` e documentação OpenAPI em `/docs`; o Actuator usa `/actuator` e expõe `health`, `info` e `prometheus`.

## 6. Banco e configuração

O banco oficial é PostgreSQL `patient_clinical_db`, com `ddl-auto=validate` e migrações Flyway. As variáveis principais são `DB_URL`/`DB_HOST`/`DB_PORT`, `DB_USERNAME`, `DB_PASSWORD`, `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `S3_ENDPOINT`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`, `S3_BUCKET_PATIENT_DOCUMENTS`, `S3_BUCKET_PRESCRIPTIONS`, `JWT_SECRET_KEY` e `AWS_REGION`.

No Docker Compose, a aplicação usa `db-patient-clinical`, RabbitMQ e MinIO por nome de serviço. Não usar URLs `postgresql+asyncpg`, Alembic ou SQLite para este módulo.

## 7. Eventos e processamento assíncrono

O serviço publica eventos como `PatientCreatedEvent`, `PatientUpdatedEvent`, `AllergyAddedEvent`, `AppointmentCreatedEvent`, `AppointmentCancelledEvent`, `MedicalRecordCreatedEvent` e `PrescriptionGeneratedEvent`. Também consome eventos de IAM (`UserCreatedEvent` e `UserDeactivatedEvent`) pelo `IamEventConsumer`.

As requisições de PDF são processadas por listeners internos Spring AMQP. Não existe container separado de worker Celery para Patient/Clinical.

## 8. Execução e validação

```bash
cd backend-java/patient-clinical-service
mvn test
mvn verify
```

Para executar a stack integrada:

```bash
cd backend-java
docker compose up -d --build patient-clinical-service
```

O build da imagem usa `Dockerfile`/`Dockerfile.runtime`. A implementação deve ser validada junto com PostgreSQL, RabbitMQ e MinIO, pois os testes de integração usam Testcontainers e os fluxos de PDF dependem do armazenamento S3 compatível.

## Conteúdo histórico — planejamento FastAPI

As seções abaixo são preservadas apenas para rastreabilidade. Elas não descrevem arquivos, dependências, rotas ou comandos do serviço vigente. Em caso de divergência, prevalecem esta seção atual, o código em `backend-java/patient-clinical-service`, o `pom.xml`, `application.yml`, as migrações e `backend-java/docker-compose.yml`.

# 1. OBJETIVO

Implementar o Patient Service responsável por:

* Cadastro de pacientes
* Dados demográficos
* Metadados médicos
* Busca de pacientes
* Publicação de eventos de domínio
* Ownership completo do domínio Patient

Stack:

* FastAPI
* PostgreSQL
* SQLAlchemy
* Alembic
* Pydantic
* RabbitMQ
* Docker

---

# 2. RESPONSABILIDADES DO SERVIÇO

| Responsabilidade      | Descrição              |
| --------------------- | ---------------------- |
| Registro de paciente  | Cadastro inicial       |
| Dados demográficos    | Nome, sexo, nascimento |
| Metadados médicos     | Blood type, allergies  |
| Busca de pacientes    | Busca textual          |
| Integração assíncrona | RabbitMQ               |
| Database ownership    | Banco isolado          |

---

# 3. CLEAN ARCHITECTURE

```mermaid
graph TD

API[API Layer]

SERVICE[Service Layer]

REPOSITORY[Repository Layer]

DOMAIN[Domain Models]

DB[(PostgreSQL)]

RABBIT[(RabbitMQ)]

API --> SERVICE
SERVICE --> REPOSITORY
REPOSITORY --> DB

SERVICE --> DOMAIN

SERVICE --> RABBIT
```

---

# 4. ESTRUTURA DO PROJETO

```text
patient-service/
├── app/
│
│   ├── api/
│   │   ├── deps.py
│   │   ├── router.py
│   │   └── v1/
│   │       └── patient_routes.py
│   │
│   ├── core/
│   │   ├── config.py
│   │   ├── database.py
│   │   ├── security.py
│   │   └── logging.py
│   │
│   ├── domain/
│   │   ├── models/
│   │   │   └── patient.py
│   │   │
│   │   └── enums/
│   │       ├── gender.py
│   │       └── blood_type.py
│   │
│   ├── schemas/
│   │   ├── patient_schema.py
│   │   └── response_schema.py
│   │
│   ├── repositories/
│   │   └── patient_repository.py
│   │
│   ├── services/
│   │   └── patient_service.py
│   │
│   ├── messaging/
│   │   ├── rabbitmq.py
│   │   ├── producer.py
│   │   └── events.py
│   │
│   ├── middleware/
│   │   └── auth_middleware.py
│   │
│   └── main.py
│
├── alembic/
├── requirements.txt
├── Dockerfile
├── docker-compose.yml
└── .env
```

---

# 5. REQUIREMENTS.TXT

```txt
fastapi
uvicorn[standard]

sqlalchemy
psycopg2-binary
alembic

pydantic
pydantic-settings

python-jose[cryptography]

pika

python-dotenv
```

---

# 6. CONFIGURAÇÃO

# app/core/config.py

```python
from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    APP_NAME: str = "patient-service"

    DATABASE_URL: str

    RABBITMQ_URL: str

    JWT_SECRET_KEY: str

    class Config:
        env_file = ".env"


settings = Settings()
```

---

# 7. DATABASE

# app/core/database.py

```python
from sqlalchemy import create_engine

from sqlalchemy.orm import sessionmaker
from sqlalchemy.orm import declarative_base

from app.core.config import settings

engine = create_engine(settings.DATABASE_URL)

SessionLocal = sessionmaker(
    bind=engine,
    autocommit=False,
    autoflush=False
)

Base = declarative_base()


def get_db():
    db = SessionLocal()

    try:
        yield db

    finally:
        db.close()
```

---

# 8. ENUMS

# app/domain/enums/gender.py

```python
from enum import Enum


class Gender(str, Enum):
    MALE = "male"
    FEMALE = "female"
    OTHER = "other"
```

---

# app/domain/enums/blood_type.py

```python
from enum import Enum


class BloodType(str, Enum):
    O_POSITIVE = "O+"
    O_NEGATIVE = "O-"

    A_POSITIVE = "A+"
    A_NEGATIVE = "A-"

    B_POSITIVE = "B+"
    B_NEGATIVE = "B-"

    AB_POSITIVE = "AB+"
    AB_NEGATIVE = "AB-"
```

---

# 9. PATIENT MODEL

# app/domain/models/patient.py

```python
import uuid

from sqlalchemy import Column
from sqlalchemy import String
from sqlalchemy import Date
from sqlalchemy import Text
from sqlalchemy import Boolean

from sqlalchemy.dialects.postgresql import UUID

from app.core.database import Base


class Patient(Base):
    __tablename__ = "patients"

    id = Column(
        UUID(as_uuid=True),
        primary_key=True,
        default=uuid.uuid4
    )

    full_name = Column(String, nullable=False)

    cpf = Column(String, unique=True, nullable=False)

    email = Column(String, nullable=True)

    phone = Column(String, nullable=True)

    birth_date = Column(Date, nullable=False)

    gender = Column(String, nullable=False)

    blood_type = Column(String, nullable=True)

    allergies = Column(Text, nullable=True)

    chronic_conditions = Column(Text, nullable=True)

    emergency_contact = Column(String, nullable=True)

    is_active = Column(Boolean, default=True)
```

---

# 10. PYDANTIC SCHEMAS

# app/schemas/patient_schema.py

```python
from uuid import UUID
from datetime import date

from pydantic import BaseModel
from pydantic import EmailStr


class PatientCreate(BaseModel):
    full_name: str
    cpf: str

    email: EmailStr | None = None

    phone: str | None = None

    birth_date: date

    gender: str

    blood_type: str | None = None

    allergies: str | None = None

    chronic_conditions: str | None = None

    emergency_contact: str | None = None


class PatientUpdate(BaseModel):
    full_name: str | None = None

    phone: str | None = None

    email: EmailStr | None = None

    allergies: str | None = None

    chronic_conditions: str | None = None

    emergency_contact: str | None = None


class PatientResponse(BaseModel):
    id: UUID

    full_name: str

    cpf: str

    email: str | None

    phone: str | None

    gender: str

    blood_type: str | None

    class Config:
        from_attributes = True
```

---

# 11. REPOSITORY PATTERN

# app/repositories/patient_repository.py

```python
from sqlalchemy.orm import Session

from app.domain.models.patient import Patient


class PatientRepository:

    def __init__(self, db: Session):
        self.db = db

    def create(self, patient: Patient):
        self.db.add(patient)

        self.db.commit()

        self.db.refresh(patient)

        return patient

    def get_by_id(self, patient_id):
        return self.db.query(Patient).filter(
            Patient.id == patient_id
        ).first()

    def get_by_cpf(self, cpf):
        return self.db.query(Patient).filter(
            Patient.cpf == cpf
        ).first()

    def search(self, query: str):
        return self.db.query(Patient).filter(
            Patient.full_name.ilike(f"%{query}%")
                        ).all()
```

---

# Detalhes de implementação (extraído do ambiente)

- **Base path:** /api/v1
- **Health endpoint:** /healthz
- **Host port mapping (host:container):** 8002:8000
- **Principais variáveis de ambiente:**
    - `DATABASE_URL` (ex: postgresql+asyncpg://patient:patient_pass@db-patient:5432/patient_db)
    - `RABBITMQ_URL` (ex: amqp://promptuario:promptuario_pass@rabbitmq:5672/)
    - `JWT_SECRET_KEY`, `JWT_ALGORITHM`
    - `SERVICE_NAME`, `LOG_LEVEL`

Inclua estes detalhes nas seções de Quickstart e exemplos de `docker-compose`/`.env`.

---

# Quickstart padronizado

```bash
curl http://localhost:8002/healthz
curl http://localhost:8002/docs
```

Via gateway, os recursos de paciente ficam em `http://localhost:8000/api/v1/patients/*`.
```
> **Atualização de arquitetura (05/12/2026):** o domínio de pacientes vigente está em `backend-java/patient-clinical-service`, unificado com Clinical e exposto internamente pelo Gateway na porta `8002`. Os exemplos FastAPI deste documento são históricos.
