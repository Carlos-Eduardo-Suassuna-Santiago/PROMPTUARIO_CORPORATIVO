# ETAPA 11 — OBSERVABILIDADE DISTRIBUÍDA

> **Implementação vigente:** o Compose atual ativa Prometheus, Grafana, Jaeger e OpenTelemetry Collector, além dos endpoints Actuator/Prometheus dos serviços Spring Boot. Loki e Alertmanager não estão definidos no `backend-java/docker-compose.yml`; exemplos FastAPI, Loki e Alertmanager abaixo são planejamento histórico.

## Implementação vigente

A observabilidade executável está em `backend-java/observability/` e é carregada pelo `backend-java/docker-compose.yml`. O modelo atual é baseado em métricas Prometheus, dashboards Grafana, tracing OTLP/Jaeger e coleta pelo OpenTelemetry Collector. Logs permanecem em stdout dos containers e não existe agregador Loki ativo.

### Hierarquia real dos repositórios

```text
Integrador_Corporativo/
├── backend-java/
│   ├── docker-compose.yml
│   ├── gateway/
│   ├── iam-service/
│   ├── patient-clinical-service/
│   ├── ai-service/
│   ├── reporting-service/
│   ├── backup-service/
│   ├── shared/
│   └── observability/
│       ├── OBSERVABILITY_BASELINE.md
│       ├── OBSERVABILITY_CUTOVER_REPORT.md
│       ├── SLO_DEFINITIONS.md
│       ├── otel-collector-config.yml
│       ├── prometheus/
│       │   ├── prometheus.yml
│       │   └── alerts.yml
│       └── grafana/provisioning/
│           ├── datasources/prometheus.yml
│           └── dashboards/
│               ├── dashboards.yml
│               ├── promptuario.json
│               ├── node-exporter.json
│               └── backup_dashboard.json
├── frontend/
├── DOCUMENTATION/
└── .github/workflows/
```

### Topologia implementada

```mermaid
flowchart TB
    subgraph REPO["backend-java/observability"]
        P_CFG["prometheus/prometheus.yml"]
        A_CFG["prometheus/alerts.yml"]
        O_CFG["otel-collector-config.yml"]
        G_CFG["grafana/provisioning"]
    end

    subgraph APPS["Serviços monitorados"]
        GW["gateway :8000\n/actuator/prometheus"]
        IAM["iam-service :8001\n/actuator/prometheus"]
        PC["patient-clinical-service :8002\n/actuator/prometheus"]
        AI["ai-service :8004\n/metrics"]
        RP["reporting-service :8005\n/actuator/prometheus"]
        BK["backup-service :8006\n/actuator/prometheus"]
        RMQ["RabbitMQ :15692\n/metrics"]
        PG["postgres-exporter :9187"]
        MG["mongodb-exporter :9216"]
        NODE["node-exporter :9100"]
    end

    PROM["Prometheus :9090"]
    GRAF["Grafana :3001\ncontainer :3000"]
    OTEL["OTEL Collector\n:4317 / :4318"]
    JAEGER["Jaeger :16686\nOTLP backend"]

    P_CFG --> PROM
    A_CFG --> PROM
    APPS --> PROM
    PROM --> GRAF
    APPS --> OTEL
    O_CFG --> OTEL
    OTEL --> JAEGER
    G_CFG --> GRAF
```

## Componentes ativos

| Componente | Imagem/versão | Porta publicada | Papel |
|---|---|---:|---|
| Prometheus | `prom/prometheus:v2.54.1` | `9090` | Scrape, armazenamento e regras |
| Grafana | `grafana/grafana:11.2.2` | `3001:3000` | Dashboards provisionados |
| Jaeger | `jaegertracing/all-in-one:1.58` | `16686`, `14250` | Visualização e backend de traces |
| OTEL Collector | `otel/opentelemetry-collector-contrib:0.105.0` | `4317`, `4318` | Recebe OTLP e exporta para Jaeger |
| PostgreSQL exporter | `quay.io/prometheuscommunity/postgres-exporter:v0.15.0` | `9187` | Métricas PostgreSQL |
| MongoDB exporter | `percona/mongodb_exporter:0.44` | `9216` | Métricas MongoDB |
| Node exporter | `prom/node-exporter:v1.8.2` | `9100` | Métricas do host |
| RabbitMQ | `rabbitmq:3.13-management-alpine` | `15692` interno | Métricas nativas do plugin Prometheus |

