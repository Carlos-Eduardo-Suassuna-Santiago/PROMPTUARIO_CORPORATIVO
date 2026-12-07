# ETAPA 15 — PLANEJAMENTO DE LOGS DE AUDITORIA PARA OPERAÇÕES DE BANCO DE DADOS

> **Estado atual:** a auditoria já possui implementação no IAM (`IamAuditService`, `IamAuditRequestInterceptor`, `AuditLog` e `V3__init_iam_audit_logs.sql`). A observabilidade ativa usa stdout/Actuator, Prometheus, Grafana, Jaeger e OTEL Collector. Loki permanece como evolução planejada e não está ativo no Compose atual; referências a `clinical-service` devem ser lidas como `patient-clinical-service`.

## Implementação vigente

Esta etapa deixou de ser apenas planejamento. A auditoria implementada é persistida localmente nos bancos PostgreSQL do IAM e do Patient-Clinical, consultada pelo Reporting e registrada em arquivo JSON Lines no Backup Service para operações de restore/drill.

Logs operacionais continuam sendo enviados para stdout/stderr dos containers. Não existe Loki ativo no `backend-java/docker-compose.yml`; portanto, auditoria persistida, logs operacionais e métricas Prometheus são mecanismos diferentes.

### Hierarquia real dos componentes

```text
backend-java/
├── iam-service/
│   ├── src/main/java/.../service/IamAuditService.java
│   ├── src/main/java/.../service/IamAuditRequestInterceptor.java
│   ├── src/main/java/.../model/AuditLog.java
│   └── src/main/resources/db/migration/V3__init_iam_audit_logs.sql
├── patient-clinical-service/
│   ├── src/main/java/.../shared/audit/AuditService.java
│   ├── src/main/java/.../shared/audit/AuditRequestInterceptor.java
│   ├── src/main/java/.../shared/model/AuditLog.java
│   └── src/main/resources/db/migration/V1__init_patient_clinical_schema.sql
├── reporting-service/
│   ├── src/main/java/.../service/AuditQueryService.java
│   ├── src/main/java/.../web/AuditController.java
│   └── src/main/resources/application.yml
├── backup-service/
│   └── src/main/java/.../service/RestoreAuditService.java
└── observability/
    ├── prometheus/prometheus.yml
    └── prometheus/alerts.yml
```

## 1. Auditoria persistida

### IAM e Patient-Clinical

Os dois serviços possuem uma tabela local `audit_logs` com o mesmo contrato lógico:

| Campo | Finalidade |
|---|---|
| `id` | Identificador textual UUID |
| `service_name` | Serviço proprietário do evento |
| `table_name` | Recurso/tabela lógico afetado |
| `operation` | Operação executada, como `INSERT`, `UPDATE`, `DEACTIVATE`, `AUTH_LOGIN` ou `HTTP_*` |
| `record_id` | Registro afetado, quando aplicável |
| `user_id` | Usuário autenticado/ator |
| `user_role` | Papel do ator |
| `user_email` | E-mail associado ao evento |
| `old_values` | Valores anteriores em JSONB, quando fornecidos |
| `new_values` | Valores novos/metadados em JSONB |
| `ip_address` | IP direto ou primeiro valor de `X-Forwarded-For` |
| `request_id` | Identificador da requisição |
| `correlation_id` | Identificador de correlação |
| `timestamp` | Instante do evento |

Índices implementados: serviço/timestamp, usuário, operação e correlation ID. As migrações são:

- IAM: `V3__init_iam_audit_logs.sql`;
- Patient-Clinical: definição de `audit_logs` em `V1__init_patient_clinical_schema.sql`.

### IAM

`IamAuditService` grava eventos em transação `REQUIRES_NEW`, preservando a auditoria mesmo quando a operação principal possui transação própria. `IamAuditRequestInterceptor` registra requisições autenticadas concluídas, ignorando Actuator, health check e as próprias rotas de auditoria.

Eventos de domínio registrados pelo código incluem criação/cadastro de usuário, atualização, desativação, reativação, troca de role, login, login OAuth, alteração de senha e redefinição de senha. O código também registra metadados de sucesso e motivo quando disponíveis.

