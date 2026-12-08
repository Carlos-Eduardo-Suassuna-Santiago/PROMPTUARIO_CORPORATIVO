# 🗺️ Mapeamento de Rotas do Sistema

Este documento descreve toda a topologia de rede do sistema, relacionando os subdomínios, as portas e os serviços do Docker.

> [!NOTE]
> O roteamento externo e a criptografia SSL/TLS (HTTPS) são gerenciados pelo **Caddy** nativo rodando na porta 80 e 443 do servidor Ubuntu.

## 1. Serviços de Infraestrutura e Observabilidade

| Serviço | URL Externa (HTTPS) | Porta Interna (Host) | Descrição |
| :--- | :--- | :--- | :--- |
| **Grafana** | `https://grafana.promptuario.duckdns.org` | `3001` | Painel de visualização de métricas (Dashboards). |
| **Prometheus** | `https://prometheus.promptuario.duckdns.org` | `9090` | Motor de coleta de métricas e alertas (Scraping). |
| **RabbitMQ** | `https://rabbitmq.promptuario.duckdns.org` | `15672` | Painel de gerenciamento (Management UI) das filas de eventos assíncronos. |
| **Jaeger** | *(Não exposto externamente)* | `16686` | Rastreamento distribuído de requisições (Tracing). |
| **Mailpit** | *(Não exposto externamente)* | `8025` | Interface Web para capturar e visualizar e-mails enviados em ambiente de testes. |

## 2. API Gateway e Microsserviços

> [!TIP]
> Todo o tráfego externo voltado para o backend da aplicação deve passar obrigatoriamente pelo **API Gateway**. Os microsserviços não são expostos diretamente para a internet.

| Serviço | URL Externa (HTTPS) | Porta Interna (Host) | Descrição |
| :--- | :--- | :--- | :--- |
| **API Gateway** | `https://api.promptuario.duckdns.org` <br> `https://promptuario.duckdns.org` | `8000` | Ponto de entrada central. Orquestra autenticação (IAM) e roteia requisições para os microsserviços. |
| **IAM Service** | *(Rede Interna Docker)* | `8001` | Gerenciamento de Identidade, Autenticação, Tokens JWT e Login com Google. |
| **Patient-Clinical Service** | *(Rede Interna Docker)* | `8002` | Pacientes, consultas, prontuários e prescrições. |
| **AI Service** | *(Rede Interna Docker)* | `8004` | Processamento de LLMs (Inteligência Artificial) e sumarização. |
| **Reporting Service**| *(Rede Interna Docker)* | `8005` | Geração de relatórios, webhooks e PDFs assíncronos. |

## 3. Bancos de Dados e Armazenamento

> [!IMPORTANT]
> Por segurança, os bancos de dados **NUNCA** devem ser expostos em subdomínios ou para a rede externa. O acesso a eles deve ocorrer estritamente pela rede interna `backend` do Docker ou por tunelamento SSH.

- **PostgreSQL (IAM):** Porta `5432` no host.
- **PostgreSQL (Patient):** Porta `5433` no host.
- **PostgreSQL (Clinical):** Porta `5434` no host.
- **PostgreSQL (Reporting):** Porta `5435` no host.
- **MongoDB (AI):** Porta `27017` no host.
- **Redis (Cache e suporte operacional):** Porta `6379` no host.
- **MinIO (Object Storage S3):** Porta `9000` (API) e `9001` (Painel Web) no host.

---

### Exemplo de Configuração Padrão do Caddyfile
*(Localizado em `/etc/caddy/Caddyfile` no servidor)*

```caddyfile
grafana.promptuario.duckdns.org {
    reverse_proxy localhost:3001
}

rabbitmq.promptuario.duckdns.org {
    reverse_proxy localhost:15672
}

prometheus.promptuario.duckdns.org {
    reverse_proxy localhost:9090
}

promptuario.duckdns.org, api.promptuario.duckdns.org {
    reverse_proxy localhost:8000
}
```
## Correção da arquitetura vigente (05/12/2026)

