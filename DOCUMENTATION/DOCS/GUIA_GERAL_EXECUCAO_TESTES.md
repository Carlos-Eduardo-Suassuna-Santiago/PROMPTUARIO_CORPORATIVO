# Guia Geral de Execucao dos Testes

Este documento descreve a execucao dos testes implementados no Promptuario, usando a arquitetura atual de backend-java, frontend e da pasta tests na raiz.

## 1. Escopo real

A topologia executavel esta em backend-java/docker-compose.yml e inclui Gateway, IAM, Patient-Clinical, AI, Reporting, Backup, PostgreSQL, MongoDB, Redis, RabbitMQ, MinIO, Prometheus, Grafana, Jaeger, OpenTelemetry Collector, exporters e Mailpit.

Nao devem ser adicionados aos testes servicos que nao existem no Compose atual: Keycloak, Loki, Alertmanager, Celery ou um clinical-service separado.

## 2. Pre-requisitos

Disponibilize no PATH:

- Docker Desktop com Docker Compose;
- Java 21 e Maven;
- Python 3.12;
- Node.js 20 e npm;
- PowerShell;
- k6 para testes de carga;
- GNU Make, opcionalmente.

O Docker precisa estar em execucao porque os testes de integracao Java usam Testcontainers e os testes de smoke, contrato e carga dependem da topologia Compose.

## 3. Preparacao do ambiente

Na raiz do repositorio:

~~~powershell
Set-Location backend-java
docker compose config --quiet
Copy-Item .env.example .env -ErrorAction SilentlyContinue
docker compose up -d --build
docker compose ps
Set-Location ..
powershell -ExecutionPolicy Bypass -File .\backend-java\scripts\compose_smoke_test_real.ps1
~~~

O smoke verifica a configuracao Compose, os 21 servicos esperados, a ausencia dos servicos legados e os endpoints de health do Gateway, IAM, Patient-Clinical, AI, Reporting, Backup, MinIO, Prometheus, Grafana, Mailpit e Jaeger.

Para parar os containers sem remover volumes:

~~~powershell
docker compose -f backend-java/docker-compose.yml down
~~~

## 4. Testes Java unitarios, de contrato e integracao

Cada modulo Maven possui testes em src/test/java. Execute a suite completa:

~~~powershell
Set-Location backend-java
foreach ($module in @('iam-service','patient-clinical-service','gateway','reporting-service','backup-service')) {
  Push-Location $module
  mvn -B clean test
  Pop-Location
}
~~~

Os testes cobrem IAM, JWT, blacklist, seguranca, DTOs, persistencia, eventos, contrato atual de 2FA, Gateway, roteamento, filtros, rate limit, fallback, health, resiliencia, Patient-Clinical, RBAC, pacientes, consultas, conflitos de agenda, documentos, auditoria, PDF, DLQ, Reporting, relatorios, schedules, webhooks, falhas remotas e Backup na porta 8006.

Para executar testes especificos:

~~~powershell
Set-Location backend-java/iam-service
mvn -B -Dtest=AuthTwoFactorContractTest test
Set-Location ../patient-clinical-service
mvn -B -Dtest=PatientClinicalIntegrationTest test
Set-Location ../backup-service
mvn -B -Dtest=BackupApiContractTest test
~~~

Os relatorios Surefire ficam em backend-java/<modulo>/target/surefire-reports.

### 4.1 Cobertura Java com JaCoCo

~~~powershell
Set-Location backend-java/backup-service
mvn -B org.jacoco:jacoco-maven-plugin:0.8.12:prepare-agent test org.jacoco:jacoco-maven-plugin:0.8.12:report
~~~

O HTML fica em backend-java/backup-service/target/site/jacoco/index.html. O CI executa o mesmo processo para os cinco modulos Java e publica um artefato por modulo.

## 5. Testes Python do AI Service

~~~powershell
Set-Location backend-java
$env:PYTHONPATH = (Get-Location).Path
$env:JWT_SECRET_KEY = 'test-only-secret-key-with-at-least-32-characters'
python -m pytest ai-service/tests/ -m "not integration" -o asyncio_mode=auto -v --tb=short
~~~

Para incluir testes de integracao:

~~~powershell
python -m pytest ai-service/tests/ -o asyncio_mode=auto -v --tb=short
~~~

Para cobertura:

~~~powershell
python -m pytest ai-service/tests/ -v --tb=short --cov=ai-service/app --cov-report=term-missing --cov-report=xml:coverage-ai-service.xml
~~~

