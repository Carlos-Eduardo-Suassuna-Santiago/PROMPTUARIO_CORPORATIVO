# ETAPA 8 — API GATEWAY (SPRING CLOUD GATEWAY / JAVA 21)

> **Implementação vigente:** o Gateway está em `backend-java/gateway`, usando Spring Cloud Gateway/Java 21, publicado em `localhost:8000`. Ele roteia para IAM (`iam-service:8000`), Patient-Clinical (`patient-clinical-service:8000`), AI (`ai-service:8000`) e Reporting (`reporting-service:8000`).
>
> As seções FastAPI abaixo são históricas. Para rotas, filtros, CORS, autenticação e URLs de upstream, prevalecem `backend-java/gateway/src/main/resources/application.yml`, `pom.xml` e o código do módulo.

## 0. Implementação vigente

O Gateway implementado está em `backend-java/gateway` e usa Spring Cloud Gateway reativo com Java 21 e Spring Boot 3.3.4. Ele escuta em `localhost:8000`, é o ponto de entrada recomendado para o frontend e encaminha as requisições aos serviços internos.

Não existe Gateway FastAPI no runtime atual. O módulo não usa Uvicorn, `requirements.txt` ou código Python.

## 1. Stack e estrutura real

| Categoria | Implementação |
|---|---|
| Runtime | Java 21, Spring Boot 3.3.4, Maven |
| Gateway | Spring Cloud Gateway 2023.0.3, WebFlux/Reactor |
| Segurança | Spring Security WebFlux, OAuth2 Resource Server e JWT HS256 |
| Rate limiting | Redis reativo com políticas por API key, usuário ou IP |
| Resiliência | Resilience4j Circuit Breaker e TimeLimiter |
| Observabilidade | Actuator, Micrometer Prometheus, tracing por headers |
| Testes | JUnit, Reactor Test, MockWebServer, Testcontainers e testes de integração |

```text
backend-java/gateway/
├── Dockerfile
├── Dockerfile.runtime
├── pom.xml
├── mvnw / mvnw.cmd
└── src/
    ├── main/java/br/edu/ifrn/promptuario/gateway/
    │   ├── GatewayApplication.java
    │   ├── config/
    │   │   ├── RateLimiterConfig.java
    │   │   ├── PolicyAwareRedisRateLimiter.java
    │   │   ├── RedisConfig.java
    │   │   ├── ResilienceConfig.java
    │   │   ├── SecurityConfig.java
    │   │   ├── SecurityHeadersWebFilter.java
    │   │   └── WebClientConfig.java
    │   ├── filter/
    │   │   ├── JwtBlacklistGlobalFilter.java
    │   │   ├── RateLimitErrorResponseGlobalFilter.java
    │   │   └── RequestTracingGlobalFilter.java
    │   ├── fallback/ServiceFallbackController.java
    │   ├── health/AggregatedHealthHandler.java
    │   ├── model/HealthStatusResponse.java
    │   └── properties/ServiceEndpointsProperties.java
    └── test/java/br/edu/ifrn/promptuario/gateway/
        ├── config/
        ├── filter/
        ├── fallback/
        ├── health/
        └── integration/
```

## 2. Rotas de upstream implementadas

As rotas são declaradas em `src/main/resources/application.yml` e usam URLs configuráveis por ambiente:

| Rota pública | Upstream padrão | Tratamento |
|---|---|---|
| `/api/v1/auth/login`, `/refresh`, recuperação, cadastro e `/oauth/**` | `iam-service:8000` | pública, rate limit e circuit breaker |
| `/api/v1/auth/**`, `/api/v1/users/**` | `iam-service:8000` | JWT, rate limit e circuit breaker |
| `/api/v1/patients/**`, `/api/v1/appointments/**`, `/api/v1/schedules/**`, `/api/v1/records/**` | `patient-clinical-service:8000` | JWT, rate limit e circuit breaker |
| `/api/v1/ai/debug` | `ai-service:8000` | rota permitida, rate limit e circuit breaker |
| `/api/v1/ai/**` | `ai-service:8000` | JWT, rate limit e circuit breaker |
| `/api/v1/reports/**`, `/api/v1/admin/**`, `/api/v1/audit/**` | `reporting-service:8000` | JWT, rate limit e circuit breaker |
| `/rabbitmq/**` | `rabbitmq:15672` | reescrita de caminho e remoção do Authorization |

O Gateway não possui rota para `clinical-service:8003`; os caminhos clínicos são encaminhados ao `patient-clinical-service`.

## 3. Segurança, CORS e identidade

`SecurityConfig` libera `OPTIONS`, health checks, Actuator, endpoints públicos de autenticação, debug da IA, slots disponíveis, RabbitMQ e fallbacks. Todas as demais exchanges exigem JWT validado com segredo HMAC-SHA256 configurado em `app.security.jwt.secret`/`JWT_SECRET_KEY`.

