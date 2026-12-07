# ETAPA 7 — REPORTING SERVICE (SPRING BOOT / JAVA 21)

> **Implementação vigente:** Reporting está em `backend-java/reporting-service`, como Spring Boot/Java 21, com PostgreSQL `reporting_db`, Flyway/JPA, RabbitMQ e MinIO conforme o compose. O serviço é publicado na porta `8005` e acessado preferencialmente pelo Gateway.
>
> As seções FastAPI/Celery abaixo são históricas. A referência canônica é o código, `pom.xml`, `application.yml`, migrações e Dockerfile de `backend-java/reporting-service`.

## 0. Implementação vigente

O Reporting atual é um serviço Spring Boot 3.3.4 em Java 21 no diretório `backend-java/reporting-service`. Ele escuta na porta `8000` dentro do container e é publicado pelo compose na porta `8005` (`8005:8000`). O acesso externo recomendado é pelo Gateway em `http://localhost:8000`.

Este módulo não é FastAPI, não usa Celery, não possui `requirements.txt`, não usa SQLAlchemy e não possui integração S3/MinIO implementada no código atual. A coluna `s3_key` existe no schema para compatibilidade/evolução, mas o fluxo implementado retorna `result_data` diretamente.

## 1. Stack e estrutura real

| Categoria | Implementação |
|---|---|
| Runtime | Java 21, Spring Boot 3.3.4, Maven |
| HTTP | Spring Web e Jakarta Validation |
| Persistência | Spring JDBC (`JdbcTemplate`) e PostgreSQL |
| Migrações | Flyway Core e Flyway PostgreSQL |
| Processamento | `@Async` com executor `reportingExecutor` |
| Observabilidade | Spring Actuator e Micrometer Prometheus |
| Testes | Spring Boot Test, conforme a configuração do projeto |

```text
backend-java/reporting-service/
├── Dockerfile
├── pom.xml
└── src/main/
    ├── java/br/edu/ifrn/promptuario/reporting/
    │   ├── ReportingServiceApplication.java
    │   ├── config/AsyncConfig.java
    │   ├── service/
    │   │   ├── ReportService.java
    │   │   └── ReportNotFoundException.java
    │   └── web/
    │       ├── ApiExceptionHandler.java
    │       ├── HealthController.java
    │       ├── ReportController.java
    │       ├── ScheduleController.java
    │       └── WebhookController.java
    └── resources/
        ├── application.yml
        └── db/migration/V1__init_reporting_schema.sql
```

## 2. Relatórios e processamento assíncrono

`ReportService` aceita os tipos `CONSULTATIONS`, `PATIENTS`, `DOCTORS`, `PRESCRIPTIONS`, `CUSTOM` e `FULL_SYSTEM`. Os formatos aceitos são `JSON`, `CSV`, `PDF` e `XLSX`. A solicitação cria um registro em `report_jobs`, grava auditoria em `report_audit_logs` e retorna `202 Accepted` com `job_id` e status `PENDING`.

O executor assíncrono altera o job para `RUNNING`, consulta até 500 linhas de `daily_stats`, grava `result_data`, `row_count`, `completed_at` e status `COMPLETED`. Em falha, grava status `FAILED` e `error_message`. O parâmetro `REPORTING_WORKER_DELAY_MS` permite simular atraso do worker.

O fluxo atual não gera arquivos físicos, não executa um scheduler cron em background, não entrega webhooks e não publica eventos RabbitMQ. Agendamentos e webhooks possuem apenas persistência e endpoints CRUD; o endpoint de download devolve o resultado JSON e o formato registrado no job.

## 3. Endpoints implementados

### Relatórios — `/api/v1/reports`

| Método | Endpoint | Comportamento |
|---|---|---|
| `POST` | `/export` | Cria job de relatório; `202`. |
| `POST` | `/export/custom` | Cria job `CUSTOM` com nome de query parametrizado. |
| `POST` | `/export/multi-sheet` | Cria job `CUSTOM` em formato `XLSX`, limitado a 20 sheets. |
| `GET` | `/export/{id}` | Consulta job e resultado. |
| `GET` | `/export/{id}/download` | Retorna `result` e `format` somente quando concluído. |
| `GET` | `/consultations` | Consulta estatísticas de consultas por período. |
| `GET` | `/patients` | Consulta novos pacientes e total. |
| `GET` | `/doctors` | Consulta consultas por médico e período. |
| `GET` | `/summary` | Retorna consultas do dia, novos pacientes no mês e cancelamentos do dia. |

Os endpoints de criação usam o header `X-User-Id`, com valor padrão `system`, para auditoria. A autenticação/autorização de entrada é responsabilidade do Gateway; o módulo não possui uma cadeia Spring Security própria no `pom.xml` atual.

### Agendamentos — `/api/v1/schedules`

| Método | Endpoint | Comportamento |
|---|---|---|
| `POST` | `/` | Cria agendamento com cron de cinco campos. |
| `GET` | `/` | Lista com paginação `page`/`size` (máximo 100). |
| `GET` | `/{id}` | Consulta agendamento. |
| `PUT` | `/{id}` | Atualiza agendamento. |
| `DELETE` | `/{id}` | Remove agendamento. |

### Webhooks — `/api/v1/webhooks`

| Método | Endpoint | Comportamento |
|---|---|---|
| `POST` | `/` | Cria configuração de webhook. |
| `GET` | `/` | Lista configurações sem expor o segredo. |
| `GET` | `/{id}` | Consulta configuração sem expor o segredo. |
| `PUT` | `/{id}` | Atualiza configuração. |
| `DELETE` | `/{id}` | Remove configuração. |
| `GET` | `/{id}/deliveries` | Lista até 100 entregas registradas. |

