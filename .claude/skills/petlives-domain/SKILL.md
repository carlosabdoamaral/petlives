---
name: petlives-domain
description: Modelo organizacional do PetLives (empresa, endereço, animal), perfis, vínculos e escopo de dados. Usar ao escrever qualquer consulta, rota ou tela que leia ou grave dados de animais, tutores ou registros clínicos.
version: 1.0.0
---
# Domínio PetLives

Hierarquia: Empresa → Endereço → Animal → Atendimento → Aferição. O animal se vincula ao ENDEREÇO, nunca direto à empresa.

## Perfis (um por usuário)
| Perfil | Empresas | Endereços | Pode |
|---|---|---|---|
| ADMIN | global | global | tudo, menos registrar dado clínico (preserva autoria veterinária) |
| VET | 1..n | 1..n | registrar atendimentos, aferições, vacinas, reprodução, plano alimentar; corrigir registros de outro vet; exportar só o que ele registrou |
| OBSERVER | exatamente 1 | 1..n | só leitura clínica, SEM dados pessoais do tutor |
| TUTOR | exatamente 1 | 1..n | cadastrar animal (sem dado clínico), ver só os próprios animais, marcar execução do plano alimentar, exportar os próprios |

## Escopo efetivo
`escopo = empresas_do_vinculo ∩ enderecos_do_vinculo`. Aplicado no backend em toda consulta (filtro SQL por `address_id IN (:enderecosPermitidos)`), toda escrita (validar endereço de destino) e todo pull de sync. Tutor ainda filtra por `animal.tutor_id`. Admin ignora o filtro.
Violação de escopo responde 404 (não revela existência), nunca 403 com detalhe.

## Regras
- Correção de registro clínico: outro veterinário ou admin; gera nova versão com motivo.
- Registro do tutor (cadastro) pode ser validado por veterinário (`validated_by`).
- Relatório do tutor: só o grupo de animais sob sua tutela.
- Estado reprodutivo é derivado de eventos, nunca editado.