### Patient-Clinical

`AuditService` identifica o usuário pelo contexto JWT, captura role/e-mail, IP, request ID e correlation ID, e persiste em `REQUIRES_NEW`. `AuditRequestInterceptor` registra requisições autenticadas após a resposta, sem alterar o resultado original se a gravação da auditoria falhar.

O serviço possui auditoria de operações de domínio e de requisições HTTP. Os históricos específicos de prontuários, prescrições, exames, atestados e medicamentos também são tabelas de domínio próprias; não devem ser confundidos com `audit_logs`.

## 2. Consulta cross-service no Reporting

O Reporting não replica as tabelas de auditoria. `AuditQueryService` abre conexões JDBC somente leitura/configuradas para:

- `iam_db`, por `AUDIT_IAM_DB_URL`, `AUDIT_IAM_DB_USER` e `AUDIT_IAM_DB_PASSWORD`;
- `patient_clinical_db`, por `AUDIT_CLINICAL_DB_URL`, `AUDIT_CLINICAL_DB_USER` e `AUDIT_CLINICAL_DB_PASSWORD`.

`AuditController` expõe, com role `ADMIN` validada pelo header propagado pelo Gateway:

| Endpoint | Finalidade |
|---|---|
| `GET /api/v1/audit/logs` | Consulta paginada e filtrável por serviço, tabela, operação, usuário e período |
| `GET /api/v1/audit/summary` | Totais por operação, serviço e tabela |
| `GET /api/v1/audit/suspicious` | Alertas de excesso de deletes e tentativas de login falhas |
| `GET /api/v1/audit/export` | Exportação CSV, limitada a 10.000 registros |

Os serviços aceitos são `iam`, `clinical`/`patient-clinical` e `all`; o Reporting normaliza aliases legados. A consulta de auditoria não busca dados do MongoDB do AI nem da tabela `report_audit_logs` neste agregador.

## 3. Reporting e Backup

O Reporting mantém `report_audit_logs` para eventos próprios de solicitação e conclusão de jobs de relatório. Essa tabela é distinta das tabelas `audit_logs` cross-service.

O Backup Service usa `RestoreAuditService` para registrar eventos `RESTORE` e `DRILL` em duas trilhas:

- logger dedicado `br.edu.ifrn.promptuario.backup.AUDIT.RESTORE`;
- arquivo JSON Lines `{BACKUP_ROOT_DIR}/restore-audit.log`.

Cada entrada contém evento, alvo, artefato, hash SHA-256 esperado, sucesso, duração, mensagem sanitizada e timestamp. A falha de gravação da auditoria não interrompe a restauração; o serviço registra um warning.

## 4. AI Service

O AI não possui tabela relacional `audit_logs` nem endpoint específico de auditoria implementado. O ciclo dos jobs `analysis_jobs` registra status, resultado, erro, latência, modelo e timestamps no MongoDB `ai_db`; o serviço também publica métricas e logs operacionais. Eventos de análise são observáveis por `AnalysisCompleted` e pelas métricas do serviço.

## 5. Contexto e segurança

O Gateway propaga `X-User-Id`, `X-User-Role`, `X-User-Email`, `X-Request-Id` e `X-Correlation-Id`. Os interceptors usam esses dados junto ao contexto JWT para preencher a auditoria. O acesso de consulta agregada é restrito a `ADMIN` no Reporting.

Os payloads `old_values` e `new_values` são JSONB e devem conter somente os dados necessários para rastreabilidade. Segredos, tokens, senhas e credenciais não fazem parte do contrato de auditoria.

## 6. Observabilidade operacional

```mermaid
flowchart LR
    IAM[ IAM AuditLog\n iam_db ] --> REP[Reporting AuditQueryService]
    PC[ Patient-Clinical AuditLog\n patient_clinical_db ] --> REP
    REP --> API[GET /api/v1/audit/*\nADMIN]
    BACKUP[RestoreAuditService] --> FILE[restore-audit.log\nJSON Lines]
    SERVICES[Containers] --> STDOUT[stdout/stderr]
    STDOUT --> PROM[Prometheus/Grafana\nmetrics and dashboards]
    SERVICES -. traces .-> OTEL[OTEL Collector] --> JAEGER[Jaeger]
```

