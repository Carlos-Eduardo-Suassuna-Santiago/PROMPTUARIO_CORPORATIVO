# ETAPA 5 — CLINICAL DOMAIN (PATIENT-CLINICAL SERVICE / SPRING BOOT)

> **Implementação vigente:** o domínio Clinical está unificado em `backend-java/patient-clinical-service`, com Spring Boot/Java 21, PostgreSQL `patient_clinical_db`, Flyway, JPA, RabbitMQ e MinIO. Não existe `clinical-service` separado nem porta `8003`.
>
> As seções FastAPI abaixo são históricas. Para estrutura, rotas, entidades, listeners e configuração, prevalecem o código, `pom.xml`, `application.yml`, migrações e `backend-java/docker-compose.yml`.

## Documento unificado vigente

Esta etapa não representa mais um serviço independente. O domínio Clinical foi incorporado ao mesmo módulo Spring Boot do domínio Patient:

```text
backend-java/patient-clinical-service/
├── modules/patient/
└── modules/clinical/
```

O serviço escuta na porta `8000` dentro do container e é publicado como `8002:8000` no `backend-java/docker-compose.yml`. Ele usa Java 21, Spring Boot 3.3.4, Spring Web, JPA, PostgreSQL, Flyway, Spring Security/JWT, RabbitMQ, MinIO/S3, geração de PDF e Actuator/Prometheus.

Não existe `clinical-service` separado, banco Clinical independente, container Clinical, porta `8003`, aplicação FastAPI, Uvicorn ou worker Celery para este domínio.

### Fonte canônica

A documentação completa e vigente do módulo unificado está em [ETAPA 4 — Patient Domain / Patient-Clinical Service](ETAPA_4_Patient_Service_Fastapi_Clean_Architecture.md). Ela contém:

- estrutura real de `modules/patient`, `modules/clinical` e `shared`;
- controllers e rotas de pacientes, agenda, consultas, prontuários, prescrições, exames e atestados;
- entidades, DTOs, repositórios e serviços implementados;
- migrações Flyway `V1__init_patient_clinical_schema.sql` e `V2__complete_appointment_when_record_created.sql`;
- eventos RabbitMQ e workers internos Spring AMQP para PDFs;
- configuração de PostgreSQL, MinIO, JWT, RabbitMQ, Actuator e testes Testcontainers;
- comandos Maven e execução pelo Docker Compose.

Em caso de divergência, a referência de implementação é `backend-java/patient-clinical-service/`, seguida pelo documento unificado da Etapa 4. O conteúdo FastAPI abaixo é mantido somente para rastreabilidade histórica.

## Conteúdo histórico — planejamento Clinical separado


# 1. OBJETIVO

O `clinical-service` será responsável por:

* Prontuários médicos
* Prescrições
* Upload de exames
* Histórico clínico
* Timeline médica
* Auditoria
* Publicação de eventos
* Integração com armazenamento S3-compatible

---

# 2. RESPONSABILIDADES DO SERVIÇO

| Domínio         | Responsabilidade      |
| --------------- | --------------------- |
| Medical Records | Evolução clínica      |
| Prescriptions   | Receita médica        |
| Exams           | Uploads e metadados   |
| Timeline        | Histórico consolidado |
| Audit Trail     | Rastreamento          |
| Storage         | Arquivos PDF          |
| Events          | RabbitMQ              |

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

S3[(MinIO/S3)]

API --> SERVICE
SERVICE --> REPOSITORY
SERVICE --> DOMAIN
REPOSITORY --> DB
SERVICE --> RABBIT
SERVICE --> S3
```
# 4. ESTRUTURA DO PROJETO

```text
clinical-service/
├── app/
│
│   ├── api/
│   │   ├── router.py
│   │   └── v1/
│   │       ├── medical_record_routes.py
│   │       ├── prescription_routes.py
│   │       └── exam_routes.py
│   │
│   ├── core/
│   │   ├── config.py
│   │   ├── database.py
│   │   ├── security.py
│   │   └── logging.py
│   │
│   ├── domain/
│   │   ├── models/
│   │   │   ├── medical_record.py
│   │   │   ├── prescription.py
│   │   │   ├── exam.py
│   │   │   └── audit_log.py
│   │   │
│   │   └── enums/
│   │       ├── exam_type.py
│   │       └── medical_record_status.py
│   │
│   ├── schemas/
│   │   ├── medical_record_schema.py
│   │   ├── prescription_schema.py
│   │   ├── exam_schema.py
│   │   └── audit_schema.py
│   │
│   ├── repositories/
│   │   ├── medical_record_repository.py
│   │   ├── prescription_repository.py
│   │   ├── exam_repository.py
│   │   └── audit_repository.py
│   │
│   ├── services/
│   │   ├── medical_record_service.py
│   │   ├── prescription_service.py
│   │   ├── exam_service.py
│   │   ├── timeline_service.py
│   │   └── audit_service.py
│   │
│   ├── storage/
│   │   ├── s3_client.py
│   │   └── storage_service.py
│   │
│   ├── messaging/
│   │   ├── rabbitmq.py
│   │   ├── producer.py
│   │   ├── consumer.py
│   │   └── events.py
│   │
│   ├── middleware/
│   │   └── auth_middleware.py
│   │
│   └── main.py
│
├── uploads/
├── alembic/
├── Dockerfile
├── requirements.txt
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