Loki, Alertmanager, Tempo e Elasticsearch não estão definidos no Compose atual. As regras em `prometheus/alerts.yml` são carregadas pelo Prometheus, mas não há Alertmanager ativo para encaminhar notificações.

## Métricas coletadas

O arquivo `prometheus/prometheus.yml` usa intervalo global de 15 segundos e coleta:

| Job | Target | Caminho |
|---|---|---|
| `gateway` | `gateway:8000` | `/actuator/prometheus` |
| `iam-service` | `iam-service:8000` | `/actuator/prometheus` |
| `patient-clinical-service` | `patient-clinical-service:8000` | `/actuator/prometheus` |
| `ai-service` | `ai-service:8000` | `/metrics` |
| `reporting-service` | `reporting-service:8000` | `/actuator/prometheus` |
| `backup-service` | `backup-service:8000` | `/actuator/prometheus` |
| `rabbitmq` | `rabbitmq:15692` | `/metrics` |
| `postgres` | `postgres-exporter:9187` | `/metrics` |
| `mongodb` | `mongodb-exporter:9216` | `/metrics` |
| `node-exporter` | `node-exporter:9100` | `/metrics` |

As aplicações Spring Boot usam Actuator/Micrometer; o AI Service expõe métricas Prometheus próprias. As regras existentes cobrem disponibilidade, erros HTTP, latência, RabbitMQ, PostgreSQL, MongoDB, login, IA, auditoria, circuit breakers, prescrições e backup.

## Tracing e correlação

`backend-java/observability/otel-collector-config.yml` recebe OTLP por gRPC (`4317`) e HTTP (`4318`), aplica `memory_limiter` e `batch`, e exporta traces para `jaeger:4317`. O Gateway também propaga `X-Request-Id`, `X-Correlation-Id` e `X-Forwarded-For` por `RequestTracingGlobalFilter`.

O fluxo vigente é:

```text
serviço/container
    -> OTLP gRPC ou HTTP
    -> otel-collector:4317/4318
    -> jaeger:4317
    -> http://localhost:16686
```

## Logs e auditoria

Não há pipeline Loki implementado. Os logs são emitidos para stdout/stderr dos containers e podem ser consultados com:

```bash
docker compose -f backend-java/docker-compose.yml logs -f gateway
docker compose -f backend-java/docker-compose.yml logs -f patient-clinical-service
```

Auditoria de negócio é persistida pelos próprios serviços, especialmente IAM e Patient-Clinical, em suas tabelas de auditoria. Isso é diferente de centralização de logs e não deve ser documentado como Loki.

## Health checks e retenção

Os serviços HTTP possuem `/healthz`; os serviços Spring Boot também expõem `/actuator/health`. O Gateway disponibiliza `/healthz/services` para consultar IAM, Patient-Clinical, AI e Reporting. O Prometheus usa retenção de 30 dias (`--storage.tsdb.retention.time=30d`) e volumes persistentes `prometheus_data` e `grafana_data`.

## Dashboards provisionados

O Grafana monta `backend-java/observability/grafana/provisioning` em modo somente leitura. Os dashboards atuais são:

- `promptuario.json` para a plataforma;
- `node-exporter.json` para métricas do host;
- `backup_dashboard.json` para backup e restore.

O datasource Prometheus é provisionado por `datasources/prometheus.yml`.

## Execução e validação

