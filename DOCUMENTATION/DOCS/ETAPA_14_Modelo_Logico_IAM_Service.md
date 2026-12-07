# ETAPA 14.1 — IAM SERVICE (REFERÊNCIA CONSOLIDADA)

> Este arquivo é uma referência de compatibilidade. O modelo lógico vigente está consolidado em [ETAPA 14 — Modelo Lógico Unificado de Dados](ETAPA_14_Modelo_Logico_Do_Banco_De_Dados.md), na seção IAM/PostgreSQL `iam_db`.
>
> A fonte de verdade são as migrações Flyway de `backend-java/iam-service/src/main/resources/db/migration/`. O conteúdo abaixo é histórico e não deve ser usado para criar um schema divergente.

## Conteúdo histórico

Este documento descreve o modelo lógico do IAM Service, responsável por identidade, autenticação e ciclo de vida de acesso.

## Tabelas

### users

| Campo | Tipo | Nulo | Chave | Descrição |
|------|------|------|------|-----------|
| id | UUID/String(36) | Não | PK | Identificador do usuário |
| email | varchar(255) | Não | UK | E-mail único de acesso |
| hashed_password | varchar(128) | Não | - | Senha com hash (bcrypt) |
| full_name | varchar(255) | Não | - | Nome completo |
| role | enum | Não | - | ADMIN, DOCTOR, ATTENDANT, PATIENT |
| is_active | boolean | Não | - | Indica se está ativo |
| created_at | datetime tz | Não | - | Criação |
| updated_at | datetime tz | Não | - | Atualização |
| deactivated_at | datetime tz | Sim | - | Desativação |
| deactivation_reason | varchar(255) | Sim | - | Motivo da desativação |

### refresh_tokens

| Campo | Tipo | Nulo | Chave | Descrição |
|------|------|------|------|-----------|
| id | UUID/String(36) | Não | PK | Identificador do token |
| user_id | UUID/String(36) | Não | FK -> users.id | Usuário dono do token |
| token_hash | varchar(128) | Não | UK | Hash do refresh token |
| expires_at | datetime tz | Não | - | Expiração |
| revoked | boolean | Não | - | Revogação |
| created_at | datetime tz | Não | - | Criação |

## Relacionamento

- `users 1 -> N refresh_tokens`
- Um usuário pode possuir múltiplos refresh tokens válidos ou revogados ao longo do tempo.
> **Referência de implementação (05/12/2026):** o modelo IAM vigente está em `backend-java/iam-service`, Spring Boot/Java 21, com PostgreSQL `iam_db`, Redis, Flyway e Spring Security.
