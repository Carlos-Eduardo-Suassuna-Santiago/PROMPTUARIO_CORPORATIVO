# API e Integrações

## Autenticação JWT

Os serviços compartilham JWT assinado com HS256 e a variável `JWT_SECRET_KEY`.

Claims relevantes:

- `sub`
- `role`
- `email`
- `type`
- `iat`
- `exp`
- `jti`, em refresh tokens

## RBAC

Papéis suportados:

- `ADMIN`
- `DOCTOR`
- `ATTENDANT`
- `PATIENT`

A autorização é aplicada no Gateway e nos serviços por meio de regras de segurança.

## OAuth Google

Endpoints principais:

- `GET /api/v1/auth/oauth/google`
- `GET /api/v1/auth/oauth/google/callback`

Variáveis:

- `GOOGLE_CLIENT_ID`
- `GOOGLE_CLIENT_SECRET`
- `OAUTH_REDIRECT_BASE_URL`
- `FRONTEND_CALLBACK_URL`

## 2FA

O IAM utiliza TOTP compatível com aplicativos autenticadores, com segredo Base32 e códigos de seis dígitos.

## Integração RabbitMQ

Serviços publicados no broker:

- IAM: eventos de usuário.
- Patient-Clinical: eventos clínicos e geração de PDF.
- AI: solicitações e conclusões de análises.
- Reporting: eventos e dados consolidados.

## Integração S3/MinIO

Objetos esperados:

- Documentos de pacientes.
- Prescrições.
- Atestados.
- Relatórios.
- Backups.

## Roteamento do Gateway

| Prefixo | Serviço |
|---|---|
| `/api/v1/auth/**`, `/api/v1/users/**` | IAM |
| `/api/v1/patients/**` | Patient-Clinical |
| `/api/v1/appointments/**` | Patient-Clinical |
| `/api/v1/schedules/**` | Patient-Clinical |
| `/api/v1/records/**` | Patient-Clinical |
| `/api/v1/dashboard/**` | Patient-Clinical |
| `/api/v1/ai/**` | AI |
| `/api/v1/reports/**` | Reporting |
| `/api/v1/admin/**` | Reporting |
| `/api/v1/audit/**` | Reporting |

## Endpoints principais

### IAM

- `POST /api/v1/auth/login`
- `POST /api/v1/auth/refresh`
- `POST /api/v1/auth/logout`
- `POST /api/v1/auth/change-password`
- `POST /api/v1/auth/forgot-password`
- `POST /api/v1/auth/reset-password`
- `POST /api/v1/auth/register-patient`
- `/api/v1/users/**`

### Patient-Clinical

- `/api/v1/patients/**`
- `/api/v1/appointments/**`
- `/api/v1/schedules/**`
- `/api/v1/records/**`
- `/api/v1/dashboard/**`

### AI

- `POST /api/v1/ai/analyze`
- `GET /api/v1/ai/jobs/{job_id}`
- `GET /api/v1/ai/records/{record_id}/analyses`

### Reporting

- `/api/v1/reports/export/**`
- `/api/v1/reports/consultations`
- `/api/v1/reports/patients`
- `/api/v1/reports/doctors`

## Atenção

A API do Backup não possui rota cadastrada no Gateway atual e deve ser acessada diretamente na porta `8006` ou por uma camada adicional.