```bash
cd backend-java
docker compose up -d prometheus grafana jaeger otel-collector
docker compose ps
curl http://localhost:9090/-/healthy
curl http://localhost:16686
```

Para validar métricas de aplicação:

```bash
curl http://localhost:8000/actuator/prometheus
curl http://localhost:8004/metrics
curl http://localhost:8000/healthz/services
```

## Conteúdo histórico

As seções abaixo são preservadas apenas para rastreabilidade do planejamento anterior. Exemplos de FastAPI Instrumentator, `shared/logging/logger.py`, Loki, Alertmanager, Tempo e endpoints `/health/live`/`/health/ready` não são a configuração vigente. Em caso de divergência, prevalecem `backend-java/observability/`, `backend-java/docker-compose.yml`, os Actuator dos serviços Java e `backend-java/ai-service`.

# 1. OBJETIVO

A camada de observabilidade será responsável por:

* Monitoramento distribuído
* Logging centralizado
* Tracing distribuído
* Métricas operacionais
* Alertas
* Performance monitoring
* Diagnóstico de falhas
* Health monitoring
* Auditoria operacional

---

# 2. ARQUITETURA DE OBSERVABILIDADE

```mermaid
graph TD

SERVICES[Microservices]

PROMETHEUS[Prometheus]

GRAFANA[Grafana]

LOKI[Loki]

JAEGER[Jaeger]

OTEL[OpenTelemetry Collector]

ALERTMANAGER[Alertmanager]

SERVICES --> PROMETHEUS

SERVICES --> LOKI

SERVICES --> OTEL

OTEL --> JAEGER

PROMETHEUS --> GRAFANA

LOKI --> GRAFANA

JAEGER --> GRAFANA

PROMETHEUS --> ALERTMANAGER
```

---

# 3. COMPONENTES

| Componente          | Responsabilidade       |
| ------------------- | ---------------------- |
| Prometheus          | Metrics collection     |
| Grafana             | Dashboards             |
| Loki                | Log aggregation        |
| Jaeger              | Distributed tracing    |
| OpenTelemetry       | Instrumentação e coleta|
| Alertmanager        | Alert routing          |

---

# 4. ESTRATÉGIA DE LOGGING

# Structured Logging

Todos os serviços utilizarão:

* JSON logs
* Correlation IDs
* Trace IDs
* Structured fields
* Context propagation

---

# Exemplo de Log

```json
{
  "timestamp": "2026-05-10T12:00:00Z",
  "service": "clinical-service",
  "level": "INFO",
  "message": "Medical record created",
  "trace_id": "abc123",
  "patient_id": "uuid",
  "record_id": "uuid"
}
```

---

# 5. LOGGING ARCHITECTURE

```mermaid
graph TD

SERVICES[Services]

LOKI[Loki]

GRAFANA[Grafana]

SERVICES --> LOKI

LOKI --> GRAFANA
```

---

# 6. PYTHON LOGGING CONFIG

# shared/logging/logger.py

```python
import logging
import json_log_formatter

formatter = json_log_formatter.JSONFormatter()

json_handler = logging.StreamHandler()
json_handler.setFormatter(formatter)

logger = logging.getLogger("medical-platform")
logger.addHandler(json_handler)
logger.setLevel(logging.INFO)
```

---

# 7. REQUEST CORRELATION

# Middleware

```python
import uuid

from starlette.middleware.base import BaseHTTPMiddleware

class CorrelationIdMiddleware(BaseHTTPMiddleware):

    async def dispatch(
        self,
        request,
        call_next
    ):

        correlation_id = str(uuid.uuid4())

        request.state.correlation_id = correlation_id

        response = await call_next(request)

        response.headers[
            "X-Correlation-ID"
        ] = correlation_id

        return response
```

---

# 8. PROMETHEUS METRICS

# Objetivo

Coletar:

* Latência
* Throughput
* Error rate
* Queue metrics
* Database metrics
* API metrics

---

# FastAPI Metrics

## requirements.txt

```txt
prometheus-fastapi-instrumentator
```

