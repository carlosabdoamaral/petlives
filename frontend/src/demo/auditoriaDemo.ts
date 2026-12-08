/** Trilha de auditoria da demonstração: o que o usuário faz na apresentação aparece na tela "Auditoria". */
import type { Banco, UsuarioRec } from './banco'
import { autorRef } from './refs'
import { iso } from './util'

export function auditar(
  b: Banco,
  usuario: UsuarioRec | null,
  acao: string,
  entidade: string | null,
  entidadeId: string | null,
  addressId: string | null,
  mudancas: Record<string, unknown> | null = null,
  quando: Date = new Date(),
): void {
  b.audit.unshift({
    id: b.proximoAudit++,
    occurredAt: iso(quando),
    actor: usuario ? autorRef(b, usuario.id) : null,
    sourceDevice: usuario?.profile === 'TUTOR' ? 'TUTOR_PORTAL' : 'WEB_PORTAL',
    correlationId: null,
    action: acao,
    entity: entidade,
    entityId: entidadeId,
    addressId,
    changes: mudancas,
    metadata: null,
  })
  if (b.audit.length > 600) b.audit.length = 600
}