`JwtBlacklistGlobalFilter` consulta `blacklist:<token>` no Redis e rejeita tokens revogados com `401`. Para tokens válidos, propaga ao upstream os headers `X-User-Id`, `X-User-Role`, `X-User-Email` e `X-Gateway`.

O CORS é terminado no Gateway. A origem é configurada por `FRONTEND_URL`; métodos e headers permitidos estão definidos no `application.yml`, com credenciais habilitadas. Não adicionar CORS wildcard nos serviços downstream.

`SecurityHeadersWebFilter` adiciona `X-Content-Type-Options`, `X-Frame-Options` e `Strict-Transport-Security` às respostas.

## 4. Rate limiting e resiliência

O `KeyResolver` usa, nesta ordem, hash SHA-256 de `X-Api-Key`, identidade JWT (`user:<id>`) ou IP (`ip:<address>`). As políticas Redis são:

| Perfil | Limite configurado |
|---|---|
| Anônimo | 30 requisições/minuto, burst 60 |
| Autenticado | 300 requisições/minuto, burst 400 |
| API key | 120 requisições/minuto, burst 150 |

Os circuit breakers usam janela baseada em contagem de três chamadas, abertura a partir de 50% de falhas, duas chamadas em half-open e espera de 30 segundos. O AI usa timeout de 60 segundos; IAM, Patient-Clinical, Reporting e RabbitMQ usam timeout de 30 segundos.

Quando o circuito abre, os endpoints `/fallback/{service}` retornam JSON com serviço, timestamp, motivo e header `X-Circuit-Breaker: open`. Os fallbacks implementados são `iam`, `patient-clinical`, `ai`, `reporting` e `rabbitmq`.

## 5. Tracing e health checks

`RequestTracingGlobalFilter` cria ou propaga `X-Request-Id`, `X-Correlation-Id` e `X-Forwarded-For`, devolvendo os identificadores também na resposta.

| Endpoint | Finalidade |
|---|---|
| `GET /healthz` | Health local do Gateway. |
| `GET /healthz/services` | Consulta `/healthz` de IAM, Patient-Clinical, AI e Reporting com timeout de 3 segundos e retorna status agregado. |
| `GET /actuator/health` | Health Actuator. |
| `GET /actuator/prometheus` | Métricas Prometheus. |
| `GET /actuator/gateway/routes` | Inspeção das rotas do Gateway. |

## 6. Configuração e Docker

As URLs padrão são `IAM_SERVICE_URL=http://iam-service:8000`, `PATIENT_CLINICAL_SERVICE_URL=http://patient-clinical-service:8000`, `AI_SERVICE_URL=http://ai-service:8000`, `REPORTING_SERVICE_URL=http://reporting-service:8000` e `RABBITMQ_MANAGEMENT_URL=http://guest:guest@rabbitmq:15672`.

O `Dockerfile` usa Maven 3.9/Eclipse Temurin 21 para build e Eclipse Temurin 21 JRE Alpine para runtime, executa com usuário não-root, expõe `8000` e verifica `/healthz`.

Execução e testes:

```bash
cd backend-java/gateway
mvn test
mvn verify
```

```bash
cd backend-java
docker compose up -d --build gateway
```

## Conteúdo histórico — planejamento FastAPI

As seções abaixo são preservadas apenas para rastreabilidade. Elas não descrevem o Gateway vigente. Em caso de divergência, prevalecem `backend-java/gateway`, `pom.xml`, `src/main/resources/application.yml`, os filtros/configurações Java e `backend-java/docker-compose.yml`.

# 1. OBJETIVO

O `api-gateway` será o ponto central de entrada do ecossistema distribuído.

Responsabilidades:

* Central request routing
* JWT validation
* Authentication middleware
* Reverse proxy
* Rate limiting
* CORS
* Request aggregation
* Service discovery abstraction
* Security enforcement
* Observability hooks

---

# 2. ARQUITETURA DO GATEWAY

```mermaid
graph TD

CLIENT[Frontend React]

GATEWAY[API Gateway]

IAM[IAM Service]

PATIENT[Patient Service]

CLINICAL[Clinical Service]

AI[AI Service]

REPORTING[Reporting Service]

CLIENT --> GATEWAY

GATEWAY --> IAM

GATEWAY --> PATIENT

GATEWAY --> CLINICAL

GATEWAY --> AI

GATEWAY --> REPORTING
```

---

# 3. RESPONSABILIDADES

| Módulo             | Responsabilidade          |
| ------------------ | ------------------------- |
| Auth Middleware    | JWT validation            |
| Proxy Router       | Request forwarding        |
| Aggregation Layer  | Multi-service composition |
| Rate Limiter       | Throttling                |
| Service Registry   | Service discovery         |
| CORS Middleware    | Cross-origin policies     |
| Logging Middleware | Observability             |
| Error Middleware   | Unified responses         |

