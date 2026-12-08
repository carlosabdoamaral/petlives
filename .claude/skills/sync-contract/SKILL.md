---
name: sync-contract
description: Contrato de sincronização offline/online (push idempotente, pull por cursor, conflitos por campo, tombstones). Usar ao implementar o módulo sync do backend ou o futuro app Flutter.
version: 1.0.0
---
# Sincronização

- IDs UUID v7 gerados no cliente. `server_seq` BIGSERIAL global atualizado a cada escrita; cursor do pull é o `server_seq`, nunca o relógio do aparelho.
- Push: lote de operações `{idempotencyKey, entity, op: UPSERT|DELETE, id, baseVersion, fieldVersions, payload, eventAt, deviceId}`. Chave já processada → devolve o mesmo resultado sem novo efeito (tabela `sync_operation`).
- Resposta por operação: APPLIED, DUPLICATE, CONFLICT, REJECTED (com problema RFC 7807).
- Registros clínicos: append-only, nunca conflitam; correção concorrente da mesma versão → ambas aceitas e marcadas `divergent_correction`.
- Cadastros (animal, tutor, endereço): LWW por campo. Cada campo tem versão; se a versão do servidor naquele campo mudou desde a `baseVersion` do cliente, grava `sync_conflict` com os dois valores e mantém o valor do servidor.
- Exclusão: tombstone (`deleted_at`) propagado no pull; edição de registro excluído vira conflito.
- Pull: `GET /api/mobile/v1/sync/pull?cursor=n&limit=500` devolve mudanças (inclusive tombstones) dentro do escopo do usuário e `nextCursor`.
- Catálogos: só servidor → cliente, `GET /api/mobile/v1/catalogs?version=v`.
