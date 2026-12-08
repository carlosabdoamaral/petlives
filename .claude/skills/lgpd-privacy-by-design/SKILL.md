---
name: lgpd-privacy-by-design
description: Regras de privacidade e LGPD do PetLives. Usar ao tratar dados de tutor ou usuário, logs, exportações, relatórios e IA.
version: 1.0.0
---
# LGPD

- Dados pessoais: tutor (nome, telefone, e-mail), usuários (nome, e-mail), localização de propriedade quando de pessoa física.
- Tutor em tabela própria (`tutor`) com acesso restrito; animal referencia `tutor_id`.
- Observador: DTOs sem nenhum campo de tutor (não basta esconder na tela).
- Logs: nunca nome, telefone, e-mail, token ou senha. Usuário aparece como id pseudonimizado.
- Exportação para dados (RF-B09) e IA: identificadores de tutor e usuário só como HMAC-SHA256 com salt vindo de variável de ambiente; endereço sem CEP e coordenadas generalizadas (2 casas decimais); nenhum campo de contato.
- Direitos do titular (RF-B12): exportar dados do tutor (JSON) e excluir dados pessoais (anonimiza o registro do tutor, mantém dados clínicos dos animais).
- Segredos: `.env` (ignorado) + `.env.example`; nunca em código, commit ou log.
