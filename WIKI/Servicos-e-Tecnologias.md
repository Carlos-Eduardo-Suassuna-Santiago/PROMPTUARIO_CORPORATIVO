# Serviços e Tecnologias

## Frontend

- React 18.
- TypeScript.
- Vite.
- Tailwind CSS.
- React Router.
- Axios.
- Zustand.
- TanStack Query.
- Vitest, Testing Library e Playwright.

Porta de desenvolvimento: `5173`. Porta Docker: `80`.

## API Gateway

- Java 21.
- Spring Cloud Gateway.
- JWT.
- Redis.
- Rate limiting.
- Circuit breaker.
- Cache GET.
- Health agregado.

Porta: `8000`.

## IAM Service

Responsável por login, logout, refresh, recuperação de senha, OAuth Google, 2FA, usuários, papéis e blacklist de tokens.

Porta: `8001`. Banco: PostgreSQL `iam_db`.

## Patient-Clinical Service

Responsável por pacientes, agenda, consultas, prontuários, prescrições, exames, atestados, documentos e dashboard.

Porta: `8002`. Banco: PostgreSQL `patient_clinical_db`.

Este serviço unifica os antigos serviços separados de paciente e clínica.

## AI Service

- Python 3.12.
- FastAPI.
- Pydantic.
- MongoDB.
- Redis.
- RabbitMQ.
- Integração com provedores compatíveis com API OpenAI.

Porta: `8004`.

## Reporting Service

- Java 21.
- Spring Boot.
- PostgreSQL.
- RabbitMQ.
- MinIO.
- Exportações e auditoria consolidada.

Porta: `8005`.

## Backup Service

- Java 21.
- Spring Boot.
- Backup e restore.
- Armazenamento no MinIO.

Porta: `8006`.

## Backend legado

`backend/` contém a implementação Python anterior. Deve ser tratado como contexto histórico e compatibilidade. Para implantação, CI e topologia atual, use `backend-java/`.