Na stack atual, Patient e Clinical estão unificados em `patient-clinical-service` na porta `8002`. Não existe `clinical-service` separado em `8003`. As portas principais são Gateway `8000`, IAM `8001`, Patient-Clinical `8002`, AI `8004`, Reporting `8005` e Backup `8006`.
## Atualização vigente — baseada em `backend-java`

> Esta seção é a referência normativa deste documento. O conteúdo anterior descreve uma topologia histórica e não deve prevalecer quando divergir de `backend-java/docker-compose.yml` ou `backend-java/gateway/src/main/resources/application.yml`.

### 1. Topologia Docker atual

| Componente | Serviço Docker | Porta publicada no host | Porta interna | Observação |
| :--- | :--- | :---: | :---: | :--- |
| API Gateway | `gateway` / `api-gateway` | `8000` | `8000` | Entrada das APIs roteadas |
| IAM | `iam-service` | `8001` | `8000` | JWT, usuários, OAuth e RBAC |
| Patient-Clinical | `patient-clinical-service` | `8002` | `8000` | Pacientes, agenda, consultas e prontuários |
| AI | `ai-service` | `8004` | `8000` | FastAPI, MongoDB e jobs assíncronos |
| Reporting | `reporting-service` | `8005` | `8000` | Relatórios, auditoria e webhooks |
| Backup | `backup-service` | `8006` | `8000` | Backup, restore e disaster recovery |

Não existe `clinical-service` separado nem serviço ativo na porta `8003`; Patient e Clinical estão unificados em `patient-clinical-service`.

Os serviços de aplicação podem ser acessados localmente pelas portas publicadas para diagnóstico, mas o fluxo normal do frontend deve usar `http://localhost:8000`.

### 2. Infraestrutura publicada

| Componente | Porta(s) no host | Uso |
| :--- | :---: | :--- |
| Redis | `6379` | Blacklist JWT, rate limiting e cache |
| RabbitMQ | `5672`, `15672` | AMQP e Management UI |
| MinIO | `9000`, `9001` | API S3 e console |
| PostgreSQL exporters | `9187` | Métricas PostgreSQL |
| MongoDB exporter | `9216` | Métricas MongoDB |
| Prometheus | `9090` | Métricas e alertas |
| Node Exporter | `9100` | Métricas do host |
| Grafana | `3001` no host / `3000` no container | Dashboards |
| Jaeger | `16686`, `14250` | UI e ingestão de tracing |
| OpenTelemetry Collector | `4317`, `4318` | OTLP gRPC/HTTP |
| Mailpit | `8025`, `1025` | UI e SMTP de desenvolvimento |

`db-iam`, `db-patient-clinical`, `db-reporting` e `db-ai` não publicam portas no host no Compose atual. Eles são acessíveis pelos nomes Docker e pelas portas internas (`5432` para PostgreSQL e `27017` para MongoDB).

### 3. Rotas do API Gateway

O Gateway escuta em `http://localhost:8000` e possui os seguintes destinos configurados:

| Prefixo | Destino interno | Proteção/observação |
| :--- | :--- | :--- |
| `/api/v1/auth/login`, `/refresh`, `/forgot-password`, `/reset-password`, `/register-patient`, `/auth/oauth/**` | `iam-service:8000` | Rotas públicas do IAM, com rate limiting |
| `/api/v1/auth/**`, `/api/v1/users/**` | `iam-service:8000` | Rotas protegidas, exceto as públicas acima |
| `/api/v1/patients/**`, `/api/v1/appointments/**`, `/api/v1/schedules/**`, `/api/v1/records/**`, `/api/v1/dashboard/**` | `patient-clinical-service:8000` | JWT, rate limiting e circuit breaker |
| `/api/v1/ai/debug` | `ai-service:8000` | Rota de diagnóstico configurada separadamente |
| `/api/v1/ai/**` | `ai-service:8000` | JWT, rate limiting e circuit breaker |
| `/api/v1/reports/**`, `/api/v1/admin/**`, `/api/v1/audit/**` | `reporting-service:8000` | JWT, rate limiting e circuit breaker |
| `/rabbitmq/**` | `rabbitmq:15672` | Reescrita para a Management UI |
| `/metrics` | `iam-service:8000` | Métrica roteada pelo Gateway |

