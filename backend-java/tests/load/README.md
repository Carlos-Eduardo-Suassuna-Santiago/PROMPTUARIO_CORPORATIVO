# Teste de carga k6

O cenário `k6-smoke.js` mede o Gateway real, login e listagem paginada de consultas. Ele não depende de serviços que não fazem parte do Compose atual.

## Execução com uma instância

```powershell
docker compose -f backend-java/docker-compose.yml up -d --build
k6 run backend-java/tests/load/k6-smoke.js
```

## Comparação com N instâncias

O serviço pode ser escalado sem introduzir um `clinical-service` separado:

```powershell
docker compose -f backend-java/docker-compose.yml up -d --scale patient-clinical-service=3 patient-clinical-service gateway
k6 run -e VUS=10 -e HOLD=5m backend-java/tests/load/k6-smoke.js
```

Registrar para cada execução: `http_req_duration` p50/p95/p99, `http_req_failed`, throughput, VUs, CPU e memória. Correlacionar os resultados com Prometheus/Grafana e comparar a execução de uma instância com a execução escalada.

O script não publica mensagens inválidas, não altera dados clínicos e não considera Loki, Alertmanager, Celery, Keycloak ou um serviço Clinical independente.