python-multipart

boto3

pika

python-dotenv
```

---

# 6. CONFIGURAÇÃO

# app/core/config.py

```python
from pydantic_settings import BaseSettings


class Settings(BaseSettings):

    DATABASE_URL: str

    JWT_SECRET_KEY: str

    RABBITMQ_URL: str

    S3_ENDPOINT: str

    S3_ACCESS_KEY: str

    S3_SECRET_KEY: str

    S3_BUCKET: str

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

# 8. MEDICAL RECORD MODEL

# app/domain/models/medical_record.py

```python
import uuid

from sqlalchemy import Column, String, Text, DateTime
from sqlalchemy.sql import func
from sqlalchemy.dialects.postgresql import UUID

from app.core.database import Base


class MedicalRecord(Base):
    __tablename__ = "medical_records"

    id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    appointment_id = Column(UUID(as_uuid=True), unique=True, nullable=False)
    patient_id = Column(UUID(as_uuid=True), nullable=False, index=True)
    doctor_id = Column(UUID(as_uuid=True), nullable=False, index=True)
    chief_complaint = Column(Text, nullable=False)
    anamnesis = Column(Text, nullable=True)
    physical_exam = Column(Text, nullable=True)
    diagnosis = Column(Text, nullable=True)
    diagnosis_codes = Column(Text, nullable=True)  # JSON array
    treatment_plan = Column(Text, nullable=True)
    observations = Column(Text, nullable=True)
    ai_analysis_id = Column(String(36), nullable=True)
    created_at = Column(DateTime(timezone=True), server_default=func.now())
    updated_at = Column(DateTime(timezone=True), server_default=func.now(), onupdate=func.now())
```


# 9. PRESCRIPTION MODEL

# app/domain/models/prescription.py

```python
import uuid

from sqlalchemy import Column
from sqlalchemy import Text
from sqlalchemy import DateTime

from sqlalchemy.sql import func

from sqlalchemy.dialects.postgresql import UUID

from app.core.database import Base


class Prescription(Base):
    __tablename__ = "prescriptions"

    id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    medical_record_id = Column(UUID(as_uuid=True), nullable=False)
    medication = Column(Text, nullable=False)
    dosage = Column(Text, nullable=False)
    instructions = Column(Text, nullable=False)
    created_at = Column(DateTime(timezone=True), server_default=func.now())
```

---

# 10. EXAM MODEL

# app/domain/models/exam.py

```python
import uuid

from sqlalchemy import Column
from sqlalchemy import String
from sqlalchemy import DateTime

from sqlalchemy.sql import func

from sqlalchemy.dialects.postgresql import UUID

from app.core.database import Base


class Exam(Base):

    __tablename__ = "exams"

    id = Column(
        UUID(as_uuid=True),
        primary_key=True,
        default=uuid.uuid4
    )

    medical_record_id = Column(
        UUID(as_uuid=True),
        nullable=False
    )

    exam_type = Column(String, nullable=False)

    file_url = Column(String, nullable=False)

    uploaded_by = Column(UUID(as_uuid=True))

    created_at = Column(
        DateTime(timezone=True),
        server_default=func.now()
    )
```

---

# 11. AUDIT LOG MODEL

# app/domain/models/audit_log.py

```python
import uuid

from sqlalchemy import Column, String, Text, DateTime, JSON
from sqlalchemy.sql import func
from sqlalchemy.dialects.postgresql import UUID

from app.core.database import Base


class AuditLog(Base):
    __tablename__ = "audit_logs"

    id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    operation = Column(String(50), nullable=False)
    entity_type = Column(String(100), nullable=False)
    entity_id = Column(String(36), nullable=False)
    user_id = Column(String(36), nullable=False)
    old_values = Column(JSON, nullable=True)
    new_values = Column(JSON, nullable=True)
    ip_address = Column(String(45), nullable=True)
    user_agent = Column(Text, nullable=True)
    status = Column(String(20), nullable=False, default="SUCCESS")
    error_reason = Column(Text, nullable=True)
    request_id = Column(String(36), nullable=True)
    timestamp = Column(DateTime(timezone=True), server_default=func.now())
    metadata = Column(JSON, nullable=True)
```
> **Atualização de arquitetura (05/12/2026):** Clinical foi unificado com Patient em `backend-java/patient-clinical-service:8002`. Não existe serviço Clinical separado na porta `8003`; os exemplos FastAPI deste documento são históricos.
