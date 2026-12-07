# ETAPA 10 — INFRAESTRUTURA DISTRIBUÍDA

> **Referência vigente:** a infraestrutura executável é `backend-java/docker-compose.yml`. Ela usa containers Spring Boot/Java 21 para Gateway, IAM, Patient-Clinical, Reporting e Backup, AI em Python/FastAPI, PostgreSQL, MongoDB, Redis, RabbitMQ, MinIO, Prometheus, Grafana, Jaeger, OTEL Collector, Mailpit e exporters. Patient/Clinical compartilham `patient_clinical_db`; não existe `clinical-service:8003`.

## Implementação vigente

A infraestrutura executável do sistema está concentrada em `backend-java/docker-compose.yml`. O frontend é um projeto separado em `frontend/` e acessa o Gateway; não existe uma árvore `backend/` com seis serviços Python independentes.

### Hierarquia real dos repositórios e módulos

```text
Integrador_Corporativo/
├── backend-java/
│   ├── docker-compose.yml
│   ├── gateway/                    # Spring Cloud Gateway / Java 21
│   ├── iam-service/                # Spring Boot / Java 21
│   ├── patient-clinical-service/   # Patient + Clinical / Spring Boot / Java 21
│   ├── ai-service/                 # Python 3.12 / FastAPI
│   ├── reporting-service/          # Spring Boot / Java 21
│   ├── backup-service/             # Spring Boot / Java 21
│   ├── shared/                     # contratos e infraestrutura compartilhados do AI
│   ├── observability/
│   │   ├── prometheus/
│   │   └── grafana/provisioning/
│   └── scripts/
├── frontend/                       # React 18 / TypeScript / Vite / Tailwind
├── DOCUMENTATION/
└── .github/workflows/              # backend-ci, docker-build e deploy
```

### Topologia executável

```mermaid
flowchart TB
    F[Frontend React :3000] --> G[Gateway Spring Cloud :8000]

    G --> I[IAM :8001]
    G --> PC[Patient-Clinical :8002]
    G --> AI[AI FastAPI :8004]
    G --> R[Reporting :8005]

    I --> DBI[(PostgreSQL db-iam\niam_db)]
    PC --> DBPC[(PostgreSQL db-patient-clinical\npatient_clinical_db)]
    R --> DBR[(PostgreSQL db-reporting\nreporting_db)]
    AI --> DBA[(MongoDB db-ai\nai_db)]

    I --> REDIS[Redis :6379]
    G --> REDIS
    AI --> REDIS
    I --> MQ[RabbitMQ :5672\nManagement :15672]
    PC --> MQ
    AI --> MQ
    PC --> S3[MinIO :9000\nConsole :9001]

    PROM[Prometheus :9090] --> G
    PROM --> I
    PROM --> PC
    PROM --> AI
    PROM --> R
    G --> OTEL[OTEL Collector :4317/:4318]
    I --> OTEL
    PC --> OTEL
    AI --> OTEL
    OTEL --> J[Jaeger UI :16686]
```

## Serviços e portas reais

