# CI/CD Setup - PROMPTUARIO_2026

**Data da revisão:** 05 de dezembro de 2026
**Status:** ✅ **Workflows atuais verificados**

---

## 📋 Workflows Implementados

O pipeline atual utiliza **GitHub Actions** com 3 workflows principais:

| Workflow | Arquivo | Evento | Ações |
|----------|---------|--------|-------|
| **Backend CI** | `.github/workflows/backend-ci.yml` | Push/PR em `backend-java/` | Testes Maven e AI Python |
| **Frontend** | Vercel/scripts locais | Alterações em `frontend/` | type-check, lint, testes e build locais |
| **Docker Build** | `.github/workflows/docker-build.yml` | Push em `main` ou `developer` | Build + Push para GitHub Container Registry (GHCR) |
| **Deploy** | `.github/workflows/deploy.yml` | Push em `main` | Deploy via SSH para servidor de produção |

---

## 🔧 Workflow: Backend CI

**Arquivo:** `.github/workflows/backend-ci.yml`

```yaml
name: Backend CI

on:
  push:
    paths: ['backend-java/**']
  pull_request:
    paths: ['backend-java/**']
```

### Jobs

Os módulos Spring Boot executam `mvn test`. O AI Service Python executa os testes Python definidos no workflow.

### Serviços na matrix
```
gateway, iam-service, patient-clinical-service, ai-service, reporting-service, backup-service
```

### Dependências
- Java 21 e Maven para os módulos Spring Boot
- Python 3.12 e pytest para o AI Service

---

## 🐳 Workflow: Docker Build & Publish

**Arquivo:** `.github/workflows/docker-build.yml`

```yaml
name: Docker Build & Publish

on:
  push:
    branches: [main, developer]
```

### Jobs

1. **docker-build** (matrix: IAM, Patient-Clinical, Backup e Gateway)
   - Build multi-plataforma com BuildKit
   - Push para `ghcr.io/<owner>/promptuario-<service>:latest`
   - Push para `ghcr.io/<owner>/promptuario-<service>:<commit-sha>`
   - Cache de camadas via GitHub Actions

2. **docker-build-ai** e **docker-build-reporting**
   - Build e publicação das imagens Python AI e Spring Boot Reporting

### Registry
```
ghcr.io/<organization>/promptuario-iam-service
ghcr.io/<organization>/promptuario-patient-clinical-service
ghcr.io/<organization>/promptuario-backup-service
ghcr.io/<organization>/promptuario-ai-service
ghcr.io/<organization>/promptuario-reporting-service
ghcr.io/<organization>/promptuario-gateway
```

---

## 🚀 Workflow: Deploy

**Arquivo:** `.github/workflows/deploy.yml`

```yaml
name: Deploy

on:
  push:
    branches: [main]
```

Realiza deploy automático via SSH no servidor de produção:
```bash
cd PROMPTUARIO_CORPORATIVO
git pull origin main
cd backend-java
docker compose up --build -d
```

### Secrets Necessários

| Secret | Descrição |
|--------|-----------|
| `SERVER_HOST_BACKEND` | IP/DNS do servidor de produção |
| `SERVER_USER_BACKEND` | Usuário SSH |
| `SERVER_SSH_KEY_BACKEND` | Chave privada SSH |
| `PROD_API_URL` | URL da API para build do frontend |

---

## 🧪 Smoke Test Runner

**Arquivo:** `ci/smoke_test_runner.py`

Runner simples utilizado pela CI para validar serviços em deploy:
```python
# Executa o script de smoke tests do backend
python backend-java/scripts/fastapi_services_smoke.py
```

---

## 📊 Cobertura de Testes por Serviço

| Serviço | Test Files | Frameworks |
|---------|-----------|------------|
| **IAM** | `backend-java/iam-service/src/test` | JUnit 5, Mockito e Testcontainers |
| **Patient-Clinical** | testes JUnit em `backend-java/patient-clinical-service/src/test` | Maven/JUnit |
| **AI** | `test_ai_service.py`, `test_llm_client.py`, `test_schemas.py`, `test_ai_integration_existing_db.py` | pytest |
| **Reporting** | `backend-java/reporting-service/src/test` | JUnit 5 e Spring Boot Test |
| **Gateway** | testes JUnit em `backend-java/gateway/src/test` | Maven/JUnit |

---

## 🔒 Boas Práticas Implementadas

- ✅ **Concorrência**: Workflows com `concurrency` para cancelar execuções duplicadas
- ✅ **Cache**: Cache Maven/Pip e camadas Docker (BuildKit)
- ✅ **Matrix Strategy**: Execução paralela por serviço
- ✅ **Artefatos**: Upload de relatórios de cobertura
- ✅ **Isolamento de Paths**: Workflows de backend disparam quando `backend-java/**` é alterado
- ✅ **Branch Protection**: (recomendado) Exigir checks passando em `main`

---

## 📝 Recomendações

1. Configurar **branch protection** em `main` exigindo os checks dos workflows
2. Adicionar **job de staging** antes do deploy em produção
3. Integrar **scanner de vulnerabilidades** (Trivy) nas imagens Docker
4. Configurar **notificações** (Slack/Discord) para falhas no CI/CD

---

## 🔄 Fluxo Completo

```
Desenvolvedor faz push → GitHub Actions detecta mudanças
    ↓
   [Backend CI] Lint + Tests
    ↓
   [Docker Build] Build + Push para GHCR
    ↓
   [Deploy] (apenas main) SSH → git pull → docker compose up -d
    ↓
   [Smoke Tests] Valida serviços em funcionamento
```

---

**Documento Gerado:** 20 de julho de 2026  
**Versão:** 1.2.0  
**Responsável:** Equipe de Engenharia PROMPTUARIO
## Correção da arquitetura vigente (05/12/2026)

Os workflows atuais usam `backend-java/**`, Java 21/Maven para os módulos Spring Boot e pytest apenas para o AI Service Python. Existem `backend-ci.yml`, `docker-build.yml` e `deploy.yml`; não existe `frontend-ci.yml`. O frontend é validado localmente e publicado na Vercel.