Prometheus, Grafana, Jaeger e OTEL Collector estão ativos. Loki, Alertmanager, ELK e retenção automática de sete anos não estão implementados no Compose e não devem ser tratados como funcionalidades entregues.

## 7. Validação

```bash
cd backend-java
make test-svc SVC=iam-service
make test-patient-clinical
cd reporting-service && mvn test
cd ../backup-service && mvn test
```

Validar também:

```bash
curl -H "Authorization: Bearer <JWT_ADMIN>" \
  http://localhost:8000/api/v1/audit/summary

docker compose -f backend-java/docker-compose.yml logs -f iam-service
docker compose -f backend-java/docker-compose.yml logs -f backup-service
```

## Conteúdo histórico

As seções abaixo são preservadas apenas para rastreabilidade do planejamento anterior. Exemplos de middleware Python, decorators FastAPI, tabelas `service_audit_logs`, integração Loki, retenção fixa de sete anos, endpoint `/records/{recordId}/history` e metas de auditoria não representam necessariamente contratos implementados. Em caso de divergência, prevalecem o código, as migrações e os endpoints descritos nesta seção.

Este documento define a estratégia de implementação de auditoria para operações sensíveis de banco de dados no PROMPTUARIO Backend.

---

## 1. Objetivo

Implementar um sistema de logs de auditoria que permita rastreabilidade completa de operações críticas, conformidade regulatória (LGPD, segurança), diagnóstico de problemas e investigação de incidentes.

---

## 2. Princípios de Auditoria

- **Imutabilidade:** Registros de auditoria nunca devem ser alterados ou deletados.
- **Contexto completo:** Cada log deve conter quem fez, quando, o quê e por quê.
- **Não-repúdio:** Operações devem ser rastreáveis ao usuário responsável.
- **Retenção:** Manter histórico por período definido por política de conformidade.
- **Integração:** Logs devem fluir para Loki e ferramentas de observabilidade.
- **Performance:** Não impactar latência das operações críticas.

---

## 3. Operações a Serem Auditadas

### 3.1 IAM Service

| Operação | Entidade | Dados a Registrar | Nível de Risco |
|----------|----------|------------------|----------------|
| CREATE | users | user_id, email, role, created_by | ALTO |
| UPDATE | users | user_id, email, role, fields_changed, changed_by | ALTO |
| DELETE | users | user_id, deleted_by, deactivation_reason | ALTO |
| LOGIN | users | user_id, email, ip_address, timestamp, success/failure | MÉDIO |
| LOGOUT | users | user_id, email, timestamp | MÉDIO |
| TOKEN_ISSUE | refresh_tokens | user_id, expires_at, issuer | MÉDIO |
| TOKEN_REVOKE | refresh_tokens | user_id, revoked_by, reason | MÉDIO |
| PASSWORD_CHANGE | users | user_id, changed_by, timestamp | ALTO |

### 3.2 Patient Service

| Operação | Entidade | Dados a Registrar | Nível de Risco |
|----------|----------|------------------|----------------|
| CREATE | patients | patient_id, user_id, created_by | ALTO |
| UPDATE | patients | patient_id, fields_changed, updated_by | ALTO |
| DELETE/ANONYMIZE | patients | patient_id, deleted_by, reason (LGPD) | CRÍTICO |
| ADD | allergies | patient_id, substance, severity, added_by | MÉDIO |
| UPDATE | allergies | allergy_id, changes, updated_by | MÉDIO |
| REMOVE | allergies | allergy_id, removed_by, reason | MÉDIO |
| ADD | vaccines | patient_id, vaccine_name, added_by | MÉDIO |
| ADD | medications | patient_id, medication_name, added_by | MÉDIO |

### 3.3 Clinical Service

