# Casos de teste — Sistema Promptuário

## 1. Objetivo

Este documento transforma os testes existentes no repositório em casos de teste funcionais e técnicos. A coluna **Status** indica a situação atual:

- **Automatizado**: existe teste implementado no repositório.
- **Contrato/API**: coberto por teste de contrato ou coleção Newman.
- **E2E**: coberto por Playwright em fluxo navegador → API.
- **A complementar**: previsto no plano, mas depende de fixture, credenciais, ambiente ou teste ainda não implementado.

Os casos devem ser executados em ambiente descartável, usando dados fictícios e credenciais de teste.

## 2. Dados e condições gerais

- Gateway disponível em `http://localhost:8000`.
- PostgreSQL, RabbitMQ, Redis e MinIO disponíveis quando o caso exigir integração.
- Usuários de teste com as roles `ADMIN`, `DOCTOR`, `ATTENDANT` e `PATIENT`.
- Paciente, consulta, prontuário, prescrição e documento de teste previamente identificados.
- Para testes Java de integração, Docker e Testcontainers habilitados.
- Para Newman, informar explicitamente a senha descartável do administrador.

## 3. Casos de teste

### 3.1 Autenticação, sessão e autorização

| ID | Cenário / passos principais | Resultado esperado | Status / evidência |
|---|---|---|---|
| CT-001 | Enviar login com e-mail e senha válidos. | Retorna `200`, access token e refresh token válidos; claims contêm usuário, role e sessão. | Automatizado — `AuthIntegrationTest`, `JwtTokenProviderTest` |
| CT-002 | Enviar login com senha inválida, usuário inexistente ou payload inválido. | Requisição rejeitada com `400`, `401` ou `422`, sem autenticar o usuário. | Contrato/API — Newman; `DtoContractTest` |
| CT-003 | Tentar login com usuário desativado. | Login rejeitado e nenhum token emitido. | Automatizado — `AuthIntegrationTest` |
| CT-004 | Acessar rota protegida sem token. | Retorna `401`/`403`; serviço downstream não deve ser chamado. | Automatizado — `GatewayRoutingIntegrationTest`, `BackupApiContractTest` |
| CT-005 | Acessar rota com token malformado, assinatura alterada ou algoritmo não permitido. | Retorna `401` e não cria contexto autenticado. | Automatizado — `JwtTokenProviderTest`, `JwtAuthenticationFilterTest`; algoritmo não permitido a complementar |
| CT-006 | Usar token de refresh no lugar de access token ou usar token revogado. | Requisição protegida rejeitada. | Automatizado — `JwtAuthenticationFilterTest`, `TokenBlacklistServiceTest` |
| CT-007 | Fazer refresh com token válido. | Novo access token é emitido e o refresh anterior é revogado/rotacionado. | Automatizado — `AuthServiceTest`, `AuthIntegrationTest` |
| CT-008 | Fazer logout e reutilizar o access token ou refresh token encerrado. | Sessão é encerrada; token fica inválido e não pode acessar rota protegida. | Automatizado — `AuthIntegrationTest` |
| CT-009 | Repetir login com segundo fator habilitado: código correto, incorreto e ausente. | Código correto permite login; código incorreto retorna `403`; contrato sem TOTP permanece compatível. | Automatizado — `AuthTwoFactorContractTest`, `TwoFactorServiceTest` |
| CT-010 | Tentar acessar recurso com role insuficiente e com role permitida. | Role permitida recebe sucesso; role insuficiente recebe `403`. | Automatizado — `BackupApiContractTest`, `AuditControllerTest`, `PatientClinicalIntegrationTest` |
| CT-011 | Alterar o campo `role` no payload de atualização de usuário. | Role efetiva não é elevada por mass assignment. | A complementar — previsto em `PLANO_DE_TESTES.md` |

### 3.2 Gateway, roteamento e resiliência

