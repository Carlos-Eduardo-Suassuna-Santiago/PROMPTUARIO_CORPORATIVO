# ETAPA 6 — AI SERVICE (PYTHON / FASTAPI)

> **Implementação vigente:** o AI Service continua em Python/FastAPI no diretório `backend-java/ai-service`, publicado externamente na porta `8004`. A persistência principal é MongoDB `ai_db`, com Redis/RabbitMQ para estado e processamento assíncrono.
>
> As seções devem ser conferidas contra o código atual de `backend-java/ai-service` e `backend-java/docker-compose.yml`; exemplos de estrutura que não existirem no diretório atual são históricos.

## 0. Implementação vigente

O AI Service é o único serviço Python/FastAPI mantido na arquitetura atual. Ele está em `backend-java/ai-service`, roda em Python 3.12, escuta na porta `8000` dentro do container e é publicado pelo compose na porta `8004`. O acesso externo recomendado é pelo Gateway em `http://localhost:8000`.

O serviço executa análises clínicas assíncronas usando MongoDB, Redis, RabbitMQ e um provedor LLM compatível com a API da OpenAI. Não utiliza PostgreSQL, SQLAlchemy, Alembic, Celery ou uma arquitetura FastAPI distribuída em múltiplos serviços.

## 1. Estrutura real

```text
backend-java/ai-service/
├── Dockerfile
├── README.md
├── pytest.ini
├── requirements.txt
├── app/
│   ├── main.py
│   ├── config.py
│   ├── domain/
│   │   ├── schemas.py
│   │   └── services/ai_service.py
│   └── infrastructure/llm_client.py
└── tests/
    ├── test_ai_service.py
    ├── test_ai_integration_existing_db.py
    ├── test_llm_client.py
    └── test_schemas.py
```

O container copia `backend-java/shared` para `/app/shared`, pois o serviço reutiliza contratos de eventos, autenticação, observabilidade e métricas compartilhados.

## 2. Dependências implementadas

As versões oficiais estão em `backend-java/ai-service/requirements.txt`:

- FastAPI `0.115.5` e Uvicorn `0.32.1`;
- Motor `3.6.0` para MongoDB assíncrono;
- Pydantic `2.10.3` e pydantic-settings `2.6.1`;
- `aio-pika` para RabbitMQ;
- `redis[asyncio]` para cache;
- `httpx`, Tenacity e cliente HTTP para o provedor LLM;
- OpenTelemetry, Prometheus e JSON logging;
- JWT com `python-jose`.

Não documentar `requirements.txt` com dependências SQLAlchemy/Alembic: elas não fazem parte deste módulo implementado.

## 3. Endpoints implementados

O router é registrado com o prefixo `/api/v1` e possui o grupo `/ai`.

| Método | Endpoint | Autorização | Comportamento |
|---|---|---|---|
| `POST` | `/api/v1/ai/analyze` | `DOCTOR` ou `ADMIN` | Cria job e retorna `202` com `job_id` e status `PENDING`. |
| `GET` | `/api/v1/ai/jobs/{job_id}` | `DOCTOR` ou `ADMIN` | Consulta o job e seu resultado/status. |
| `GET` | `/api/v1/ai/records/{record_id}/analyses` | `DOCTOR` ou `ADMIN` | Lista análises do prontuário. |
| `GET` | `/api/v1/ai/debug/errors` | rota de diagnóstico | Lista até cinco jobs `FAILED`; uso interno/diagnóstico. |
| `GET` | `/healthz` | público | Retorna status, configuração do LLM, modelo, circuit breaker e métricas do cliente. |

O corpo de `POST /api/v1/ai/analyze` é validado por `AnalysisRequest` e aceita exatamente:

```json
{
  "analysis_type": "DRUG_INTERACTION_CHECK",
  "patient_id": "patient-id",
  "record_id": "record-id",
  "context": {
    "medications": [],
    "allergies": []
  }
}
```

Os tipos de análise implementados são `DRUG_INTERACTION_CHECK`, `SYMPTOM_ANALYSIS` e `CLINICAL_SUMMARY`. A resposta do LLM é validada por `DrugInteractionResponse`, `SymptomAnalysisResponse` ou `ClinicalSummaryResponse`, conforme o tipo.