| Operação | Entidade | Dados a Registrar | Nível de Risco |
|----------|----------|------------------|----------------|
| CREATE | appointments | appointment_id, patient_id, doctor_id, created_by | MÉDIO |
| UPDATE | appointments | appointment_id, status_change, updated_by | MÉDIO |
| CANCEL | appointments | appointment_id, reason, cancelled_by | MÉDIO |
| CREATE | medical_records | record_id, appointment_id, doctor_id, created_by | CRÍTICO |
| UPDATE | medical_records | record_id, diagnosis, treatment_plan, updated_by | CRÍTICO |
| CREATE | prescriptions | prescription_id, medications, doctor_id, created_by | CRÍTICO |
| CREATE | exam_requests | exam_id, exam_type, urgency, created_by | MÉDIO |

### 3.4 Reporting Service

| Operação | Entidade | Dados a Registrar | Nível de Risco |
|----------|----------|------------------|----------------|
| CREATE | report_jobs | job_id, report_type, parameters, requested_by | MÉDIO |
| COMPLETE | report_jobs | job_id, result_rows, output_format, completed_at | MÉDIO |
| FAIL | report_jobs | job_id, error_reason | MÉDIO |
| DOWNLOAD | report_jobs | job_id, downloaded_by, ip_address, timestamp | MÉDIO |

### 3.5 AI Service

| Operação | Entidade | Dados a Registrar | Nível de Risco |
|----------|----------|------------------|----------------|
| CREATE | analysis_jobs | job_id, analysis_type, patient_id, created_by | MÉDIO |
| COMPLETE | analysis_jobs | job_id, result_summary, risk_level | MÉDIO |
| FAIL | analysis_jobs | job_id, error_reason | MÉDIO |

---

## 4. Estratégia de Implementação

### 4.1 Padrão de Auditoria por Serviço

Cada serviço implementará auditoria seguindo este padrão:

#### 4.1.1 Tabela de Auditoria Local

```sql
CREATE TABLE service_audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    operation VARCHAR(50) NOT NULL,       -- CREATE, UPDATE, DELETE, LOGIN, etc.
    entity_type VARCHAR(100) NOT NULL,    -- users, patients, medical_records, etc.
    entity_id VARCHAR(36) NOT NULL,
    user_id VARCHAR(36) NOT NULL,
    old_values JSONB,                     -- Valores anteriores (UPDATE/DELETE)
    new_values JSONB,                     -- Valores novos (CREATE/UPDATE)
    ip_address INET,
    user_agent TEXT,
    status VARCHAR(20) NOT NULL,          -- SUCCESS, FAILURE
    error_reason TEXT,
    request_id UUID,                      -- Correlação com logs
    timestamp TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    metadata JSONB                        -- Campo extensível
);

CREATE INDEX idx_service_audit_user ON service_audit_logs(user_id, timestamp DESC);
CREATE INDEX idx_service_audit_entity ON service_audit_logs(entity_type, entity_id, timestamp DESC);
```

#### 4.1.2 Middleware de Auditoria

```python
# shared/middleware/audit.py

class AuditMiddleware:
    async def __call__(self, request, call_next):
        request_id = str(uuid.uuid4())
        request.state.request_id = request_id
        request.state.user_id = extract_user_id_from_jwt(request)
        request.state.ip_address = request.client.host
        
        start_time = time.time()
        response = await call_next(request)
        elapsed = time.time() - start_time
        
        # Log estruturado para Loki
        audit_logger.info(
            "request_completed",
            extra={
                "request_id": request_id,
                "method": request.method,
                "path": request.url.path,
                "user_id": request.state.user_id,
                "status_code": response.status_code,
                "elapsed_ms": int(elapsed * 1000),
            }
        )
        
        return response
```

#### 4.1.3 Decorador para Captura Automática