O Gateway aplica CORS, validação JWT, blacklist Redis, rate limiting, headers de segurança, tracing e circuit breaker/fallback.

#### Atenção aos endpoints não roteados pelo Gateway

- `backup-service` possui porta `8006`, mas não há rota de Backup no `gateway/application.yml`; suas APIs devem ser chamadas diretamente ou por uma camada de infraestrutura adicional.
- `reporting-service` possui `ScheduleController` em `/api/v1/schedules`, porém esse mesmo prefixo é roteado pelo Gateway para Patient-Clinical. A agenda de relatórios só está disponível diretamente no Reporting (`http://localhost:8005`) enquanto essa colisão não for resolvida.
- `reporting-service` possui `/api/v1/webhooks/**`, mas esse prefixo não está configurado no Gateway e também é direto no serviço.
- Os health checks dos serviços (`/healthz`) não possuem rota específica no Gateway; use as portas diretas dos serviços ou o mecanismo de health agregado do Gateway.

### 4. Endpoints implementados por serviço

#### IAM Service — `http://localhost:8001`

| Método | Rota |
| :---: | :--- |
| `POST` | `/api/v1/auth/login` |
| `POST` | `/api/v1/auth/refresh` |
| `POST` | `/api/v1/auth/logout` |
| `POST` | `/api/v1/auth/change-password` |
| `POST` | `/api/v1/auth/forgot-password` |
| `POST` | `/api/v1/auth/reset-password` |
| `POST` | `/api/v1/auth/register-patient` |
| `GET` | `/api/v1/auth/oauth/google` |
| `GET` | `/api/v1/auth/oauth/google/callback` |
| `GET` | `/api/v1/auth/oauth/accounts` |
| `GET` | `/api/v1/users` |
| `POST` | `/api/v1/users` |
| `GET` | `/api/v1/users/me` |
| `GET` | `/api/v1/users/doctors` |
| `GET` | `/api/v1/users/appointment-professionals?ids=id1,id2` (ADMIN, DOCTOR, ATTENDANT, até 10 IDs, retorna somente ID e nome) |
| `GET` | `/api/v1/users/{id}` |
| `PUT` | `/api/v1/users/{id}` |
| `PUT` | `/api/v1/users/{id}/role` |
| `DELETE` | `/api/v1/users/{id}` |
| `POST` | `/api/v1/users/{id}/reactivate` |
| `GET` | `/healthz` |

#### Patient-Clinical Service — `http://localhost:8002`

O Dashboard usa o fuso local definido em `DASHBOARD_TIME_ZONE` (padrão `America/Fortaleza`). O resumo
consolida as métricas, a semana de segunda a domingo, as especialidades dos últimos 30 dias e até 10 próximas
consultas. As variações com base anterior igual a zero são retornadas como `null`.
A agenda da equipe inclui nome do paciente e identificador do profissional. O Dashboard consulta os nomes
dos profissionais no IAM quando há consultas futuras. O catálogo de especialidades oferece as grafias
padronizadas nos formulários e o gráfico agrupa grafias equivalentes dos registros históricos.

