# Troubleshooting

## Validar Compose

```bash
cd backend-java
docker compose config
docker compose ps
docker compose logs --tail=100
```

## Verificar health checks

```bash
curl http://localhost:8000/healthz
curl http://localhost:8000/healthz/services
curl http://localhost:8001/healthz
curl http://localhost:8002/healthz
curl http://localhost:8004/healthz
curl http://localhost:8005/healthz
curl http://localhost:8006/healthz
```

## Banco não inicia

Verifique:

- Logs do contêiner.
- Credenciais.
- Volumes persistentes.
- Migrações Flyway.
- Dependências do serviço.

Não execute `down -v` sem confirmar que os dados locais não são necessários.

## RabbitMQ

Acesse `http://localhost:15672`.

Verifique:

- Usuário.
- Senha.
- Exchanges.
- Filas.
- Dead-letter queues.
- Consumidores ativos.

## Redis

```bash
docker compose exec redis redis-cli ping
```

Problemas de autorização, logout ou rate limiting podem indicar Redis indisponível.

## JWT não autorizado

Verifique:

- `JWT_SECRET_KEY`.
- Algoritmo HS256.
- Expiração.
- Papel do usuário.
- Token revogado no Redis.
- Header `Authorization: Bearer <token>`.

## OAuth Google

Confirme:

- `GOOGLE_CLIENT_ID`.
- `GOOGLE_CLIENT_SECRET`.
- URL de redirecionamento cadastrada no Google.
- `OAUTH_REDIRECT_BASE_URL`.
- `FRONTEND_CALLBACK_URL`.

## Frontend

Verifique:

- URL da API apontando para `http://localhost:8000/api/v1`.
- Gateway iniciado.
- CORS.
- Token armazenado no frontend.
- Console do navegador.
- Build do Vite.

## MinIO

Acesse `http://localhost:9001`.

Verifique credenciais, buckets, permissões e volume persistente.

## Divergências conhecidas

- Documentos antigos podem mencionar serviços separados que não existem mais.
- Loki e Alertmanager não são componentes principais do Compose atual.
- Celery não é parte principal do Patient-Clinical atual.
- `/api/v1/schedules/**` pertence ao Patient-Clinical no Gateway atual.
- Backup não possui rota no Gateway.