---

# 4. ESTRUTURA DO PROJETO

```text
api-gateway/
├── app/
│
│   ├── api/
│   │   ├── router.py
│   │   └── routes/
│   │       ├── auth_proxy.py
│   │       ├── patient_proxy.py
│   │       ├── clinical_proxy.py
│   │       ├── ai_proxy.py
│   │       └── reporting_proxy.py
│   │
│   ├── core/
│   │   ├── config.py
│   │   ├── security.py
│   │   ├── logging.py
│   │   
│   ├── middleware/
│   │   ├── auth_middleware.py
│   │   ├── logging_middleware.py
│   │   ├── error_middleware.py
│   │   
│   ├── services/
│   │   ├── proxy_service.py
│   │   └── discovery_service.py
│   │
│   
│   └── main.py
│
├── Dockerfile
├── requirements.txt
└── .env
```

---

# 5. REQUIREMENTS.TXT

```txt
fastapi
uvicorn[standard]

httpx

python-jose
python-dotenv

slowapi

pydantic
pydantic-settings
```

---

# 6. CONFIGURAÇÃO

# app/core/config.py

```python
from pydantic_settings import BaseSettings


class Settings(BaseSettings):

    IAM_SERVICE_URL: str

    PATIENT_SERVICE_URL: str

    CLINICAL_SERVICE_URL: str

    AI_SERVICE_URL: str

    REPORTING_SERVICE_URL: str

    JWT_SECRET: str

    JWT_ALGORITHM: str = "HS256"

    class Config:
        env_file = ".env"


settings = Settings()
```

---

# 7. SERVICE DISCOVERY ABSTRACTION

# app/services/discovery_service.py

```python
from app.core.config import settings


class DiscoveryService:

    SERVICES = {
        "iam": settings.IAM_SERVICE_URL,
        "patient": settings.PATIENT_SERVICE_URL,
        "clinical": settings.CLINICAL_SERVICE_URL,
        "ai": settings.AI_SERVICE_URL,
        "reporting": settings.REPORTING_SERVICE_URL
    }

    @classmethod
    def resolve(cls, service_name: str):

        return cls.SERVICES.get(service_name)
```

---

# 8. JWT VALIDATION

# app/core/security.py

```python
from jose import jwt
from jose import JWTError

from fastapi import HTTPException

from app.core.config import settings


def validate_token(token: str):

    try:

        payload = jwt.decode(
            token,
            settings.JWT_SECRET,
            algorithms=[settings.JWT_ALGORITHM]
        )

        return payload

    except JWTError:

                raise HTTPException(
                        status_code=401,
                        detail="Invalid token"
                )

---

# Detalhes de implementação (extraído do ambiente)

- **Host port mapping (host:container):** 8000:8000
- **Gateway routes (mapeamento principal):**
    - `/api/v1/auth/*` → `iam-service` (http://iam-service:8000)
    - `/api/v1/users/*` → `iam-service` (http://iam-service:8000)
    - `/api/v1/patients/*` → `patient-service` (http://patient-service:8000)
    - `/api/v1/appointments/*`, `/api/v1/records/*`, `/api/v1/schedules/*` → `clinical-service` (http://clinical-service:8000)
    - `/api/v1/ai/*` → `ai-service` (http://ai-service:8000)
    - `/api/v1/reports/*` → `reporting-service` (http://reporting-service:8000)
- **Health endpoints:**
    - Gateway: `/healthz`, Aggregate: `/healthz/services`
    - Downstream services: `/healthz`
- **Configurable via env:** `IAM_SERVICE_URL`, `PATIENT_SERVICE_URL`, `CLINICAL_SERVICE_URL`, `AI_SERVICE_URL`, `REPORTING_SERVICE_URL`, `JWT_SECRET_KEY` / `JWT_ALGORITHM`, `REDIS_URL`

Inclua estes detalhes nas secções de Quickstart e exemplos operacionais para garantir que os exemplos reflitam os nomes de serviço e portas do `docker-compose.yml`.

---

# Quickstart padronizado

```bash
curl http://localhost:8000/healthz
curl http://localhost:8000/healthz/services
curl http://localhost:8000/docs
```

O gateway publica os prefixos `/api/v1/auth`, `/api/v1/users`, `/api/v1/patients`, `/api/v1/appointments`, `/api/v1/records`, `/api/v1/schedules`, `/api/v1/ai` e `/api/v1/reports`.
```
> **Atualização de arquitetura (05/12/2026):** este documento descreve o Gateway FastAPI planejado anteriormente. O Gateway vigente está em Spring Cloud Gateway/Java 21, no módulo `backend-java/gateway`, exposto na porta `8000`, com rotas para IAM, Patient-Clinical, AI e Reporting.
