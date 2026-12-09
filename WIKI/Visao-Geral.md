# Visão Geral

## Contexto

O Promptuário Corporativo é uma plataforma de prontuário eletrônico distribuído baseada em microsserviços. O backend atual é híbrido: Java 21/Spring Boot para a maior parte dos serviços e Python 3.12/FastAPI para o serviço de IA.

## Públicos

| Perfil | Principais responsabilidades |
|---|---|
| Paciente | Consultar dados pessoais e informações relacionadas às consultas |
| Atendente | Apoiar cadastro, agenda e atendimento |
| Médico | Consultar pacientes, criar prontuários, prescrições e atestados |
| Administrador | Gerenciar usuários, permissões, relatórios e auditoria |
| Operador/DevOps | Monitorar, implantar e recuperar o ambiente |

Os papéis implementados são `ADMIN`, `DOCTOR`, `ATTENDANT` e `PATIENT`.

## Funcionalidades principais

- Autenticação por senha, OAuth Google e 2FA.
- Gerenciamento de usuários e papéis.
- Cadastro de pacientes e dados clínicos complementares.
- Alergias, vacinas e medicamentos contínuos.
- Agendamento, confirmação e cancelamento de consultas.
- Escalas médicas e horários disponíveis.
- Prontuários, prescrições, exames e atestados.
- Upload de documentos.
- Análise assistida por LLM.
- Relatórios, exportações e auditoria.
- Backup e restauração.

## Implementação atual

- `backend-java/` é a implementação principal usada por CI e implantação.
- `patient-clinical-service` unifica os antigos serviços separados de paciente e clínica.
- `backend/` contém a implementação histórica em Python/FastAPI.
- `frontend/` é a interface React/TypeScript atual.
