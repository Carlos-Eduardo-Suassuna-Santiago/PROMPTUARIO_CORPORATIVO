# Backup e Recuperação

## Componentes protegidos

- PostgreSQL IAM.
- PostgreSQL Patient-Clinical.
- PostgreSQL Reporting.
- MongoDB AI.
- Documentos no MinIO.
- Prescrições e atestados.
- Relatórios exportados.

Volumes adicionais podem exigir políticas específicas conforme o ambiente.

## Backup Service

O Backup Service roda na porta `8006`.

Sua API não está roteada pelo Gateway atual. Use a porta direta ou uma camada operacional externa.

## Procedimento recomendado

1. Confirmar que os serviços estão operacionais.
2. Identificar origem e destino.
3. Executar o backup.
4. Confirmar a criação dos artefatos no MinIO.
5. Registrar data, responsável e validade.
6. Testar o restore em ambiente isolado.
7. Validar integridade dos dados.
8. Validar login e dependências dos serviços.

## Política operacional

- Testar restauração periodicamente.
- Manter cópia externa ao host principal.
- Definir retenção.
- Criptografar backups sensíveis.
- Registrar falhas e conclusões.
- Não remover volumes Docker sem confirmação.

Referência: `DOCUMENTATION/DOCS/OPERACIONAL_BACKUP_RESTORE.md`.