| Serviço | Imagem/build | Host:container | Função |
|---|---|---:|---|
| `gateway` | `backend-java/gateway/Dockerfile` | `8000:8000` | Entrada HTTP, JWT, CORS, rate limit e roteamento |
| `iam-service` | `backend-java/iam-service/Dockerfile` | `8001:8000` | Identidade, usuários e tokens |
| `patient-clinical-service` | `backend-java/patient-clinical-service/Dockerfile` | `8002:8000` | Domínios Patient e Clinical unificados |
| `ai-service` | `backend-java/ai-service/Dockerfile` | `8004:8000` | Análises FastAPI e jobs de IA |
| `reporting-service` | `backend-java/reporting-service/Dockerfile` | `8005:8000` | Jobs, estatísticas e relatórios |
| `backup-service` | `backend-java/backup-service/Dockerfile` | `8006:8000` | Backup/restore operacional |
| `db-iam` | PostgreSQL 15 Alpine | interno | `iam_db` |
| `db-patient-clinical` | PostgreSQL 15 Alpine | interno | `patient_clinical_db` |
| `db-reporting` | PostgreSQL 15 Alpine | interno | `reporting_db` |
| `db-ai` | MongoDB 7 | interno | `ai_db` |
| `redis` | Redis 7 Alpine | `6379:6379` | blacklist, rate limit e cache |
| `rabbitmq` | RabbitMQ 3.13 Management | `5672:5672`, `15672:15672` | mensageria e painel |
| `minio` | MinIO versionado | `9000:9000`, `9001:9001` | objetos e PDFs |
| `prometheus` | Prometheus 2.54.1 | `9090:9090` | métricas |
| `grafana` | Grafana 11.2.2 | `3001:3000` | dashboards |
| `jaeger` | Jaeger all-in-one 1.58 | `16686:16686`, `14250:14250` | tracing |
| `otel-collector` | OTEL Collector 0.105.0 | `4317:4317`, `4318:4318` | coleta OTLP |
| `mailpit` | Mailpit 1.20 | `8025:8025`, `1025:1025` | e-mail local |
| `postgres-exporter` | postgres exporter 0.15.0 | `9187:9187` | métricas PostgreSQL |
| `mongodb-exporter` | MongoDB exporter 0.44 | `9216:9216` | métricas MongoDB |
| `node-exporter` | node exporter | `9100:9100` | métricas do host |

Não existe `clinical-service`, `db-clinical`, `db-patient`, porta `8003`, Loki ou Alertmanager no Compose vigente.

## Persistência e volumes

```text
backend-java/docker-compose.yml
├── db-iam              -> iam_data
├── db-patient-clinical -> patient_clinical_data
├── db-reporting        -> reporting_data
├── db-ai               -> ai_data
├── redis               -> redis_data
├── rabbitmq            -> rabbitmq_data
├── minio               -> minio_data
├── backup-service      -> backup_data
├── prometheus          -> prometheus_data
└── grafana             -> grafana_data
```

As migrações de schema pertencem aos próprios serviços: Flyway no IAM, Patient-Clinical e Reporting. O AI usa a coleção MongoDB `analysis_jobs`; Redis, RabbitMQ e MinIO são serviços compartilhados de infraestrutura.

## Conectividade interna

Dentro da rede Docker, os serviços usam nomes DNS do Compose e a porta interna `8000`:

```text
gateway -> http://iam-service:8000
        -> http://patient-clinical-service:8000
        -> http://ai-service:8000
        -> http://reporting-service:8000

iam-service              -> db-iam:5432, redis:6379, rabbitmq:5672
patient-clinical-service -> db-patient-clinical:5432, rabbitmq:5672, minio:9000
ai-service               -> db-ai:27017, redis:6379, rabbitmq:5672
reporting-service        -> db-reporting:5432
backup-service           -> bancos, MinIO e volumes conforme configuração de backup
```

O compose usa `depends_on` com health checks para bancos, Redis, RabbitMQ e MinIO antes de iniciar os serviços dependentes.

## Health checks e observabilidade

Os serviços HTTP Java/Python possuem `/healthz`; o Gateway também fornece `/healthz/services`, que consulta IAM, Patient-Clinical, AI e Reporting. O Prometheus lê os endpoints de métricas e os exporters. O tracing é encaminhado ao OTEL Collector e ao Jaeger.

## Execução oficial

```bash
cd backend-java
docker compose up -d --build
docker compose ps
curl http://localhost:8000/healthz
curl http://localhost:8000/healthz/services
```

Para subir somente um serviço e suas dependências:

```bash
docker compose up -d --build gateway
docker compose up -d --build patient-clinical-service
```

As credenciais padrão do compose (`iam_pass`, `clinical_pass`, `reporting_pass`, `ai_pass` e `promptuario_pass`) são apenas para desenvolvimento e devem ser substituídas por variáveis seguras em produção.

## Conteúdo histórico

