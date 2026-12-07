# Representação da Arquitetura de Software

**Data da revisão:** 05 de dezembro de 2026
**Versão:** 2.0.0

Este documento consolida a arquitetura utilizada no **PROMPTUARIO** com base na implementação real do workspace.

---

## 1. Visão Geral

A solução adota uma arquitetura distribuída orientada a serviços, com separação por contexto de negócio e comunicação síncrona e assíncrona entre componentes.

### Características principais

- Backend híbrido: Spring Boot/Java 21 nos serviços migrados e Python/FastAPI no AI Service
- API Gateway como ponto único de entrada (JWT, rate limiting, circuit breaker, cache)
- JWT para autenticação e autorização com RBAC (4 roles)
- Database per service (4× PostgreSQL + 1× MongoDB)
- Comunicação orientada a eventos com RabbitMQ (topic exchanges + DLX)
- Processamento assíncrono com RabbitMQ e consumidores Spring AMQP; o AI Service possui processamento próprio
- Observabilidade distribuída: Prometheus, Grafana, Jaeger e OpenTelemetry Collector
- Infraestrutura containerizada com Docker Compose (20+ serviços)
- CI/CD via GitHub Actions (lint, testes, build Docker, deploy automático)

---

## 2. Estilo Arquitetural

| Camada | Papel |
|--------|-------|
| **Apresentação** | Frontend React 18 + TypeScript + Tailwind consumindo o Gateway |
| **Borda** | API Gateway com autenticação JWT, rate limiting (Redis), circuit breaker, cache GET e roteamento |
| **Domínio** | Gateway, IAM, Patient-Clinical, AI e Reporting; Backup é um serviço operacional |
| **Persistência** | Banco dedicado por serviço (PostgreSQL 15 ou MongoDB 7) |
| **Mensageria** | RabbitMQ 3.13 para eventos assíncronos com Dead Letter Queue |
| **Processamento** | RabbitMQ + Spring AMQP; workers internos no Patient-Clinical |
| **Armazenamento** | MinIO (S3-compatible) para prescrições, relatórios e backups |
| **Observabilidade** | Prometheus, Grafana, Jaeger e OpenTelemetry Collector |
| **CI/CD** | GitHub Actions para backend-java, build de imagens e deploy SSH |

---

## 3. Mapa de Serviços

| Serviço | Porta Host | Porta Container | Responsabilidade | Banco |
|---------|-----------|----------------|------------------|-------|
| **Gateway** | 8000 | 8000 | Entrada única, JWT validation, rate limiting, circuit breaker, cache GET, proxy reverso, health aggregation | Stateless (Redis) |
| **IAM** | 8001 | 8000 | Autenticação (login, OAuth2 Google, 2FA), refresh/logout, CRUD usuários, RBAC | PostgreSQL (iam_db) |
| **Patient-Clinical** | 8002 | 8000 | Pacientes, agendamentos, slots, prontuários, prescrições e certificados | PostgreSQL (patient_clinical_db) |
| **AI** | 8004 | 8000 | Análises clínicas assíncronas (drug interaction, symptoms, summary) com LLM | MongoDB (ai_db) |
| **Reporting** | 8005 | 8000 | Relatórios (CSV/JSON/PDF), dashboards, exportações, webhooks | PostgreSQL (reporting_db) |
| **Backup Service** | 8006 | 8000 | Backup e restore automatizado dos bancos para MinIO | - |

---

## 4. Fluxo de Comunicação

```mermaid
flowchart LR
    CLIENT[Frontend React] --> GATEWAY[API Gateway :8000]
    GATEWAY --> IAM[IAM :8001]
    GATEWAY --> PATIENT_CLINICAL[Patient-Clinical :8002]
    GATEWAY --> AI[AI :8004]
    GATEWAY --> REPORTING[Reporting :8005]

    IAM -->|JWT blacklist + rate limit + cache| REDIS[(Redis 7)]
    PATIENT_CLINICAL -->|events| RABBIT[(RabbitMQ 3.13)]
    AI -->|events| RABBIT
    RABBIT -->|consume| REPORTING
    RABBIT -->|consume| AI
    RABBIT -->|consume| PATIENT_CLINICAL
    REPORTING -->|store exports| MINIO[(MinIO S3)]
    PATIENT_CLINICAL -->|store prescriptions| MINIO
    BACKUP[Backup Service] --> MINIO

    AI --> AIDB[(MongoDB 7)]
    IAM --> IAMDB[(PostgreSQL 15)]
    PATIENT_CLINICAL --> PATIENT_CLINICALDB[(PostgreSQL 15)]
    REPORTING --> REPORTINGDB[(PostgreSQL 15)]

    GATEWAY -.->|metrics| PROM[Prometheus]
    IAM -.->|metrics| PROM
    PATIENT_CLINICAL -.->|metrics| PROM
    AI -.->|metrics| PROM
    REPORTING -.->|metrics| PROM
    RABBIT -.->|metrics| PROM

    PROM --> GRAFANA[Grafana]
    JAEGER[Jaeger] --> GRAFANA
    OTEL[OTEL Collector] --> JAEGER
    ALL -->|traces| OTEL
```

