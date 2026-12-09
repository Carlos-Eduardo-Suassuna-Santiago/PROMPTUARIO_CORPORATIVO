# Observabilidade

## Health checks

Todos os serviços expõem `GET /healthz`.

O Gateway oferece:

- `GET /healthz`
- `GET /healthz/services`

Os serviços Spring também podem oferecer:

- `/actuator/health`
- `/actuator/prometheus`

## Prometheus

URL local: `http://localhost:9090`.

Coleta métricas dos serviços Spring, FastAPI e componentes configurados no Compose.

## Grafana

URL local: `http://localhost:3001`.

Dashboards fornecidos em:

- `backend-java/observability/grafana/`

## OpenTelemetry

Endpoint OTLP gRPC: `4317`.

Endpoint OTLP HTTP: `4318`.

Os serviços configuram `OTEL_EXPORTER_OTLP_ENDPOINT` no Compose.

## Jaeger

URL local: `http://localhost:16686`.

Recebe traces via infraestrutura OpenTelemetry configurada no projeto.

## Métricas e SLO

Consulte:

- `backend-java/observability/SLO_DEFINITIONS.md`
- `backend-java/observability/OBSERVABILITY_BASELINE.md`
- `backend-java/observability/OBSERVABILITY_CUTOVER_REPORT.md`

## Logs

Os logs podem ser acompanhados por contêiner:

```bash
cd backend-java
docker compose logs -f --tail=100
```

Auditoria clínica e operacional é registrada pelos serviços conforme os interceptadores e entidades disponíveis em cada módulo.
