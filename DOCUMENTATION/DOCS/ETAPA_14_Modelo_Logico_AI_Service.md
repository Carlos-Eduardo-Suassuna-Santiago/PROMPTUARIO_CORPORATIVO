# ETAPA 14.5 — AI SERVICE (REFERÊNCIA CONSOLIDADA)

> Este arquivo é uma referência de compatibilidade. O modelo lógico vigente está consolidado em [ETAPA 14 — Modelo Lógico Unificado de Dados](ETAPA_14_Modelo_Logico_Do_Banco_De_Dados.md), na seção AI/MongoDB `ai_db`.
>
> A fonte de verdade é `backend-java/ai-service/app/domain/services/ai_service.py`, com a coleção `analysis_jobs`, seus índices criados no startup e referências lógicas a `patient_id`/`record_id`. O conteúdo abaixo é histórico.

## Conteúdo histórico

Este documento descreve o modelo lógico do AI Service. A persistência é feita em MongoDB para acomodar payloads e respostas mais flexíveis.

## Coleção

### analysis_jobs

A coleção principal do AI Service é `analysis_jobs`.

| Campo | Tipo | Nulo | Descrição |
|------|------|------|------|
| _id | string | Não | Identificador do job |
| analysis_type | string | Não | Tipo de análise solicitada |
| patient_id | string | Não | Paciente analisado |
| record_id | string | Sim | Prontuário de origem |
| context | object | Não | Payload contextual da análise |
| status | string | Não | PENDING, RUNNING, COMPLETED, FAILED |
| result | object | Sim | Resultado da IA |
| risk_level | string | Sim | Nível de risco retornado |
| model_version | string | Não | Versão do modelo usado |
| created_at | string/datetime ISO | Não | Data da criação |
| completed_at | string/datetime ISO | Sim | Data da conclusão |
| error | string | Sim | Mensagem de erro em falhas |

## Relacionamentos lógicos

- `record_id` referencia logicamente `medical_records.id` do Clinical Service.
- `patient_id` referencia logicamente `patients.id` do Patient Service.
> **Referência de implementação (05/12/2026):** o modelo AI vigente está em `backend-java/ai-service`, Python/FastAPI, com MongoDB `ai_db`, Redis e RabbitMQ.