O CI tambem executa Ruff e publica backend-java/coverage-ai-service.xml.

## 6. Testes do frontend

~~~powershell
Set-Location frontend
npm ci
npm run type-check
npm run lint
npm test
npm run test:coverage
npm run build
~~~

Os testes unitarios ficam em frontend/src/**/__tests__ e cobrem componentes, paginas, store de autenticacao, servicos HTTP e utilitarios. A cobertura fica em frontend/coverage.

## 7. Testes E2E com Playwright

Com o backend Compose ativo:

~~~powershell
Set-Location frontend
npx playwright install chromium
$env:E2E_API_BASE_URL = 'http://localhost:8000/api/v1'
npm run test:e2e
~~~

O Playwright inicia o Vite em http://127.0.0.1:4173 quando E2E_FRONTEND_URL nao esta definido. Os cenarios atuais validam logout/auditoria e solicitacao de analise de IA na tela /ai, usando dados clinicos existentes.

Para staging:

~~~powershell
$env:E2E_FRONTEND_URL = 'https://staging.exemplo'
$env:E2E_API_BASE_URL = 'https://staging.exemplo/api/v1'
npm run test:e2e
~~~

O workflow .github/workflows/e2e-staging.yml exige os secrets E2E_FRONTEND_URL e E2E_API_BASE_URL.

## 8. Smoke tests HTTP auxiliares

Com o Compose ativo:

~~~powershell
Set-Location backend-java
make smoke-fastapi
make smoke-auth
~~~

Ou diretamente:

~~~powershell
python .\scripts\fastapi_services_smoke.py
python .\scripts\insomnia_auth_smoke.py
~~~

O primeiro valida health, /docs, /openapi.json, rotas protegidas, login pelo Gateway e chamadas autenticadas. O segundo valida especificamente o fluxo de autenticacao.

## 9. Mensageria, PDF e DLQ

~~~powershell
Set-Location backend-java/patient-clinical-service
mvn -B -Dtest=PatientClinicalIntegrationTest test
~~~

Esse teste valida eventos, worker de PDF e encaminhamento de mensagens invalidas para prescription.pdf.generation.dlq e certificate.pdf.generation.dlq.

No ensaio operacional de staging, publicar uma mensagem invalida controlada, registrar tentativas, confirmar a mensagem na DLQ e executar o reprocessamento aprovado. Nunca executar contra dados clinicos de producao.

## 10. Teste de carga com k6

O cenario especifico do backend esta em backend-java/tests/load/k6-smoke.js.

Uma instancia:

~~~powershell
docker compose -f backend-java/docker-compose.yml up -d --build
k6 run backend-java/tests/load/k6-smoke.js
~~~

Tres instancias do Patient-Clinical:

~~~powershell
docker compose -f backend-java/docker-compose.yml up -d --scale patient-clinical-service=3 patient-clinical-service gateway
k6 run -e VUS=10 -e HOLD=5m backend-java/tests/load/k6-smoke.js
~~~

Registrar p50/p95/p99, taxa de erro, throughput, VUs, CPU, memoria, conexoes ao PostgreSQL/Redis/RabbitMQ e latencia do Gateway. Correlacionar com Prometheus/Grafana e comparar as rodadas 1xN.

## 11. Teste de mutacao

~~~powershell
Set-Location backend-java
powershell -ExecutionPolicy Bypass -File .\scripts\run-mutation.ps1
~~~

O script executa PIT em iam-service, gateway, patient-clinical-service, reporting-service e backup-service. Os resultados ficam em backend-java/<modulo>/target/pit-reports/index.html e mutations.xml.

## 12. Regressao e analise de falhas

~~~powershell
Set-Location backend-java
powershell -ExecutionPolicy Bypass -File .\scripts\collect-regression.ps1
~~~

O script gera backend-java/regression-summary.json com total, executados, falhas, ignorados, percentual de falhas e quantidade de relatorios Surefire.

Para a demonstracao formal: execute a suite verde; aplique uma quebra controlada em regra coberta; execute novamente; consolide o JSON; registre falhas e percentual; reverta a quebra; e execute novamente a suite verde.

Formula: percentual_de_falhas = casos_falhos / casos_executados * 100.

## 13. Suites centralizadas da pasta tests

A pasta tests na raiz tambem faz parte da implementacao. Para executar as suites centrais:

~~~powershell
.\tests\run-tests.ps1 -Suite java -Mode unit
.\tests\run-tests.ps1 -Suite java -Mode integration
.\tests\run-tests.ps1 -Suite python -Coverage
.\tests\run-tests.ps1 -Suite frontend -Mode verify
.\tests\run-tests.ps1 -Suite frontend -Mode integration
.\tests\run-tests.ps1 -Suite smoke
~~~

O runner Java separa unitarios e integracao. O runner Python executa tests/python, que cobre contratos compartilhados, schemas de AI e Reporting, eventos e componentes auxiliares. O runner frontend executa type-check, lint, Vitest, build e Playwright conforme o modo.

Runner dedicado para testes unitarios:

~~~powershell
.\tests\run-unit-tests.ps1 -Suite all
.\tests\run-unit-tests.ps1 -Suite python -Coverage
.\tests\run-unit-tests.ps1 -Suite java -IncludeIntegration
~~~

### 13.1 Smoke operacional

~~~powershell
docker compose -f backend-java/docker-compose.yml up -d --build
.\tests\smoke\run-smoke.ps1
~~~

Esse smoke verifica servicos Compose, health checks dos servicos funcionais, RabbitMQ, Redis, MinIO e observabilidade. Falhas de telemetria sao reportadas separadamente.

### 13.2 Newman e contratos HTTP

Com o Gateway e os servicos ativos, use uma credencial descartavel:

~~~powershell
.\tests\newman\run-newman.ps1 -Password "SENHA_DE_TESTE"
~~~

Execucao direta:

~~~powershell
npx --yes newman run tests/newman/promptuario.postman_collection.json -e tests/newman/promptuario.postman_environment.json --env-var "email=admin@promptuario.health" --env-var "password=SENHA_DE_TESTE" --reporters cli,junit --reporter-junit-export tests/newman/results/newman.xml
~~~

O resultado JUnit fica em tests/newman/results/newman.xml.

### 13.3 Seguranca

Executar somente em ambiente descartavel:

~~~powershell
.\tests\run-tests.ps1 -Suite security -SecurityPassword "SENHA_DE_TESTE"
~~~

Esse runner executa npm audit, pip-audit, bandit, OWASP Dependency-Check nos modulos Java e, quando informado, Newman para seguranca.

Para separar escopos:

~~~powershell
.\tests\security\run-security.ps1 -Scope dependencies -ContinueOnError
.\tests\security\run-security.ps1 -Scope api -NewmanPassword "SENHA_DE_TESTE"
~~~

### 13.4 Carga centralizada

O runner exige credenciais descartaveis:

~~~powershell
$env:K6_EMAIL = 'load-test@example.invalid'
$env:K6_PASSWORD = 'SENHA_DE_TESTE'
.\tests\run-tests.ps1 -Suite load
.\tests\load\run-load.ps1 -VUs 25 -Duration 5m
~~~

O cenario tests/load/promptuario.js mede login, listagens paginadas e, se K6_PATIENT_ID for informado, solicitacoes de IA.

### 13.5 Mutacao centralizada

~~~powershell
.\tests\run-tests.ps1 -Suite mutation -MutationScope java
.\tests\run-tests.ps1 -Suite mutation -MutationScope python
.\tests\run-tests.ps1 -Suite mutation -MutationScope frontend
~~~

O runner usa PIT para Java, Mutmut para Python e Stryker com Vitest para frontend. O escore minimo configurado para PIT e 70%; os mutantes sobreviventes devem ser justificados.

## 14. Execucao equivalente ao CI

.github/workflows/backend-ci.yml executa Ruff, Pytest com cobertura, Maven com JaCoCo nos cinco modulos Java, type-check, ESLint, Vitest com cobertura e build do frontend.

.github/workflows/e2e-staging.yml executa Playwright contra staging. Os workflows de Docker e deploy executam build das imagens e docker compose config antes do deploy.

## 15. Evidencias e criterios de aprovacao

Arquivar logs, relatorios Surefire/JaCoCo, cobertura Python/frontend, relatorio Playwright, smoke Compose, resultados e dashboards k6, relatorios PIT, regression-summary.json, Newman JUnit e evidencias de DLQ/reprocessamento, sempre com commit, ambiente e data/hora.

Uma rodada somente deve ser aprovada quando os testes esperados terminarem sem falhas nao justificadas e os incidentes possuirem causa, impacto, correcao e teste de regressao registrados.

## 16. Limpeza

~~~powershell
docker compose -f backend-java/docker-compose.yml down
~~~

Para remover tambem os volumes locais, somente em ambiente descartavel:

~~~powershell
docker compose -f backend-java/docker-compose.yml down -v
~~~