### Leitura do fluxo

- O **frontend** nunca acessa os serviços internos diretamente; tudo passa pelo Gateway.
- O **Gateway** valida JWT (com blacklist Redis), aplica rate limiting (300/min auth, 30/min anon, 120/min API Key), circuit breaker (3 falhas → open 30s), cache GET (TTL 60s com Gzip) e encaminha para o serviço correto com headers de contexto (X-User-Id, X-User-Role, X-User-Email).
- Serviços de domínio persistem dados em **bancos próprios** (database per service).
- Eventos de negócio seguem para o **RabbitMQ** para comunicação assíncrona e redução de acoplamento.
- O Patient-Clinical usa consumidores **Spring AMQP** para tarefas internas de PDF.
- A **observabilidade** coleta métricas (Prometheus) e traces (Jaeger/OTEL) dos serviços atuais.

---

## 5. Padrões de Projeto Aplicados

- **API Gateway Pattern** — Ponto único de entrada com cross-cutting concerns
- **Database per Service** — Isolamento de dados por domínio
- **Event-Driven Architecture** — RabbitMQ com topic exchanges e DLX
- **CQRS-inspired** — Projections para relatórios (DailyStats) e read-models (patient projections)
- **Clean Architecture** — Separação em api / domain / infrastructure nos serviços
- **Repository Pattern** — Abstração de persistência
- **Async Task Processing** — RabbitMQ e consumidores Spring AMQP
- **Circuit Breaker Pattern** — Proteção contra falhas em cascata no Gateway
- **Health Checks** — Por serviço + agregação no Gateway (/healthz/services)

---

## 6. Dependências Entre Serviços

| Origem | Destino | Tipo | Motivo |
|--------|---------|------|--------|
| Gateway | IAM | Síncrono (REST) | Validação de tokens via shared middleware |
| Patient | Clinical | Síncrono (REST) | Dados do paciente para agendamentos |
| Clinical | AI | Evento (RabbitMQ) | Solicitação automática de análise ao criar prontuário |
| Clinical | Reporting | Evento (RabbitMQ) | Atualização de métricas operacionais |
| AI | Reporting | Evento (RabbitMQ) | Resultados analíticos para relatórios |
| IAM | Patient | Evento (RabbitMQ) | Sincronização de desativação de usuário |
| IAM | Clinical | Evento (RabbitMQ) | Auto-cancelamento de consultas |
| Todos | Observabilidade | Métricas/Traces | Prometheus, Jaeger, OTEL |

---

## 7. Infraestrutura de Suporte

| Componente | Versão | Função |
|------------|--------|--------|
| PostgreSQL | 15-alpine | Persistência relacional (4 bancos: IAM, Patient, Clinical, Reporting) |
| MongoDB | 7 | Persistência documental do AI Service |
| Redis | 7-alpine | Cache, blacklist JWT e suporte operacional do Gateway |
| RabbitMQ | 3.13-management | Mensageria assíncrona com topic exchanges + DLX |
| MinIO | latest | Armazenamento S3-compatible (prescrições, relatórios, backups) |
| Prometheus | v2.54.1 | Coleta de métricas de todos os serviços + RabbitMQ |
| Grafana | 11.2.2 | Dashboards pré-configurados (promptuario.json) |
| Jaeger | 1.58 | Tracing distribuído via OpenTelemetry (OTLP) |
| OTEL Collector | 0.105.0 | Coleta e exporta traces |
| Mailpit | v1.20 | SMTP server para desenvolvimento (emails de reset de senha) |

---

## 8. Pipeline CI/CD (GitHub Actions)

| Workflow | Evento | Ações |
|----------|--------|-------|
| **Backend CI** | Push/PR em `backend-java/` | Testes Maven e AI Python |
| **Docker Build** | Push em `main`/`developer` | Build/publicação das imagens atuais |
| **Deploy** | Push em `main` | SSH → git pull → docker compose up -d |

---

## 9. Conclusão

A arquitetura atual combina serviços Spring Boot, um serviço Python/FastAPI, comunicação assíncrona via RabbitMQ, orquestração por containers e observabilidade com Prometheus/Grafana/Jaeger/OTEL. Os documentos das etapas FastAPI continuam como histórico do planejamento anterior.

---

**Documento Gerado:** 05 de dezembro de 2026
**Versão:** 2.0.0
**Responsável:** Equipe de Engenharia PROMPTUARIO
> **Revisão de arquitetura — 05/12/2026:** a implementação vigente usa `backend-java` com Spring Boot/Java 21 para Gateway, IAM, Patient-Clinical, Reporting e Backup. O AI Service permanece em Python/FastAPI. Patient e Clinical estão unificados em `patient-clinical-service` na porta `8002`; não existe Clinical separado em `8003`.
>
> Este documento deve ser lido junto com `backend-java/README.md`. As referências a serviços FastAPI separados, Celery, Loki, Alertmanager e `frontend-ci.yml` nas seções históricas abaixo não representam a stack atual.