| ID | Cenário / passos principais | Resultado esperado | Status / evidência |
|---|---|---|---|
| CT-012 | Consultar `/healthz` e `/healthz/services`. | Gateway retorna seu status e o estado agregado dos serviços, incluindo aliases compatíveis. | Automatizado — `GatewayRoutingIntegrationTest`, `AggregatedHealthHandlerTest`; Newman |
| CT-013 | Acessar rotas públicas de login e slots públicos. | Requisição é encaminhada sem exigir autorização indevida. | Automatizado/Contrato — `GatewayRoutingIntegrationTest`; Newman |
| CT-014 | Acessar rotas de pacientes, consultas e dashboard com JWT válido. | Gateway valida claims e encaminha identidade/role ao serviço correto. | Automatizado — `GatewayRoutingIntegrationTest`, `GatewayRoutesConfigTest` |
| CT-015 | Exceder o limite de requisições como anônimo ou cliente autenticado. | Retorna `429`, informa `Retry-After` e usa o bucket correspondente à identidade. | Automatizado — `GatewaySecurityAndResilienceTest`, `RateLimiterConfigTest` |
| CT-016 | Enviar requisição com token na blacklist. | Retorna `401` sem chamar o serviço downstream; headers forjados não substituem claims assinadas. | Automatizado — `JwtBlacklistGlobalFilterTest` |
| CT-017 | Simular erro/timeout do serviço downstream. | Circuit breaker/fallback retorna `503` ou `502` conforme o tipo de falha, com resposta segura. | Automatizado — `GatewaySecurityAndResilienceTest`, `ServiceFallbackControllerTest` |
| CT-018 | Enviar `X-Correlation-ID` e `X-Forwarded-For`. | Correlation/trace headers são gerados ou preservados corretamente; endereço original é mantido. | Automatizado — `RequestTracingGlobalFilterTest` |

### 3.3 Pacientes, consultas e prontuário clínico

| ID | Cenário / passos principais | Resultado esperado | Status / evidência |
|---|---|---|---|
| CT-019 | Criar paciente com dados válidos e consultar seu perfil. | Paciente é persistido e retornado com contrato esperado. | Automatizado — `PatientClinicalIntegrationTest`; Newman |
| CT-020 | Criar paciente com CPF já cadastrado. | Operação é rejeitada por duplicidade; nenhum segundo cadastro é criado. | Automatizado — `PatientClinicalIntegrationTest` |
| CT-021 | Criar consulta para paciente inexistente. | Operação é rejeitada com erro de validação/regra de negócio. | Automatizado — `PatientClinicalIntegrationTest` |
| CT-022 | Criar duas consultas no mesmo horário incompatível. | Conflito de agenda é rejeitado. | Automatizado — `PatientClinicalIntegrationTest` |
| CT-023 | Consultar listagens de pacientes, consultas, prontuários e histórico com paginação/filtros. | Resposta contém `items` e paginação coerentes, sem dados fora do escopo. | Contrato/API — Newman; `PatientClinicalIntegrationTest` |
| CT-024 | Executar fluxo clínico completo: consulta, prontuário SOAP, prescrição, eventos e PDF. | Dados são persistidos; status da consulta é atualizado; eventos são publicados; PDF é gerado de forma assíncrona. | Automatizado — `PatientClinicalIntegrationTest`, `PrescriptionPdfWorkerTest` |
| CT-025 | Solicitar documento vazio, MIME não permitido ou arquivo acima do limite. | Upload é rejeitado antes de acessar paciente ou storage. | Automatizado — `PatientDocumentServiceTest` |
| CT-026 | Enviar PDF válido e provocar falha na persistência. | Metadados são sanitizados e, em falha de banco, objeto enviado ao storage é removido. | Automatizado — `PatientDocumentServiceTest` |
| CT-027 | Consultar dashboard vazio, dashboard com dados e dashboard por role. | Resumo, período comparativo e permissões são apresentados corretamente. | Automatizado — `DashboardServiceTest`, `PatientClinicalIntegrationTest`, frontend `DashboardPage.test.tsx` |

### 3.4 IA e eventos assíncronos

