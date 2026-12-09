# Infraestrutura

## Bancos de dados

### PostgreSQL 15

- `iam_db` — IAM.
- `patient_clinical_db` — Patient-Clinical.
- `reporting_db` — Reporting.

### MongoDB 7

- `ai_db` — persistência documental do AI Service.

## Serviços auxiliares

| Componente | Versão | Uso |
|---|---|---|
| Redis | 7 | Blacklist JWT, cache e rate limiting |
| RabbitMQ | 3.13 | Eventos assíncronos e filas |
| MinIO | release fixada no Compose | Armazenamento S3-compatible |
| Prometheus | configurado no Compose | Métricas |
| Grafana | configurado no Compose | Dashboards |
| Jaeger | configurado no Compose | Tracing |
| OpenTelemetry Collector | configurado no Compose | Exportação OTLP |
| Mailpit | configurado no Compose | SMTP local de desenvolvimento |

## Portas principais

| Componente | Porta no host |
|---|---:|
| Gateway | 8000 |
| IAM | 8001 |
| Patient-Clinical | 8002 |
| AI | 8004 |
| Reporting | 8005 |
| Backup | 8006 |
| Redis | 6379 |
| RabbitMQ AMQP | 5672 |
| RabbitMQ Management | 15672 |
| MinIO API | 9000 |
| MinIO Console | 9001 |
| Prometheus | 9090 |
| Grafana | 3001 |
| Jaeger | 16686 |
| Mailpit | 8025 |

## Volumes

O Compose utiliza volumes persistentes para PostgreSQL, MongoDB, Redis, RabbitMQ e MinIO.

Remover volumes com `docker compose down -v` apaga os dados locais.

## Rede

Os contêineres principais compartilham a rede Docker `backend`. Os bancos não são publicados no host pelo Compose atual.