```python
# shared/audit/decorators.py

def audit_operation(
    operation: str,
    entity_type: str,
    capture_old: bool = False,
    capture_new: bool = True
):
    def decorator(func):
        @wraps(func)
        async def wrapper(*args, **kwargs):
            # Capturar antes (se UPDATE/DELETE)
            old_values = None
            if capture_old and 'entity_id' in kwargs:
                old_values = await fetch_entity(entity_type, kwargs['entity_id'])
            
            # Executar operação
            try:
                result = await func(*args, **kwargs)
                status = "SUCCESS"
                error_reason = None
            except Exception as e:
                status = "FAILURE"
                error_reason = str(e)
                raise
            finally:
                # Registrar auditoria
                await audit_service.log(
                    operation=operation,
                    entity_type=entity_type,
                    entity_id=kwargs.get('entity_id'),
                    user_id=get_current_user_id(),
                    old_values=old_values,
                    new_values=result if status == "SUCCESS" else None,
                    ip_address=get_client_ip(),
                    status=status,
                    error_reason=error_reason,
                    request_id=get_request_id(),
                )
            
            return result
        return wrapper
    return decorator
```

### 4.2 Integração com Observabilidade

#### 4.2.1 Loki (Logs Centralizados)

Todos os logs de auditoria devem incluir labels estruturados:

```yaml
# Loki scrape config
relabel_configs:
  - source_labels: [service]
    target_label: job
  - source_labels: [operation]
    target_label: audit_operation
  - source_labels: [entity_type]
    target_label: audit_entity
```

Query exemplo em Grafana:
```logql
{job="iam-service", audit_operation="CREATE"} |= "users" | json | select_by_labels(user_id, timestamp)
```

#### 4.2.2 Prometheus (Métricas de Auditoria)

```python
# shared/metrics/audit_metrics.py

audit_operations_total = Counter(
    'audit_operations_total',
    'Total audit operations',
    ['service', 'operation', 'entity_type', 'status']
)

audit_operation_duration = Histogram(
    'audit_operation_duration_seconds',
    'Duration of audit operations',
    ['service', 'operation']
)
```

#### 4.2.3 Alertas

```yaml
# prometheus/alerts.yml

groups:
  - name: audit_alerts
    rules:
      - alert: AuditLogWriteFailure
        expr: rate(audit_write_errors_total[5m]) > 0
        for: 5m
        annotations:
          summary: "Audit logging failure detected"
      
      - alert: SuspiciousAuthenticationActivity
        expr: rate(audit_operations_total{operation="LOGIN", status="FAILURE"}[1m]) > 10
        for: 2m
        annotations:
          summary: "Multiple failed login attempts"
```

---

## 5. Estrutura de Log de Auditoria

### 5.1 Formato JSON para Loki/ELK

```json
{
  "timestamp": "2026-05-11T10:30:45.123Z",
  "request_id": "550e8400-e29b-41d4-a716-446655440000",
  "service": "clinical-service",
  "operation": "CREATE",
  "entity_type": "medical_records",
  "entity_id": "med-001",
  "user_id": "usr-doc-001",
  "user_role": "DOCTOR",
  "ip_address": "192.168.1.100",
  "user_agent": "Mozilla/5.0...",
  "status": "SUCCESS",
  "old_values": null,
  "new_values": {
    "id": "med-001",
    "appointment_id": "apt-001",
    "chief_complaint": "Dor de cabeça",
    "diagnosis": "Enxaqueca"
  },
  "duration_ms": 145,
  "error_reason": null,
  "metadata": {
    "affected_entities": ["patient:pat-001"],
    "data_classification": "SENSITIVE"
  }
}
```

### 5.2 Retenção de Logs

| Tipo de Operação | Retenção | Motivo |
|------------------|----------|--------|
| CREATE/UPDATE/DELETE críticos | 7 anos | LGPD, conformidade |
| LOGIN/LOGOUT | 1 ano | Segurança, auditoria |
| READ (se houver) | 90 dias | Diagnóstico |
| Dados pessoais deletados | 7 anos | Rastreabilidade de LGPD |

---

## 6. Plano de Implementação

### Fase 1 — Fundação (Semana 1-2)