| ID | Cenário / passos principais | Resultado esperado | Status / evidência |
|---|---|---|---|
| CT-028 | Validar resposta de análise de interação medicamentosa com schema válido. | Schema é aceito e campos de risco, interações e recomendações são preservados. | Automatizado — `test_ai_schemas.py` |
| CT-029 | Enviar risco inválido ou schema de IA desconhecido. | Validação falha com erro explícito; resposta não é persistida como válida. | Automatizado — `test_ai_schemas.py` |
| CT-030 | Solicitar análise de IA pela tela `/ai` usando paciente/prontuário existentes. | Job é criado e exibido com status `PENDING`, `RUNNING`, `COMPLETED` ou `FAILED`; histórico pode ser carregado. | E2E — `frontend/e2e/ai-analysis.spec.ts` |
| CT-031 | Publicar evento clínico e consumi-lo com contrato Java/Python. | JSON mantém `event_id`, `correlation_id` e identificadores clínicos; aliases legados continuam aceitos. | Automatizado — `ClinicalEventContractTest`, `test_security_and_events.py` |
| CT-032 | Processar evento duplicado, falha transitória e payload inválido. | Evento é idempotente; falhas transitórias são reprocessadas; payload inválido vai para tratamento/DLQ sem duplicar dados. | Parcial — `RabbitMQConfigTest`, `PatientClinicalIntegrationTest`; cobertura ampliada a complementar |

### 3.5 Relatórios, auditoria e exportações

| ID | Cenário / passos principais | Resultado esperado | Status / evidência |
|---|---|---|---|
| CT-033 | Solicitar relatório com tipo/formato suportado. | Job é criado com status pendente e contrato de resposta válido. | Automatizado — `ReportServiceTest`; Newman |
| CT-034 | Solicitar relatório com tipo/formato não suportado. | Requisição é rejeitada antes do acesso ao banco. | Automatizado — `ReportServiceTest` |
| CT-035 | Enviar parâmetros aninhados ou acima do limite no relatório Python. | Schema rejeita o payload para evitar consulta insegura ou excessiva. | Automatizado — `test_reporting_schemas_and_xlsx.py` |
| CT-036 | Gerar XLSX simples, com múltiplas abas e aba sem dados. | Arquivo é legível; títulos/colunas são preservados; aba vazia informa que não há dados. | Automatizado — `test_reporting_schemas_and_xlsx.py` |
| CT-037 | Consultar auditoria como administrador, usuário não administrador e anônimo. | Administrador acessa; demais recebem `403`/`401`; identidade do gateway é exigida. | Automatizado — `AuditControllerTest`; Newman |
| CT-038 | Abrir as abas de resumo, atividades suspeitas e logs detalhados no frontend. | Cada aba carrega sem `404`, sessão pode ser filtrada e a consulta de resumo ocorre uma única vez. | E2E — `frontend/e2e/audit.spec.ts` |
| CT-039 | Registrar uma ação autenticada e uma falha de autenticação. | Auditoria contém usuário/role, IP, timestamp, operação, recurso e correlação; dados sensíveis são mascarados. | Parcial — `AuditServiceTest`; mascaramento completo a complementar |

### 3.6 Backup, restauração e continuidade

| ID | Cenário / passos principais | Resultado esperado | Status / evidência |
|---|---|---|---|
| CT-040 | Executar backup e restaurar artefato íntegro. | Artefato é cifrado, digest é calculado e o conteúdo original é recuperado. | Automatizado — `StreamingDumpPipelineTest`, `StreamingRestorePipelineTest` |
| CT-041 | Alterar artefato, invalidar tag GCM ou informar artefato inexistente. | Restauração é bloqueada sem abrir conexão ou executar comando. | Automatizado — `StreamingRestorePipelineTest` |
| CT-042 | Fazer restauração com alvo PostgreSQL/MongoDB conhecido e alvo desconhecido. | Restaurador correto é acionado; alvo desconhecido gera falha auditada sem execução. | Automatizado — `RestoreOrchestratorServiceTest`, `RestoreOperationControllerTest` |
| CT-043 | Simular comando de restauração com erro, timeout ou credencial sensível. | Falha é registrada sem expor senha; timeout encerra o processo e remove staging quando aplicável. | Automatizado — `StreamingRestorePipelineTest` |
| CT-044 | Executar drill com artefato dentro e fora da janela de RPO. | Drill válido atesta RTO/RPO; artefato fora da janela fica não conforme e resultado é persistido. | Automatizado — `DrillVerificationServiceTest` |
| CT-045 | Consultar status de backup sem arquivo de status e iniciar backup manual. | Retorna `404` quando não existe status; execução aceita é assíncrona; indisponibilidade retorna `503`. | Automatizado — `BackupOperationControllerTest`, `BackupApiContractTest` |