Também existe `GET /healthz`. O Actuator expõe `health`, `info` e `prometheus` conforme `application.yml`.

## 4. Modelo de dados e migração

`V1__init_reporting_schema.sql` cria:

- `report_jobs`: jobs, status, formato, parâmetros, resultado e auditoria temporal;
- `report_schedules`: agendamentos, cron, destinatários e parâmetros;
- `daily_stats`: métricas diárias por tipo e entidade;
- `webhook_configs`: URLs, segredo, eventos e política de retry;
- `webhook_delivery_logs`: histórico das entregas;
- `report_audit_logs`: eventos de auditoria dos relatórios.

O banco é PostgreSQL `reporting_db`, acessado pelas variáveis `DB_REPORTING_HOST`, `DB_REPORTING_NAME`, `DB_REPORTING_USER` e `DB_REPORTING_PASSWORD`. O JAR usa Flyway para aplicar a migração na inicialização.

## 5. Configuração e Docker

O `application.yml` define `server.port=${SERVER_PORT:8000}`, nome `reporting-service`, datasource PostgreSQL, Flyway, Actuator e `app.worker-delay-ms=${REPORTING_WORKER_DELAY_MS:0}`.

O `Dockerfile` usa build multi-stage com Maven 3.9 e Eclipse Temurin 21 Alpine, executa o JAR com usuário não-root, expõe a porta `8000` e verifica `/healthz` no health check.

Execução local:

```bash
cd backend-java/reporting-service
mvn test
mvn verify
```

Execução via stack:

```bash
cd backend-java
docker compose up -d --build reporting-service
```

## Conteúdo histórico — planejamento FastAPI/Celery

As seções abaixo são preservadas apenas para rastreabilidade. Elas não descrevem o runtime atual. Em caso de divergência, prevalecem `backend-java/reporting-service`, `pom.xml`, `application.yml`, `V1__init_reporting_schema.sql`, `Dockerfile` e `backend-java/docker-compose.yml`.

# 1. OBJETIVO

O `reporting-service` será responsável por:

* Read models otimizados
* Analytics clínicos
* Dashboards
* Métricas operacionais
* Projeções assíncronas
* Queries agregadas
* Sincronização eventual
* CQRS-inspired architecture

O serviço NÃO será responsável por operações transacionais.

Ele consumirá eventos de domínio para construir modelos materializados.

---

# 2. RESPONSABILIDADES

| Módulo               | Responsabilidade           |
| -------------------- | -------------------------- |
| Projection Engine    | Atualização de read models |
| Analytics Engine     | Métricas agregadas         |
| Reporting API        | Endpoints analíticos       |
| Event Consumers      | Consumo RabbitMQ           |
| Read Database        | Dados desnormalizados      |
| Projection Rebuilder | Reprocessamento            |

---

# 3. ARQUITETURA CQRS-INSPIRED

```mermaid
graph TD

WRITE[Write Services]

RABBIT[(RabbitMQ)]

PROJECTION[Projection Engine]

READDB[(Reporting DB)]

API[Reporting API]

CLIENT[Frontend Dashboard]

WRITE --> RABBIT

RABBIT --> PROJECTION

PROJECTION --> READDB

CLIENT --> API

API --> READDB
```

---

# 4. ESTRUTURA DO PROJETO

```text
reporting-service/
├── app/
│
│   ├── api/
│   │   ├── router.py
│   │   └── v1/
│   │       ├── analytics_routes.py
│   │       ├── patient_reports_routes.py
│   │       └── clinical_reports_routes.py
│   │
│   ├── core/
│   │   ├── config.py
│   │   ├── database.py
│   │   └── logging.py
│   │
│   ├── domain/
│   │   └── models/
│   │       ├── patient_projection.py
│   │       ├── medical_record_projection.py
│   │       ├── prescription_projection.py
│   │       └── analytics_snapshot.py
│   │
│   ├── schemas/
│   │   ├── analytics_schema.py
│   │   
│   └── main.py

---

# Detalhes de implementação (extraído do ambiente)

- **Base path:** /api/v1 (endpoints expostos em `/api/v1/reports` e `/api/v1/reports/export`)
- **Health endpoint:** /healthz
- **Host port mapping (host:container):** 8005:8000
- **Principais variáveis de ambiente:**
	- `DATABASE_URL` (ex: postgresql+asyncpg://reporting:reporting_pass@db-reporting:5432/reporting_db)
	- `CELERY_BROKER_URL`, `CELERY_RESULT_BACKEND` (ex: redis://redis:6379/1)
	- `RABBITMQ_URL` (ex: amqp://promptuario:promptuario_pass@rabbitmq:5672/)
	- `S3_ENDPOINT`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`, `S3_BUCKET_REPORTS`
	- `JWT_SECRET_KEY`, `JWT_ALGORITHM`

Esses valores são necessários para a geração de relatórios assíncronos e para o worker Celery.

---

# Quickstart padronizado

```bash
curl http://localhost:8005/healthz
curl http://localhost:8005/docs
```

Via gateway, os relatórios ficam em `http://localhost:8000/api/v1/reports/*`.
```
> **Atualização de arquitetura (05/12/2026):** o Reporting vigente está em `backend-java/reporting-service` como Spring Boot/Java 21, na porta `8005`. Os exemplos FastAPI/Celery deste documento são históricos.
