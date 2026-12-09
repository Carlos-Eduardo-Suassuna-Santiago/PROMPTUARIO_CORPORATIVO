# Arquitetura

## Estilo arquitetural

A solução adota microsserviços, API Gateway, persistência isolada por domínio, comunicação orientada a eventos e observabilidade distribuída.

## Diagrama de containers

```mermaid
flowchart TB
    U[Usuários] --> FE[Frontend SPA]
    FE --> GW[API Gateway :8000]

    GW --> IAM[IAM :8001]
    GW --> PC[Patient-Clinical :8002]
    GW --> AI[AI :8004]
    GW --> RP[Reporting :8005]

    IAM --> IAMDB[(PostgreSQL iam_db)]
    PC --> PCDB[(PostgreSQL patient_clinical_db)]
    AI --> AIDB[(MongoDB ai_db)]
    RP --> RPDB[(PostgreSQL reporting_db)]

    IAM --> REDIS[(Redis)]
    IAM --> MQ[RabbitMQ]
    PC --> MQ
    AI --> MQ
    RP --> MQ

    PC --> S3[(MinIO/S3)]
    RP --> S3
    BK[Backup :8006] --> S3
```

## Fluxo de uma requisição

1. O frontend envia a requisição para o Gateway.
2. O Gateway aplica CORS e regras de segurança.
3. O JWT é validado e comparado com a blacklist no Redis.
4. Rate limiting e circuit breaker são aplicados.
5. A requisição é encaminhada ao serviço correto.
6. O serviço valida RBAC e executa a operação.
7. Eventos relevantes podem ser publicados no RabbitMQ.
8. Métricas e traces são enviados à observabilidade.

## Comunicação

- Comunicação síncrona: HTTP/REST entre frontend, Gateway e serviços.
- Comunicação assíncrona: RabbitMQ para eventos de domínio e geração de PDFs.
- Processamento interno de PDF: Spring AMQP no `patient-clinical-service`.
- Não existe um container separado de worker para o PDF de prescrições.

## Persistência por serviço

| Serviço | Banco |
|---|---|
| IAM | PostgreSQL `iam_db` |
| Patient-Clinical | PostgreSQL `patient_clinical_db` |
| AI | MongoDB `ai_db` |
| Reporting | PostgreSQL `reporting_db` |

Referências: `README.md`, `backend-java/README.md` e `DOCUMENTATION/DOCS/ARQUITETURA_DE_SOFTWARE.md`.
