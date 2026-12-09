# Estrutura do Repositório

```text
PROMPTUARIO_CORPORATIVO/
├── backend-java/       Implementação principal atual
├── frontend/           SPA React/TypeScript
├── backend/            Implementação histórica Python
├── tests/              Suítes e runners centralizados
├── ci/                 Utilitários de smoke test
├── DOCUMENTATION/      Documentação técnica e arquitetural
├── Planejamento/       Planos de migração e documentação acadêmica
├── DIARIO_DE_BORDO.md  Decisões e ocorrências do projeto
└── .github/workflows/  CI, build de imagens e deploy
```

## `backend-java/`

Contém a implementação usada por CI e deploy:

- `gateway/`
- `iam-service/`
- `patient-clinical-service/`
- `ai-service/`
- `reporting-service/`
- `backup-service/`
- `observability/`
- `docker-compose.yml`
- `Makefile`

## `frontend/`

Contém API client, páginas, componentes, store de autenticação, testes Vitest e cenários Playwright.

## `backend/`

Contém a implementação anterior em Python/FastAPI. Inclui documentos de fases e backups históricos da unificação dos serviços clínicos.

## `tests/`

Centraliza testes Java, Python, frontend, segurança, carga, mutação, Newman, smoke e integração.

## `DOCUMENTATION/`

Contém requisitos, arquitetura, modelos de dados, endpoints, testes, diagramas e operação.

## `.github/workflows/`

Contém:

- `backend-ci.yml`
- `docker-build.yml`
- `deploy.yml`

## Convenção de divergências

Em caso de conflito documental:

1. Priorizar o código atual.
2. Consultar `backend-java/README.md`.
3. Consultar `backend-java/docker-compose.yml`.
4. Usar `DOCUMENTATION/DOCS/ARQUITETURA_DE_SOFTWARE.md` como consolidação atual.
