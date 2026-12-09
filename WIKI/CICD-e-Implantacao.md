# CI/CD e Implantação

## Backend CI

`backend-ci.yml` executa:

- Ruff no AI Service.
- Pytest no AI Service.
- Maven test nos módulos Java.
- Java 21.
- Python 3.12.

É acionado por alterações em `backend-java/`.

## Docker Build

`docker-build.yml` constrói as imagens Docker e pode publicá-las no GitHub Container Registry.

## Deploy

`deploy.yml` pode:

- Conectar ao servidor por SSH.
- Atualizar o repositório.
- Executar Docker Compose.
- Reiniciar a aplicação.

## Boas práticas

- Não versionar secrets.
- Configurar secrets no GitHub e no servidor.
- Usar a versão do Compose em `backend-java/`.
- Validar a aplicação em ambiente de staging quando disponível.
- Confirmar health checks após o deploy.
- Usar tags de imagem imutáveis em produção.