| Método | Rota |
| :---: | :--- |
| `GET` | `/api/v1/dashboard/summary` (ADMIN, DOCTOR, ATTENDANT) |
| `GET` | `/api/v1/dashboard/my-appointments` (PATIENT, consultas do dia vinculadas ao usuário autenticado) |
| `GET/POST` | `/api/v1/patients` |
| `GET` | `/api/v1/patients/me` |
| `GET/PATCH/DELETE` | `/api/v1/patients/{id}` |
| `POST/GET` | `/api/v1/patients/{id}/allergies` |
| `POST/GET` | `/api/v1/patients/{id}/vaccines` |
| `POST/GET` | `/api/v1/patients/{id}/medications` |
| `POST` | `/api/v1/patients/{id}/documents/upload` |
| `GET` | `/api/v1/patients/{id}/documents` |
| `GET` | `/api/v1/patients/{id}/summary` |
| `GET/POST` | `/api/v1/appointments` |
| `GET` | `/api/v1/appointments/specialties` |
| `GET` | `/api/v1/appointments/{id}` |
| `PATCH` | `/api/v1/appointments/{id}/cancel` |
| `PATCH` | `/api/v1/appointments/{id}/confirm` |
| `PATCH` | `/api/v1/appointments/{id}/complete` |
| `POST/GET` | `/api/v1/schedules` |
| `GET` | `/api/v1/schedules/{id}/available-slots` |
| `POST/GET` | `/api/v1/records` |
| `GET/PATCH` | `/api/v1/records/{id}` |
| `GET` | `/api/v1/records/patient/{patientId}` |
| `POST/GET` | `/api/v1/records/{recordId}/prescriptions` |
| `GET` | `/api/v1/records/{recordId}/prescriptions/{prescriptionId}/pdf` |
| `POST` | `/api/v1/records/{recordId}/exams` |
| `PUT` | `/api/v1/records/{recordId}/exams/{examId}/result` |
| `POST` | `/api/v1/records/{recordId}/certificates` |
| `GET` | `/api/v1/records/{recordId}/certificates/{certificateId}/pdf` |
| `GET` | `/healthz` |

#### AI Service — `http://localhost:8004`

| Método | Rota |
| :---: | :--- |
| `POST` | `/api/v1/ai/analyze` |
| `GET` | `/api/v1/ai/jobs/{job_id}` |
| `GET` | `/api/v1/ai/records/{record_id}/analyses` |
| `GET` | `/api/v1/ai/debug/errors` |
| `GET` | `/healthz` |

#### Reporting Service — `http://localhost:8005`

| Método | Rota |
| :---: | :--- |
| `POST` | `/api/v1/reports/export` |
| `POST` | `/api/v1/reports/export/custom` |
| `POST` | `/api/v1/reports/export/multi-sheet` |
| `GET` | `/api/v1/reports/export/{id}` |
| `GET` | `/api/v1/reports/export/{id}/download` |
| `GET` | `/api/v1/reports/consultations` |
| `GET` | `/api/v1/reports/patients` |
| `GET` | `/api/v1/reports/doctors` |
| `GET` | `/api/v1/reports/summary` |
| `POST/GET` | `/api/v1/schedules` |
| `GET/PUT/DELETE` | `/api/v1/schedules/{id}` |
| `GET` | `/api/v1/audit/logs` |
| `GET` | `/api/v1/audit/summary` |
| `GET` | `/api/v1/audit/suspicious` |
| `GET` | `/api/v1/audit/export` |
| `POST/GET` | `/api/v1/webhooks` |
| `GET/PUT/DELETE` | `/api/v1/webhooks/{id}` |
| `GET` | `/api/v1/webhooks/{id}/deliveries` |
| `GET` | `/healthz` |

#### Backup Service — `http://localhost:8006`

| Método | Rota |
| :---: | :--- |
| `GET` | `/api/v1/backups/healthz` |
| `GET` | `/api/v1/backups/status` |
| `POST` | `/api/v1/backups/execute` |
| `POST` | `/api/v1/backups/restore` |

### 5. Armazenamento e bancos

```text
db-iam              -> PostgreSQL 15 / iam_db
db-patient-clinical -> PostgreSQL 15 / patient_clinical_db
db-reporting        -> PostgreSQL 15 / reporting_db
db-ai               -> MongoDB 7 / ai_db
redis               -> Redis 7
rabbitmq            -> RabbitMQ 3.13 Management
minio               -> S3-compatible object storage
```

Os nomes acima são os nomes de rede usados pelos containers. Não devem ser substituídos por `localhost` nas configurações entre serviços dentro do Docker.

### 6. Referências de implementação

- Gateway: `backend-java/gateway/src/main/resources/application.yml`
- Topologia Docker: `backend-java/docker-compose.yml`
- Controllers Java: `backend-java/*/src/main/java/**/controller/` e `**/web/`
- Rotas AI: `backend-java/ai-service/app/main.py`
- Configuração de observabilidade: `backend-java/observability/`