### 3.7 Frontend e contratos de interface

| ID | Cenário / passos principais | Resultado esperado | Status / evidência |
|---|---|---|---|
| CT-046 | Renderizar login, sidebar e página de saúde do paciente. | Componentes renderizam sem erro e exibem os dados esperados. | Automatizado — testes Vitest/Testing Library correspondentes |
| CT-047 | Fazer login, recarregar a página e sair. | Token/sessão são restaurados com segurança; logout limpa o estado local. | Automatizado/E2E — `auth.store.test.ts`, `audit.spec.ts` |
| CT-048 | Exercitar serviços frontend de autenticação, pacientes, consultas, IA e auditoria. | Métodos usam caminhos canônicos, filtros e payloads esperados. | Automatizado — `frontend/src/api/__tests__/services.test.ts` |
| CT-049 | Tratar loading, lista vazia, erro de API e resposta paginada. | Usuário vê o estado correspondente sem falso sucesso ou dados antigos indevidos. | Automatizado — `DashboardPage.test.tsx`, utilitários; ampliar nos módulos ainda sem teste |

### 3.8 Segurança e qualidade ainda a complementar

| ID | Cenário / passos principais | Resultado esperado | Status |
|---|---|---|---|
| CT-050 | Tentar SQL/NoSQL injection em filtros, ordenação e parâmetros de relatório. | Entrada é rejeitada/sanitizada e nenhuma consulta arbitrária é executada. | A complementar |
| CT-051 | Enviar XSS refletido/armazenado em nomes, observações, prontuários e resultado de IA. | Conteúdo é escapado; nenhum script é executado no frontend. | A complementar |
| CT-052 | Testar path traversal e nomes maliciosos em documentos/storage. | Caminhos são normalizados e acesso fora do diretório/bucket permitido é bloqueado. | A complementar |
| CT-053 | Validar CORS, preflight, headers de segurança e HTTPS fora do ambiente local. | Somente origens configuradas são aceitas; headers e transporte atendem à política. | A complementar |
| CT-054 | Fazer brute force/rate limit em login, refresh e IA. | Tentativas são limitadas, auditadas e não revelam se o usuário existe. | Parcial — rate limit do gateway automatizado; login/IA a complementar |
| CT-055 | Executar `npm audit`, `pip-audit`, `bandit` e Dependency-Check. | Vulnerabilidades altas/críticas bloqueiam o pipeline ou possuem exceção documentada. | Processo definido — `README-SECURITY.md` |

## 4. Rastreabilidade e execução

Os casos estão relacionados às seguintes fontes:

- Testes Python: `tests/python/`.
- Testes Java: `backend-java/**/src/test/`.
- Testes frontend: `frontend/src/**/__tests__/`.
- Testes E2E: `frontend/e2e/`.
- Contratos API: `tests/newman/promptuario.postman_collection.json`.
- Orientações de execução: [`GUIA_GERAL_EXECUCAO_TESTES.md`](GUIA_GERAL_EXECUCAO_TESTES.md) e [`PLANO_DE_TESTES.md`](PLANO_DE_TESTES.md).

Execução recomendada:

```powershell
.\tests\run-tests.ps1 -Suite python -Coverage
.\tests\run-tests.ps1 -Suite java -Mode unit
.\tests\run-tests.ps1 -Suite frontend -Mode verify
.\tests\run-tests.ps1 -Suite smoke
.\tests\newman\run-newman.ps1 -Password "<senha-descartável>"
```

Os casos marcados como **A complementar** não devem ser reportados como aprovados apenas porque a suíte existente passou; eles precisam de implementação, fixture específica ou evidência de execução própria.
