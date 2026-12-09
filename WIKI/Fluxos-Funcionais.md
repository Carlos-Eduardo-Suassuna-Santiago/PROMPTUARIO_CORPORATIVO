# Fluxos Funcionais

## Login e autorização

```mermaid
sequenceDiagram
    participant U as Usuário
    participant F as Frontend
    participant G as Gateway
    participant I as IAM
    participant R as Redis

    U->>F: Informar credenciais
    F->>G: POST /api/v1/auth/login
    G->>I: Encaminhar login
    I->>I: Validar senha e 2FA
    I->>R: Consultar/revogar estado do token
    I-->>G: Access e refresh token
    G-->>F: Resposta autenticada
```

## Cadastro de paciente

1. O atendente ou paciente envia os dados.
2. O IAM ou Patient-Clinical valida o contrato.
3. O paciente é persistido no banco clínico.
4. A identidade do usuário é vinculada quando aplicável.
5. Dados complementares podem ser registrados separadamente.

## Agendamento

1. O frontend consulta especialidades e horários.
2. O Patient-Clinical valida paciente e profissional.
3. A consulta é persistida.
4. Eventos podem atualizar métricas e relatórios.

## Prontuário SOAP

1. O médico seleciona uma consulta.
2. Os dados subjetivos e objetivos são registrados.
3. O diagnóstico e o plano são persistidos.
4. Prescrições, exames ou atestados podem ser associados.

## Prescrição em PDF

1. O prontuário cria uma prescrição.
2. Um evento `prescription.pdf.generation` é publicado no RabbitMQ.
3. O listener interno Spring AMQP recebe a mensagem.
4. O PDF é renderizado.
5. O arquivo é enviado ao MinIO.
6. Os metadados da prescrição são atualizados.

Não existe worker Docker separado para essa função.

## Atestado

O atestado é associado ao prontuário e pode ser convertido em PDF e armazenado no MinIO.

## Análise de IA

1. O frontend envia a solicitação ao AI Service.
2. Um job é criado.
3. O provedor de LLM processa os dados.
4. O resultado é persistido no MongoDB.
5. O estado pode ser consultado pelo `job_id`.

## Relatório

1. O Reporting recebe a solicitação.
2. Dados são consolidados.
3. O arquivo é gerado.
4. O arquivo é armazenado no MinIO.
5. A operação fornece referência de download.

## Auditoria

Ações relevantes são registradas com usuário, recurso, ação, IP e timestamp conforme disponível em cada serviço.