- [ ] Criar modelo genérico de auditoria em `shared/audit/`
- [ ] Implementar middleware de captura de contexto
- [ ] Criar tabelas `*_audit_logs` em cada banco
- [ ] Integrar Loki com stdout estruturado

### Fase 2 — Clinical Service (Semana 3-4)

- [ ] Implementar decorador `@audit_operation` em medical_records
- [ ] Implementar decorador em appointments
- [ ] Implementar decorador em prescriptions
- [ ] Testar integração com Loki
- [ ] Validar retenção de 7 anos em PostgreSQL

### Fase 3 — IAM Service (Semana 5)

- [ ] Implementar auditoria em users (CREATE, UPDATE, DELETE)
- [ ] Implementar auditoria de LOGIN/LOGOUT/PASSWORD_CHANGE
- [ ] Integrar com Redis para rastreamento de sessão

### Fase 4 — Patient Service (Semana 6)

- [ ] Implementar auditoria de pacientes
- [ ] Implementar rastreamento de LGPD (anonymization)
- [ ] Testes de conformidade

### Fase 5 — Reporting & AI Services (Semana 7)

- [ ] Implementar auditoria de jobs
- [ ] Testes de performance

### Fase 6 — Dashboards & Compliance (Semana 8)

- [ ] Criar dashboards em Grafana
- [ ] Implementar relatórios de conformidade
- [ ] Testes de segurança e penetração

---

## 7. Formato de Resposta do Endpoint de History

```http
GET /api/v1/records/{recordId}/history HTTP/1.1
Authorization: Bearer <JWT>

HTTP/1.1 200 OK
Content-Type: application/json

{
  "data": [
    {
      "id": "hist-001",
      "record_id": "med-001",
      "operation": "CREATED",
      "changed_by": "usr-doc-001",
      "changed_by_name": "Dr. Silva",
      "timestamp": "2026-05-11T09:30:00Z",
      "snapshot": {
        "chief_complaint": "Dor de cabeça",
        "diagnosis": "Enxaqueca"
      }
    },
    {
      "id": "hist-002",
      "record_id": "med-001",
      "operation": "UPDATED",
      "changed_by": "usr-doc-002",
      "changed_by_name": "Dr. Santos",
      "timestamp": "2026-05-11T10:15:00Z",
      "snapshot": {
        "treatment_plan": "Repouso e analgésico"
      }
    }
  ],
  "meta": {
    "total": 2,
    "page": 1
  }
}
```

---

## 8. Conformidade e Segurança

### 8.1 LGPD (Lei Geral de Proteção de Dados)

- Logs contêm identificadores de usuário e podem conter dados sensíveis.
- Acesso restrito a usuários ADMIN e auditores.
- Direito ao esquecimento: anonimizar logs de usuários deletados (mascarar IDs).
- Retenção máxima de 7 anos, com destruição controlada.

### 8.2 Criptografia em Trânsito e em Repouso

- TLS 1.3 para transmissão de logs.
- Criptografia de banco (pgcrypto para PostgreSQL).
- Backup encriptado de logs de auditoria.

### 8.3 Controle de Acesso

- Apenas ADMIN ou auditores autorizados acessam históricos.
- Logs de quem acessou os logs de auditoria (meta-auditoria).

---

## 9. Métricas de Sucesso

- 100% das operações críticas auditadas.
- Latência de auditoria < 5ms por operação.
- Retenção de logs conforme política (7 anos).
- Alertas de anomalias configurados e testados.
- Conformidade validada por audit externo.

---

## 10. Próximas Etapas

1. **Aprovação do design.**
2. **Implementação incremental por serviço.**
3. **Testes de penetração e conformidade.**
4. **Documentação de operação e manutenção.**
5. **Treinamento de equipe.**

---

**Última atualização:** 11 de maio de 2026  
**Versão:** 1.0  
**Escopo:** Planejamento de auditoria para operações críticas de banco de dados
> **Status atual (05/12/2026):** este documento é um planejamento de logs. Loki não está ativo no `backend-java/docker-compose.yml`; a observabilidade implementada atualmente usa Prometheus, Grafana, Jaeger e OTEL Collector.
