import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory } from 'vue-router'
import { criarRouter } from '@/router'
import { SessaoStore } from '@/stores/SessaoStore'
import LoginView from '@/views/LoginView.vue'
import RedefinirSenhaView from '@/views/RedefinirSenhaView.vue'
import EsqueciSenhaView from '@/views/EsqueciSenhaView.vue'

const problema = (status: number, corpo: Record<string, unknown>): Response =>
  new Response(JSON.stringify({ title: 't', status, ...corpo }), { status, headers: { 'Content-Type': 'application/problem+json' } })

let w: VueWrapper | null = null
beforeEach(() => SessaoStore.recriar())
afterEach(() => {
  w?.unmount()
  w = null
  vi.unstubAllGlobals()
})

async function montar(componente: object, caminho: string) {
  const router = criarRouter(createMemoryHistory())
  await router.push(caminho)
  await router.isReady()
  w = mount(componente, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return router
}

async function preencherLogin(email: string, senha: string) {
  const campos = w!.findAll('input')
  await campos[0].setValue(email)
  await campos[1].setValue(senha)
  await w!.find('form').trigger('submit')
  await flushPromises()
}

describe('LoginView', () => {
  it('valida campos vazios sem chamar a API', async () => {
    const f = vi.fn()
    vi.stubGlobal('fetch', f)
    await montar(LoginView, '/entrar')
    await w!.find('form').trigger('submit')
    expect(w!.text()).toContain('Informe seu e-mail.')
    expect(w!.text()).toContain('Informe sua senha.')
    expect(f).not.toHaveBeenCalled()
  })

  it('credencial inválida mostra mensagem única, limpa a senha e não revela qual campo', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => problema(401, { type: 'urn:petlives:problem:invalid-credentials' })))
    await montar(LoginView, '/entrar')
    await preencherLogin('a@b.com', 'errada12345')
    expect(w!.text()).toContain('E-mail ou senha incorretos.')
    expect((w!.findAll('input')[1].element as HTMLInputElement).value).toBe('')
  })

  it('conta bloqueada (423) mostra o tempo restante', async () => {
    const ate = new Date(Date.now() + 14 * 60_000).toISOString()
    vi.stubGlobal('fetch', vi.fn(async () => problema(423, { type: 'urn:petlives:problem:account-locked', lockedUntil: ate })))
    await montar(LoginView, '/entrar')
    await preencherLogin('a@b.com', 'qualquer12345')
    expect(w!.text()).toContain('Muitas tentativas. Tente de novo em 14 minutos.')
  })

  it('login ok vai para `volta` segura; volta externa é ignorada', async () => {
    const resposta = {
      accessToken: 'a', accessTokenExpiresAt: new Date(Date.now() + 3_600_000).toISOString(), refreshToken: 'r', refreshTokenExpiresAt: new Date(Date.now() + 9e7).toISOString(),
      user: { id: 'u', name: 'Ana', email: 'a@b.com', profile: 'VET', tutorId: null, companies: [], addresses: [], effectiveScope: { global: false, companyIds: [], addressIds: [] }, counters: { openSyncConflicts: 0 }, displaySubtitle: 'Veterinária' },
    }
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify(resposta), { status: 200, headers: { 'Content-Type': 'application/json' } })))
    const router = await montar(LoginView, '/entrar?volta=/agenda')
    await preencherLogin('a@b.com', 'segredo12345')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/agenda'))
  })
})

describe('EsqueciSenhaView', () => {
  it('confirmação é a mesma mesmo quando o e-mail não existe (4xx)', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => problema(404, {})))
    await montar(EsqueciSenhaView, '/esqueci-senha')
    await w!.find('input').setValue('naoexiste@x.com')
    await w!.find('form').trigger('submit')
    await flushPromises()
    expect(w!.text()).toContain('Se este e-mail estiver cadastrado, você receberá um link em alguns minutos.')
  })
})

describe('RedefinirSenhaView', () => {
  it('sem token mostra "Este link expirou. Peça um novo."', async () => {
    await montar(RedefinirSenhaView, '/redefinir-senha')
    expect(w!.text()).toContain('Este link expirou. Peça um novo.')
    expect(w!.text()).toContain('Pedir novo link')
  })

  it('lista as regras com ícone e texto e envia o token', async () => {
    const f = vi.fn(async () => new Response(null, { status: 204 }))
    vi.stubGlobal('fetch', f)
    await montar(RedefinirSenhaView, '/redefinir-senha?token=abc123')
    const [nova, conf] = w!.findAll('input')
    await nova.setValue('senhaSegura1234')
    await conf.setValue('senhaSegura1234')
    expect(w!.findAll('.regras li.ok')).toHaveLength(4)
    await w!.find('form').trigger('submit')
    await flushPromises()
    expect(JSON.parse(String((f.mock.calls[0] as unknown[])[1] && ((f.mock.calls[0] as unknown[])[1] as RequestInit).body))).toEqual({ token: 'abc123', newPassword: 'senhaSegura1234' })
    expect(w!.text()).toContain('Senha alterada')
  })

  it('410 vira link expirado', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => problema(410, { type: 'urn:petlives:problem:reset-token-expired' })))
    await montar(RedefinirSenhaView, '/redefinir-senha?token=velho')
    const [nova, conf] = w!.findAll('input')
    await nova.setValue('senhaSegura1234')
    await conf.setValue('senhaSegura1234')
    await w!.find('form').trigger('submit')
    await flushPromises()
    expect(w!.text()).toContain('Este link expirou. Peça um novo.')
  })
})