## 4. Processamento dos jobs

`AIService` persiste os jobs na coleção MongoDB `analysis_jobs` com status `PENDING`, `RUNNING`, `COMPLETED` ou `FAILED`. O fluxo é:

```text
POST /analyze
   -> cria job no MongoDB
   -> inicia execução assíncrona
   -> verifica cache Redis
   -> chama LLM ou resposta simulada
   -> valida schema Pydantic
   -> gera explanation e risk_level
   -> salva resultado
   -> publica AnalysisCompleted
```

Há índices para `patient_id`, `record_id`, `status`, `created_at` e `source_event_id`. Eventos repetidos são deduplicados por `source_event_id`.

Quando `LLM_API_KEY` não está configurada, o serviço retorna respostas simuladas válidas e deixa explícito no disclaimer que a análise real não foi executada.

## 5. LLM, cache e resiliência

`app/infrastructure/llm_client.py` implementa cliente para APIs compatíveis com OpenAI com:

- retry com backoff exponencial via Tenacity;
- circuit breaker `CLOSED`, `OPEN` e `HALF_OPEN`;
- timeout controlado;
- modo JSON opcional;
- validação dos schemas Pydantic;
- cache Redis por chave determinística;
- métricas de chamadas, erros, cache hit e duração.

Em falha de validação, circuito aberto ou erro após retries, o fluxo usa resposta simulada controlada, registra o erro e mantém o job rastreável.

## 6. Eventos RabbitMQ

No startup, o serviço cria `EventPublisher` e `EventConsumer` usando `RABBITMQ_URL`.

| Evento | Operação atual |
|---|---|
| `MedicalRecordCreatedEvent` | Consome e cria automaticamente análise `SYMPTOM_ANALYSIS`. |
| `PrescriptionGeneratedEvent` | Consome e cria automaticamente `DRUG_INTERACTION_CHECK`. |
| `AnalysisCompletedEvent` | Publica após conclusão da análise. |

O consumo é assíncrono e os handlers aceitam campos em camelCase ou snake_case para compatibilidade entre os serviços Java e Python.

## 7. Configuração e Docker

As configurações são carregadas por `app/config.py` com Pydantic Settings e `.env` local. Variáveis principais:

| Variável | Finalidade | Padrão |
|---|---|---|
| `SERVICE_NAME` | Nome do serviço | `ai-service` |
| `MONGODB_URL` | MongoDB | `mongodb://ai:ai_pass@localhost:27017/ai_db?authSource=admin` |
| `RABBITMQ_URL` | RabbitMQ | `amqp://promptuario:promptuario_pass@localhost:5672/` |
| `REDIS_URL` | Redis | `redis://localhost:6379/2` |
| `JWT_SECRET_KEY` | Assinatura JWT | obrigatório |
| `JWT_ALGORITHM` | Algoritmo JWT | `HS256` |
| `LLM_API_KEY` | Chave do provedor LLM | vazio = modo simulado |
| `LLM_API_BASE_URL` | URL compatível com OpenAI | `https://api.openai.com/v1` |
| `LLM_MODEL` | Modelo usado | `gpt-4o-mini` |
| `LLM_MAX_TOKENS` | Limite de tokens | `1000` |
| `LLM_TIMEOUT_SECONDS` | Timeout do LLM | `60` |
| `ANALYSIS_TIMEOUT_SECONDS` | Timeout total | `120` |
| `LLM_CACHE_TTL_SECONDS` | TTL do cache | `3600` |

O `Dockerfile` usa `python:3.12-slim`, instala `requirements.txt`, copia `shared` e `app`, expõe `8000`, possui health check em `/healthz` e inicia um worker Uvicorn.

## 8. Execução e testes

Execução local do serviço:

```bash
cd backend-java/ai-service
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8004
```

Execução pelo compose:

```bash
cd backend-java
docker compose up -d --build ai-service
```

Testes:

```bash
cd backend-java/ai-service
pytest -q
```

## Conteúdo histórico — planejamento anterior