As seções abaixo são preservadas apenas para rastreabilidade do planejamento anterior. Elas contêm exemplos de seis serviços Python, bancos Patient/Clinical separados, Celery e URLs `postgresql+asyncpg` que não representam a infraestrutura implementada. Em caso de divergência, prevalecem `backend-java/docker-compose.yml`, os Dockerfiles dos módulos e esta seção vigente.

# 1. OBJETIVO

A infraestrutura será responsável por:

* Orquestração distribuída
* Comunicação entre microservices
* Persistência desacoplada
* Event-driven messaging
* Reverse proxy
* Service discovery
* Escalabilidade horizontal
* Isolamento de contexto
* Deploy consistente

---

# 2. VISÃO GERAL DA INFRAESTRUTURA

```mermaid
graph TD

CLIENT[Frontend React]

GATEWAY[API Gateway]

IAM[IAM Service]
PATIENT[Patient Service]
CLINICAL[Clinical Service]
AI[AI Service]
REPORTING[Reporting Service]

RABBIT[RabbitMQ]

IAMDB[(IAM DB - PostgreSQL)]
PATIENTDB[(Patient DB - PostgreSQL)]
CLINICALDB[(Clinical DB - PostgreSQL)]
REPORTINGDB[(Reporting DB - PostgreSQL)]
AIDB[(AI DB - MongoDB)]

CLIENT --> GATEWAY

GATEWAY --> IAM
GATEWAY --> PATIENT
GATEWAY --> CLINICAL
GATEWAY --> AI
GATEWAY --> REPORTING

IAM --> IAMDB
PATIENT --> PATIENTDB
CLINICAL --> CLINICALDB
REPORTING --> REPORTINGDB
AI --> AIDB

IAM --> RABBIT
PATIENT --> RABBIT
CLINICAL --> RABBIT
AI --> RABBIT
REPORTING --> RABBIT
```

---

# 3. MAPEAMENTO DE PORTAS (host:container)

| Serviço | Porta Host | Porta Container | Health Check |
|---------|-----------|----------------|--------------|
| gateway | 8000 | 8000 | /healthz |
| iam-service | 8001 | 8000 | /healthz |
| patient-clinical-service | 8002 | 8000 | /healthz |
| ai-service | 8004 | 8000 | /healthz |
| reporting-service | 8005 | 8000 | /healthz |
| redis | 6379 | 6379 | redis-cli ping |
| rabbitmq | 5672/15672 | 5672/15672 | rabbitmq-diagnostics ping |
| minio | 9000/9001 | 9000/9001 | curl /minio/health/live |
| prometheus | 9090 | 9090 | - |
| grafana | 3001 | 3000 | - |
| jaeger | 16686 | 16686 | - |

---

# 4. DOCKER COMPOSE REAL

O `docker-compose.yml` vigente do projeto está em `backend-java/docker-compose.yml` e utiliza os seguintes padrões:

## Credenciais

| Componente | Usuário | Senha |
|-----------|---------|-------|
| RabbitMQ | promptuario | promptuario_pass |
| MinIO | promptuario | promptuario_pass |
| db-iam | iam | iam_pass |
| db-patient | patient | patient_pass |
| db-clinical | clinical | clinical_pass |
| db-reporting | reporting | reporting_pass |
| db-ai (MongoDB) | ai | ai_pass |

## URLs de Conexão (padrão)

```text
IAM:      postgresql+asyncpg://iam:iam_pass@db-iam:5432/iam_db
Patient:  postgresql+asyncpg://patient:patient_pass@db-patient:5432/patient_db
Clinical: postgresql+asyncpg://clinical:clinical_pass@db-clinical:5432/clinical_db
Reporting:postgresql+asyncpg://reporting:reporting_pass@db-reporting:5432/reporting_db
AI:       mongodb://ai:ai_pass@db-ai:27017/ai_db?authSource=admin
Redis:    redis://redis:6379/0
RabbitMQ: amqp://promptuario:promptuario_pass@rabbitmq:5672/
```

## Serviços do docker-compose.yml real

