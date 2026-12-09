# Segurança

## Proteção das APIs

- Frontend usa o Gateway como ponto único de entrada.
- Rotas protegidas exigem JWT.
- Papéis são validados pelo Gateway e pelos serviços.
- Tokens revogados são registrados no Redis.
- Senhas são armazenadas com hashes BCrypt.
- CORS é configurado no Gateway.
- Operações sensíveis dependem de RBAC.

## Secrets

Não reutilize valores padrão em ambientes compartilhados ou de produção.

Variáveis sensíveis:

- `JWT_SECRET_KEY`
- `DB_IAM_PASSWORD`
- `DB_CLINICAL_PASSWORD`
- `DB_REPORTING_PASSWORD`
- `DB_AI_PASSWORD`
- `RABBITMQ_PASSWORD`
- `MINIO_ROOT_USER`
- `MINIO_ROOT_PASSWORD`
- `LLM_API_KEY`
- `GOOGLE_CLIENT_ID`
- `GOOGLE_CLIENT_SECRET`

## Recomendações de produção

- Utilizar HTTPS.
- Gerar secrets fortes e exclusivos.
- Não publicar bancos na rede externa.
- Restringir consoles administrativos.
- Rotacionar secrets.
- Executar backups testados.
- Atualizar dependências.
- Revisar políticas de acesso ao MinIO.
- Usar SMTP externo no lugar do Mailpit.
- Limitar recursos dos contêineres.

## Riscos conhecidos

- O Compose usa credenciais padrão adequadas apenas ao desenvolvimento.
- A recuperação de senha depende da integração de e-mail disponível no ambiente.
- Algumas rotas não estão expostas pelo Gateway.
- Há prefixos cuja implementação antiga pode colidir com o Reporting atual.
- Documentação externa pode mencionar Caddy e DuckDNS fora do Compose local.
