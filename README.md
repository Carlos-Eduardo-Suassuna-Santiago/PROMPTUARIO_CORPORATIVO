# Promptuário

[![Backend CI](https://github.com/Carlos-Eduardo-Suassuna-Santiago/PROMPTUARIO_2026/actions/workflows/backend-ci.yml/badge.svg?branch=main)](https://github.com/Carlos-Eduardo-Suassuna-Santiago/PROMPTUARIO_2026/actions/workflows/backend-ci.yml)

Plataforma distribuída de prontuário eletrônico para gestão de pacientes, consultas, registros clínicos, prescrições, análises assistidas por IA, relatórios e auditoria.

> A arquitetura atual é híbrida: a maior parte dos serviços de aplicação usa Java 21 com Spring Boot, enquanto o serviço de IA permanece em Python 3.12 com FastAPI. O diretório `backend-java/` é a implementação principal usada pelos pipelines de CI e deploy.

## Arquitetura atual

```mermaid
flowchart LR
    U[Usuário] --> FE[Frontend<br/>React + TypeScript]
    FE --> GW[API Gateway<br/>Spring Cloud Gateway :8000]

    GW --> IAM[IAM Service<br/>Spring Boot :8001]
    GW --> PC[Patient-Clinical Service<br/>Spring Boot :8002]
    GW --> AI[AI Service<br/>FastAPI :8004]
    GW --> RP[Reporting Service<br/>Spring Boot :8005]

    IAM --> PGI[(PostgreSQL<br/>iam_db)]
    IAM --> RD[(Redis)]
    PC --> PGC[(PostgreSQL<br/>patient_clinical_db)]
    PC --> S3[(MinIO / S3)]
    AI --> MG[(MongoDB<br/>ai_db)]
    AI --> RD
    RP --> PGR[(PostgreSQL<br/>reporting_db)]

    IAM <--> MQ[RabbitMQ]
    PC <--> MQ
    AI <--> MQ

    OBS[Prometheus + Grafana<br/>OpenTelemetry + Jaeger] -. telemetria .-> GW
    OBS -. telemetria .-> IAM
    OBS -. telemetria .-> PC
    OBS -. telemetria .-> AI
    OBS -. telemetria .-> RP
```

O frontend acessa somente o Gateway, que centraliza autenticação, CORS, rate limiting e roteamento. Cada serviço mantém seu próprio domínio e persistência. A comunicação síncrona usa HTTP/REST; eventos e tarefas assíncronas usam RabbitMQ.

### Serviços

| Componente | Tecnologia | Responsabilidade | Porta no host |
|---|---|---|---:|
| Frontend | React 18, TypeScript, Vite, Tailwind CSS | Interface web, navegação por perfil e consumo da API | `80` (Docker) / `5173` (dev) |
| API Gateway | Java 21, Spring Cloud Gateway | Entrada única da API, JWT, CORS, rate limiting e roteamento | `8000` |
| IAM Service | Java 21, Spring Boot | Autenticação, usuários, perfis, OAuth2, 2FA e sessões | `8001` |
| Patient-Clinical Service | Java 21, Spring Boot | Pacientes, agenda, consultas, prontuários, prescrições, atestados e documentos | `8002` |
| AI Service | Python 3.12, FastAPI | Análises clínicas com LLM e processamento orientado a eventos | `8004` |
| Reporting Service | Java 21, Spring Boot | Relatórios, exportações, agendamentos e auditoria consolidada | `8005` |
| Backup Service | Java 21, Spring Boot | Backup e restauração dos bancos e artefatos | `8006` |

`patient-service` e `clinical-service` não são mais serviços independentes. Ambos foram consolidados no `patient-clinical-service`, com banco único `patient_clinical_db`; as rotas públicas existentes continuam expostas pelo Gateway.

### Dados e infraestrutura

- PostgreSQL 15: bancos isolados para IAM, Patient-Clinical e Reporting.
- MongoDB 7: persistência documental do AI Service.
- Redis 7: cache, blacklist de tokens e suporte a rate limiting.
- RabbitMQ 3.13: eventos de domínio e filas de processamento assíncrono.
- MinIO: armazenamento S3-compatible para documentos, PDFs clínicos e backups.
- Flyway: versionamento dos schemas dos serviços Java.
- Prometheus e Grafana: métricas e dashboards.
- OpenTelemetry Collector e Jaeger: traces distribuídos.
- Mailpit: captura local de e-mails durante o desenvolvimento.

## Pré-requisitos

Para executar a plataforma completa com containers:

- Docker 26+;
- Docker Compose 2+;
- GNU Make (opcional, mas recomendado).

Para desenvolvimento fora dos containers:

- JDK 21 e Maven 3.9+;
- Python 3.12+;
- Node.js 20+ e npm.

## Início rápido

### 1. Backend e infraestrutura

O Compose possui valores padrão adequados ao ambiente local. Para integrações externas, como o provedor de LLM e o OAuth Google, defina as variáveis correspondentes em `backend-java/.env` antes de iniciar.

```bash
cd backend-java
docker compose up -d --build
docker compose ps
```

Com Make:

```bash
cd backend-java
make up
make health
```

Para acompanhar os logs ou encerrar o ambiente:

```bash
docker compose logs -f --tail=100
docker compose down
```

> `docker compose down -v` também remove os volumes persistentes e apaga os dados locais.

### 2. Frontend

Em desenvolvimento:

```bash
cd frontend
npm ci
npm run dev
```

O Vite usa `http://localhost:8000/api/v1` como API. Para executar o build Nginx em container:

```bash
docker compose -f frontend/docker-compose.yml up -d --build
```

## Endereços locais

| Recurso | URL |
|---|---|
| Frontend em Docker | <http://localhost> |
| API Gateway | <http://localhost:8000> |
| Saúde do Gateway | <http://localhost:8000/healthz> |
| Saúde agregada dos serviços | <http://localhost:8000/healthz/services> |
| IAM Service | <http://localhost:8001> |
| Patient-Clinical Service | <http://localhost:8002> |
| AI Service / Swagger | <http://localhost:8004/docs> |
| Reporting Service | <http://localhost:8005> |
| Backup Service | <http://localhost:8006> |
| RabbitMQ Management | <http://localhost:15672> |
| MinIO Console | <http://localhost:9001> |
| Prometheus | <http://localhost:9090> |
| Grafana | <http://localhost:3001> |
| Jaeger | <http://localhost:16686> |
| Mailpit | <http://localhost:8025> |

Todos os serviços de aplicação expõem `GET /healthz`. Os serviços Spring Boot também publicam endpoints operacionais em `/actuator`; métricas Prometheus ficam em `/actuator/prometheus` quando habilitadas.

As credenciais e segredos definidos no Compose são apenas para desenvolvimento. Troque-os antes de qualquer implantação compartilhada ou de produção.

## Configuração

As principais variáveis aceitas pelo Compose são:

| Variável | Finalidade |
|---|---|
| `JWT_SECRET_KEY` | Assinatura e validação dos tokens JWT entre os serviços |
| `DB_IAM_PASSWORD` | Senha do PostgreSQL do IAM |
| `DB_CLINICAL_PASSWORD` | Senha do PostgreSQL Patient-Clinical |
| `DB_REPORTING_PASSWORD` | Senha do PostgreSQL de Reporting |
| `DB_AI_PASSWORD` | Senha do MongoDB do AI Service |
| `RABBITMQ_PASSWORD` | Senha do RabbitMQ |
| `MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD` | Credenciais do MinIO |
| `LLM_API_KEY` | Chave do provedor de IA |
| `LLM_API_BASE_URL` / `LLM_MODEL` | Endpoint e modelo usados pelo AI Service |
| `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | OAuth2 Google no IAM |
| `FRONTEND_CALLBACK_URL` | Retorno do fluxo OAuth para o frontend |

Exemplo mínimo para `backend-java/.env`:

```dotenv
JWT_SECRET_KEY=troque-por-um-segredo-com-pelo-menos-32-caracteres
LLM_API_KEY=
LLM_MODEL=gpt-4o-mini
```

## Testes

O projeto possui testes unitários, integração, contrato, E2E, segurança, carga, mutação e smoke tests. A entrada central está em [`tests/`](tests/README.md).

Execução direta dos módulos principais:

```bash
# Serviços Java
cd backend-java
for service in iam-service patient-clinical-service gateway reporting-service backup-service; do
  mvn -B -f "$service/pom.xml" test
done

# AI Service
JWT_SECRET_KEY=test-only-secret-key-with-at-least-32-characters \
  PYTHONPATH=. python -m pytest ai-service/tests -m "not integration"

# Frontend
cd ../frontend
npm run type-check
npm run lint
npm run test
npm run build
```

No Windows/PowerShell, use o runner central:

```powershell
.\tests\run-tests.ps1 -Suite java -Mode unit
.\tests\run-tests.ps1 -Suite python
.\tests\run-tests.ps1 -Suite frontend -Mode verify
.\tests\run-tests.ps1 -Suite smoke
```

Os testes de integração Java que usam Testcontainers exigem Docker ativo.

## Estrutura do repositório

```text
PROMPTUARIO_CORPORATIVO/
├── backend-java/                 # Backend principal e Compose completo
│   ├── gateway/                  # API Gateway Spring Cloud
│   ├── iam-service/              # Identidade e acesso
│   ├── patient-clinical-service/ # Domínios de paciente e clínica unificados
│   ├── ai-service/               # Serviço Python/FastAPI preservado
│   ├── reporting-service/        # Relatórios e auditoria
│   ├── backup-service/           # Backup e recuperação
│   └── observability/            # Prometheus, Grafana e OpenTelemetry
├── frontend/                     # SPA React + TypeScript
├── backend/                      # Implementação anterior e compatibilidade de migração
├── tests/                        # Suítes e runners centralizados
├── ci/                           # Utilitários de CI e smoke tests
├── DOCUMENTATION/
│   ├── DOCS/                     # Arquitetura, requisitos e operação
│   └── DIAGRAMS/                 # Diagramas C4, casos de uso e dados
└── .github/workflows/            # CI, imagens Docker e deploy
```

## Documentação

- [Arquitetura de Software](DOCUMENTATION/DOCS/ARQUITETURA_DE_SOFTWARE.md)
- [Arquitetura Global](DOCUMENTATION/DOCS/ETAPA_1_ARQUITETURA_GLOBAL.md)
- [Eventos e RabbitMQ](DOCUMENTATION/DOCS/ETAPA_2_Eventos_Rabbitmq%20_Arquitetura_Event_Driven.md)
- [Infraestrutura Distribuída](DOCUMENTATION/DOCS/ETAPA_10_Infraestrutura_Distribuida_Docker_Rabbitmq_Postgresql.md)
- [Observabilidade](DOCUMENTATION/DOCS/ETAPA_11_Observabilidade_Distribuida_Prometheus_Grafana_Loki.md)
- [CI/CD](DOCUMENTATION/DOCS/ETAPA_12_Cicd_Distribuido_Github_Actions_Docker.md)
- [Modelo Lógico de Dados](DOCUMENTATION/DOCS/ETAPA_14_Modelo_Logico_Do_Banco_De_Dados.md)
- [Requisitos e Histórias de Usuário](DOCUMENTATION/DOCS/REQUISITOS_HISTORIAS_DE_USUARIOS.md)
- [Rotas da API](DOCUMENTATION/DOCS/ROUTES.md)
- [Plano de Testes](DOCUMENTATION/DOCS/PLANO_DE_TESTES.md)
- [Backup e Restore](DOCUMENTATION/DOCS/OPERACIONAL_BACKUP_RESTORE.md)
- [Auditoria de Integração Frontend/Backend](AUDITORIA_INTEGRACAO_FRONT_BACK.md)

## CI/CD

Os workflows do GitHub Actions:

- executam lint e testes do AI Service em Python;
- compilam e testam os cinco módulos Java;
- constroem e publicam imagens no GHCR;
- implantam o Compose de `backend-java/` na branch principal.

## Contribuição

1. Crie uma branch a partir da branch de desenvolvimento adotada pelo projeto.
2. Implemente a mudança e execute as suítes afetadas.
3. Atualize a documentação quando houver alteração de contrato ou arquitetura.
4. Abra um pull request com contexto, evidências de teste e impacto da mudança.