```yaml
services:
  # ─── DATABASES ────────────────────────────────────────────────
  db-iam:       # postgres:15-alpine, user: iam, db: iam_db
  db-patient:   # postgres:15-alpine, user: patient, db: patient_db
  db-clinical:  # postgres:15-alpine, user: clinical, db: clinical_db
  db-reporting: # postgres:15-alpine, user: reporting, db: reporting_db
  db-ai:        # mongo:7, user: ai, db: ai_db

  # ─── INFRASTRUCTURE ───────────────────────────────────────────
  redis:        # redis:7-alpine, port 6379
  rabbitmq:     # rabbitmq:3.13-management-alpine, ports 5672+15672
  minio:        # minio/minio:latest, ports 9000+9001

  # ─── MICROSERVICES ────────────────────────────────────────────
  iam-service:       # porta 8001:8000
  patient-clinical-service: # porta 8002:8000
  ai-service:        # porta 8004:8000
  reporting-service: # porta 8005:8000
  backup-service:    # backup e restore operacional

  # ─── API GATEWAY ──────────────────────────────────────────────
  gateway:       # porta 8000:8000

  # ─── OBSERVABILITY ────────────────────────────────────────────
  prometheus:    # prom/prometheus:v2.54.1, porta 9090
  grafana:       # grafana/grafana:11.2.2, porta 3001:3000
  jaeger:        # jaegertracing/all-in-one:1.58, porta 16686
  otel-collector:# otel/opentelemetry-collector-contrib:0.105.0, porta 4317

  # ─── BACKUP ───────────────────────────────────────────────────
  backup-service: # backup automatizado para MinIO
```

---

# 5. DOCKERFILES

## backend-java/*/Dockerfile (padrão)

```dockerfile
FROM python:3.12-slim

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY . .

EXPOSE 8000

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
```

## Frontend Dockerfile

```dockerfile
FROM node:20 AS build
WORKDIR /app
COPY package*.json ./
RUN npm install
COPY . .
RUN npm run build

FROM nginx:stable-alpine
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
```

---

# 6. RABBITMQ SETUP

## Exchanges

| Exchange | Tipo |
| -------- | ---- |
| promptuario.iam | topic |
| promptuario.patient | topic |
| promptuario.clinical | topic |
| promptuario.ai | topic |
| promptuario.reporting | topic |
| promptuario.dlx | Dead Letter Exchange |

## Filas por Serviço

| Queue | Consumer |
| ----- | -------- |
| patient.iam.* | Patient Service |
| clinical.patient.* | Clinical Service |
| ai.clinical.* | AI Service |
| reporting.clinical.* | Reporting Service |

---

# 7. REDIS USAGE

| Finalidade | Chave | TTL |
|-----------|-------|-----|
| Blacklist JWT | blacklist:{token} | Variável |
| Rate Limiting | rate_limit:{user_id}:{ip} | 60s |
| Celery Broker | (default) | - |
| Cache de Jobs | (variável) | Variável |

---

# 8. MINIO BUCKETS

| Bucket | Finalidade |
|--------|-----------|
| prescriptions | PDFs de prescrições |
| reports | Relatórios exportados (CSV/PDF) |
| backups | Backups automáticos |

---

# Quickstart padronizado

```bash
cd backend
docker compose up -d

# Verificar health checks
curl http://localhost:8000/healthz
curl http://localhost:8001/healthz
curl http://localhost:8002/healthz
curl http://localhost:8002/healthz
curl http://localhost:8004/healthz
curl http://localhost:8005/healthz
```

O conjunto acima valida a infraestrutura principal no mesmo layout usado pelo `docker-compose.yml` do backend.
> **Atualização de arquitetura (05/12/2026):** a referência operacional atual é `backend-java/docker-compose.yml`. Patient e Clinical foram unificados em `patient-clinical-service` (`8002`), os serviços principais migraram para Spring Boot/Java 21 e o AI Service permanece Python/FastAPI. Os workers Celery e o `clinical-service:8003` descritos nas seções históricas não fazem parte da stack atual.