---

# main.py

```python
from prometheus_fastapi_instrumentator import (
    Instrumentator
)

Instrumentator().instrument(app).expose(app)
```

---

# 9. MÉTRICAS IMPORTANTES

| Métrica                  | Tipo      |
| ------------------------ | --------- |
| http_requests_total      | Counter   |
| request_duration_seconds | Histogram |
| rabbitmq_queue_size      | Gauge     |
| db_connections           | Gauge     |
| auth_failures_total      | Counter   |

---

# 10. PROMETHEUS CONFIG

# prometheus.yml

```yaml
global:
  scrape_interval: 5s

scrape_configs:

  - job_name: "api-gateway"
    static_configs:
      - targets:
          - api-gateway:8000

  - job_name: "iam-service"
    static_configs:
      - targets:
          - iam-service:8001

  - job_name: "patient-clinical-service"
    static_configs:
      - targets:
          - patient-clinical-service:8002

  - job_name: "ai-service"
    static_configs:
      - targets:
          - ai-service:8004

  - job_name: "reporting-service"
    static_configs:
      - targets:
          - reporting-service:8005

  - job_name: "backup-service"
    static_configs:
      - targets:
          - backup-service:8006
```

---

# 11. GRAFANA DASHBOARDS

# Dashboards

| Dashboard   | Métricas          |
| ----------- | ----------------- |
| API Gateway | Requests, latency |
| IAM         | Auth failures     |
| Clinical    | Medical events    |
| RabbitMQ    | Queue depth       |
| PostgreSQL  | Connections       |

---

# Dashboard Architecture

```mermaid
graph TD

PROM[Prometheus]

LOKI[Loki]

TEMPO[Tempo]

GRAFANA[Grafana]

PROM --> GRAFANA

LOKI --> GRAFANA

TEMPO --> GRAFANA
```

---

# 12. HEALTH CHECKS

# Estratégia

Todos os serviços expõem:

```text
/health
```

---

# Exemplo

```python
@app.get("/health")

async def health_check():

    return {
        "status": "healthy"
    }
```

---

# Readiness vs Liveness

| Endpoint      | Uso                  |
| ------------- | -------------------- |
| /health/live  | Processo vivo        |
| /health/ready | Dependências prontas |

---

# 13. DISTRIBUTED TRACING (JAEGER + OPENTELEMETRY)

# Objetivo

Rastrear:

* Fluxo completo
* Requests distribuídos
* RabbitMQ propagation
* Service latency

---

# Arquitetura (Real)

O tracing distribuído é implementado via **OpenTelemetry Collector** + **Jaeger**:

```mermaid
sequenceDiagram

participant Frontend
participant Gateway
participant Clinical
participant RabbitMQ
participant AI

Frontend->>Gateway: Request
Gateway->>Clinical: Forward
Clinical->>RabbitMQ: Publish Event
RabbitMQ->>AI: Consume Event

Note over Gateway,AI: OpenTelemetry coleta spans
Note over Gateway,AI: Envia para OTel Collector (porta 4317)
Note over Gateway,AI: OTel Collector encaminha para Jaeger
```

---

# OpenTelemetry

## requirements.txt

```txt
opentelemetry-api
opentelemetry-sdk
opentelemetry-instrumentation-fastapi
```

---

# Instrumentação

```python
from opentelemetry.instrumentation.fastapi import (
    FastAPIInstrumentor
)

FastAPIInstrumentor.instrument_app(app)
```

---

# 14. ERROR TRACKING

# Estratégia

Capturar:

* Exceptions
* Timeouts
* Queue failures
* Database failures
> **Atualização de arquitetura (05/12/2026):** no Compose atual estão ativos Prometheus, Grafana, Jaeger e OpenTelemetry Collector. Loki e Alertmanager não estão definidos em `backend-java/docker-compose.yml`; os exemplos FastAPI deste documento são históricos e não representam todos os serviços atuais.