As seções abaixo são preservadas apenas para rastreabilidade. Elas não devem ser usadas como fonte para criar novos diretórios, dependências, modelos de banco ou workers. Em caso de divergência, prevalecem `backend-java/ai-service`, `requirements.txt`, `app/main.py`, `app/config.py`, `backend-java/shared` e `backend-java/docker-compose.yml`.

# 1. OBJETIVO

O `ai-service` será responsável por:

* Geração de resumos clínicos
* Simulação NLP
* Sugestões diagnósticas
* Processamento assíncrono
* Consumo de eventos clínicos
* Geração de insights
* Pipeline de IA desacoplado

---

# RESPONSABILIDADES

| Módulo                 | Responsabilidade       |
| ---------------------- | ---------------------- |
| NLP Engine             | Processamento textual  |
| Clinical Summary       | Resumo clínico         |
| Diagnostic Suggestions | Sugestões diagnósticas |
| Insight Generator      | Insights clínicos      |
| Async Consumers        | Consumo RabbitMQ       |
| AI Abstraction         | Provider abstraction   |

---

# 2. CLEAN ARCHITECTURE

```mermaid
graph TD

API[API Layer]

SERVICE[AI Service Layer]

NLP[NLP Engine]

ABSTRACTION[AI Provider Abstraction]

RABBIT[(RabbitMQ)]

DB[(PostgreSQL)]

API --> SERVICE

SERVICE --> NLP

SERVICE --> ABSTRACTION

SERVICE --> DB

RABBIT --> SERVICE
```

---

# 3. ESTRUTURA DO PROJETO

```text
ai-service/
├── app/
│
│   ├── api/
│   │   ├── router.py
│   │   └── v1/
│   │       ├── summary_routes.py
│   │       └── suggestion_routes.py
│   │
│   ├── core/
│   │   ├── config.py
│   │   ├── database.py
│   │   └── logging.py
│   │
│   ├── domain/
│   │   ├── models/
│   │   │   ├── clinical_summary.py
│   │   │   └── diagnostic_suggestion.py
│   │   │
│   │   └── enums/
│   │       └── insight_type.py
│   │
│   ├── schemas/
│   │   ├── summary_schema.py
│   │   └── suggestion_schema.py
│   │
│   ├── repositories/
│   │   ├── summary_repository.py
│   │   └── suggestion_repository.py
│   │
│   ├── services/
│   │   ├── ai_service.py
│   │   ├── summary_service.py
│   │   ├── suggestion_service.py
│   │   └── insight_service.py
│   │
│   ├── providers/
│   │   ├── base_provider.py
│   │   ├── local_nlp_provider.py
│   │   └── openai_provider.py
│   │
│   ├── messaging/
│   │   ├── rabbitmq.py
│   │   ├── consumer.py
│   │   └── handlers.py
│   │
│   ├── workers/
│   │   └── ai_worker.py
│   │
│   └── main.py
│
├── alembic/
├── Dockerfile
├── requirements.txt
├── docker-compose.yml
└── .env
```

---

# 4. REQUIREMENTS.TXT

```txt
fastapi
uvicorn[standard]

sqlalchemy
psycopg2-binary
alembic

pydantic
pydantic-settings

pika

httpx

asyncio

python-dotenv
```

---

# 5. CONFIGURAÇÃO

# app/core/config.py

```python
from pydantic_settings import BaseSettings


class Settings(BaseSettings):

    DATABASE_URL: str

    RABBITMQ_URL: str

    OPENAI_API_KEY: str | None = None

    AI_PROVIDER: str = "local"

    class Config:
        env_file = ".env"


settings = Settings()
```

---

# 6. DATABASE

# app/core/database.py

```python
from sqlalchemy import create_engine

from sqlalchemy.orm import declarative_base
from sqlalchemy.orm import sessionmaker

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

# 7. CLINICAL SUMMARY MODEL

# app/domain/models/clinical_summary.py

```python
import uuid

from sqlalchemy import Column
from sqlalchemy import Text
from sqlalchemy import DateTime

from sqlalchemy.sql import func

from sqlalchemy.dialects.postgresql import UUID

from app.core.database import Base


