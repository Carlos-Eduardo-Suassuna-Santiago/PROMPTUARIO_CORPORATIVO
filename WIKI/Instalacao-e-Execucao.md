# Instalação e Execução

## Pré-requisitos

- Docker 26 ou superior.
- Docker Compose 2 ou superior.
- JDK 21 para desenvolvimento Java.
- Maven 3.9 ou superior.
- Python 3.12.
- Node.js 20 e NPM.
- GNU Make opcional.

## Backend completo

```bash
cd backend-java
docker compose up -d --build
docker compose ps
```

Com Make:

```bash
cd backend-java
make up
make health
```

## Frontend em desenvolvimento

```bash
cd frontend
npm ci
npm run dev
```

O frontend de desenvolvimento utiliza `http://localhost:8000/api/v1`.

## Frontend em Docker

```bash
docker compose -f frontend/docker-compose.yml up -d --build
```

## Executar um serviço Java

Exemplo:

```bash
cd backend-java/patient-clinical-service
mvn clean test
mvn spring-boot:run
```

## Executar o AI Service

```bash
cd backend-java/ai-service
python -m pip install -r requirements.txt
pytest tests -m "not integration"
```

## Configuração `.env`

Exemplo mínimo:

```dotenv
JWT_SECRET_KEY=troque-por-um-segredo-com-pelo-menos-32-caracteres
LLM_API_KEY=
LLM_API_BASE_URL=https://api.openai.com/v1
LLM_MODEL=gpt-4o-mini
GOOGLE_CLIENT_ID=
GOOGLE_CLIENT_SECRET=
FRONTEND_CALLBACK_URL=http://localhost:3000/auth/callback
```

## Encerrar

```bash
cd backend-java
docker compose down
```

Para remover volumes locais:

```bash
docker compose down -v
```
