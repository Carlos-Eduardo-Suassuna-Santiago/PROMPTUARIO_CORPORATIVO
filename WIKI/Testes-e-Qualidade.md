# Testes e Qualidade

## Tipos de teste

- Unitários Java.
- Unitários Python.
- Frontend Vitest.
- Integração com Testcontainers.
- Contratos HTTP/DTO.
- E2E Playwright.
- Segurança.
- Carga.
- Mutação.
- Smoke tests.
- Newman/Postman.

## Java

```bash
cd backend-java
mvn -B -f iam-service/pom.xml test
mvn -B -f patient-clinical-service/pom.xml test
mvn -B -f gateway/pom.xml test
mvn -B -f reporting-service/pom.xml test
mvn -B -f backup-service/pom.xml test
```

## Python

```bash
cd backend-java
PYTHONPATH=. pytest ai-service/tests -m "not integration"
```

## Frontend

```bash
cd frontend
npm run type-check
npm run lint
npm run test
npm run build
```

## E2E

```bash
cd frontend
npm run test:e2e
```

## Runners centralizados

```powershell
.\tests\run-tests.ps1 -Suite java -Mode unit
.\tests\run-tests.ps1 -Suite java -Mode verify
.\tests\run-tests.ps1 -Suite python
.\tests\run-tests.ps1 -Suite frontend -Mode verify
.\tests\run-tests.ps1 -Suite smoke
.\tests\run-tests.ps1 -Suite security
.\tests\run-tests.ps1 -Suite load
.\tests\run-tests.ps1 -Suite mutation
```

Os testes de integração Java usam Docker/Testcontainers e dependem do daemon Docker ativo.

Referência: `tests/README.md`.