class ClinicalSummary(Base):

    __tablename__ = "clinical_summaries"

    id = Column(
        UUID(as_uuid=True),
        primary_key=True,
        default=uuid.uuid4
    )

    medical_record_id = Column(
        UUID(as_uuid=True),
        nullable=False
    )

    summary = Column(Text, nullable=False)

    created_at = Column(
        DateTime(timezone=True),
        server_default=func.now()
    )
```

---

# 8. DIAGNOSTIC SUGGESTION MODEL

# app/domain/models/diagnostic_suggestion.py

```python
import uuid

from sqlalchemy import Column
from sqlalchemy import Text
from sqlalchemy import Float
from sqlalchemy import DateTime

from sqlalchemy.sql import func

from sqlalchemy.dialects.postgresql import UUID

from app.core.database import Base


class DiagnosticSuggestion(Base):

    __tablename__ = "diagnostic_suggestions"

    id = Column(
        UUID(as_uuid=True),
        primary_key=True,
        default=uuid.uuid4
    )

    medical_record_id = Column(
        UUID(as_uuid=True),
        nullable=False
    )

    suggestion = Column(Text, nullable=False)

    confidence_score = Column(Float)

    created_at = Column(
        DateTime(timezone=True),
        server_default=func.now()
    )
```

---

# 9. SCHEMAS

# app/schemas/summary_schema.py

```python
from uuid import UUID

from pydantic import BaseModel


class SummaryResponse(BaseModel):

    id: UUID

    medical_record_id: UUID

    summary: str

    class Config:
        from_attributes = True
```

---

# app/schemas/suggestion_schema.py

```python
from uuid import UUID

from pydantic import BaseModel


class SuggestionResponse(BaseModel):

    id: UUID

    suggestion: str

    confidence_score: float

    class Config:
        from_attributes = True
```

---

# 10. AI PROVIDER ABSTRACTION

# app/providers/base_provider.py

```python
from abc import ABC
from abc import abstractmethod


class BaseAIProvider(ABC):

    @abstractmethod
    async def generate_summary(self, text: str):
        pass

    @abstractmethod
    async def generate_suggestion(self, text: str):
        pass
```

---

# 11. LOCAL NLP PROVIDER

# app/providers/local_nlp_provider.py

```python
from app.providers.base_provider import BaseAIProvider


class LocalNLPProvider(BaseAIProvider):

    async def generate_summary(self, text: str):

        return (
            "Clinical Summary: "
            + text[:300]
        )

    async def generate_suggestion(self, text: str):

        if "fever" in text.lower():
            return {
                "suggestion": "Possible infection",
                "confidence": 0.83
            }

        return {
            "suggestion": "Further evaluation required",
            "confidence": 0.55
        }
```

---

# 12. AI SERVICE

---

# Detalhes de implementação (extraído do ambiente)

- **Base path:** /api/v1 (rotas internas adicionais começam com `/ai`, ex: `/api/v1/ai/analyze`)
- **Health endpoint:** /healthz
- **Host port mapping (host:container):** 8004:8000
- **Principais variáveis de ambiente:**
    - `MONGODB_URL` (ex: mongodb://ai:ai_pass@db-ai:27017/ai_db?authSource=admin)
    - `RABBITMQ_URL` (ex: amqp://promptuario:promptuario_pass@rabbitmq:5672/)
    - `REDIS_URL` (ex: redis://redis:6379/2)
    - `LLM_API_KEY`, `LLM_MODEL`
    - `JWT_SECRET_KEY`, `JWT_ALGORITHM`
    - `SERVICE_NAME`, `LOG_LEVEL`

Use estes valores para gerar exemplos de `.env` e instruções de deploy locais/CI.

---

# Quickstart padronizado

```bash
curl http://localhost:8004/healthz
curl http://localhost:8004/docs
```

Via gateway, a análise de IA fica em `http://localhost:8000/api/v1/ai/analyze`.
> **Atualização de arquitetura (05/12/2026):** o AI Service continua sendo o serviço Python/FastAPI vigente em `backend-java/ai-service`, exposto pelo Gateway na porta `8004`. As referências a workers e integrações da arquitetura anterior devem ser conferidas contra o código atual.
