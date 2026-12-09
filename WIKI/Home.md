# Promptuário Corporativo

O Promptuário Corporativo é uma plataforma distribuída de prontuário eletrônico para gerenciamento de pacientes, consultas, prontuários, prescrições, documentos clínicos, relatórios e auditoria.

## Objetivos

- Centralizar o histórico clínico dos pacientes.
- Apoiar pacientes, atendentes, médicos e administradores.
- Organizar agenda, consultas e escalas médicas.
- Gerar prescrições e atestados em PDF.
- Disponibilizar análise clínica assistida por LLM.
- Consolidar relatórios e auditoria.
- Fornecer observabilidade, backup e rastreabilidade.

## Arquitetura resumida

```mermaid
flowchart LR
    U[Usuário] --> F[Frontend React]
    F --> G[API Gateway]
    G --> IAM[IAM Service]
    G --> PC[Patient-Clinical Service]
    G --> AI[AI Service]
    G --> RP[Reporting Service]

    IAM --> PGI[(PostgreSQL iam_db)]
    PC --> PGC[(PostgreSQL patient_clinical_db)]
    AI --> MG[(MongoDB ai_db)]
    RP --> PGR[(PostgreSQL reporting_db)]

    IAM --> R[(Redis)]
    PC --> M[RabbitMQ]
    AI --> M
    RP --> M
    PC --> S[(MinIO/S3)]
```

A implementação principal está em `backend-java/`. O diretório `backend/` representa a implementação Python histórica e não é a referência principal de implantação.

## Índice

- [Visão Geral](Visao-Geral.md)
- [Arquitetura](Arquitetura.md)
- [Serviços e Tecnologias](Servicos-e-Tecnologias.md)
- [Estrutura do Repositório](Estrutura-do-Repositorio.md)
- [Infraestrutura](Infraestrutura.md)
- [API e Integrações](API-e-Integracoes.md)
- [Fluxos Funcionais](Fluxos-Funcionais.md)
- [Observabilidade](Observabilidade.md)
- [Segurança](Seguranca.md)
- [Instalação e Execução](Instalacao-e-Execucao.md)
- [Testes e Qualidade](Testes-e-Qualidade.md)
- [CI/CD e Implantação](CICD-e-Implantacao.md)
- [Backup e Recuperação](Backup-e-Recuperacao.md)
- [Troubleshooting](Troubleshooting.md)
- [Glossário e Referências](Glossario-e-Referencias.md)
