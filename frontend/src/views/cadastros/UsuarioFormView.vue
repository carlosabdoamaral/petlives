<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" :migalhas="migalhas" />

    <Carregando v-if="carregando" />
    <EstadoErro v-else-if="erroCarga" :mensagem="erroCarga" @repetir="carregar" />

    <FormularioCrud
      v-else
      :model-value="valores"
      :secoes="secoes"
      modo="pagina"
      :titulo="editando ? 'Dados do usuário' : 'Novo usuário'"
      :erros="errosCampos"
      :erro-geral="erroGeral"
      :salvando="salvando"
      :rotulo-salvar="editando ? 'Salvar alterações' : 'Criar usuário e enviar convite'"
      @update:model-value="aoAlterarForm"
      @salvar="salvar"
      @cancelar="voltar"
    >
      <template #campo-profile="{ valor, atualizar }">
        <div v-if="editando" class="perfil-fixo">
          <span class="rotulo">Perfil</span>
          <p class="valor">{{ rotuloPerfil(String(valor)) }}</p>
          <p class="apoio">O perfil não muda depois que o usuário é criado.</p>
        </div>
        <div v-else class="perfil-escolha">
          <span class="rotulo">Perfil <span class="obrig">(obrigatório)</span></span>
          <ControleSegmentado rotulo="Perfil" :opcoes="opcoesPerfil" :model-value="String(valor)" @update:model-value="(v: string | null) => atualizar(v)" />
          <p class="apoio">{{ regra }}</p>
        </div>
      </template>

      <template #extra>
        <section class="secao-vinculos" aria-labelledby="titulo-vinculos">
          <h2 id="titulo-vinculos" class="titulo-secao">Vínculos</h2>
          <VinculosUsuario
            :perfil="perfil"
            :empresas="empresasDisponiveis"
            :enderecos-por-empresa="enderecosPorEmpresa"
            :carregando-enderecos="carregandoEnderecos"
            :company-ids="valores.companyIds as string[]"
            :address-ids="valores.addressIds as string[]"
            :erros="errosVinculos"
            @update:company-ids="(v: string[]) => atualizarValor('companyIds', v)"
            @update:address-ids="(v: string[]) => atualizarValor('addressIds', v)"
            @carregar-enderecos="carregarEnderecos"
          />

          <div v-if="perfil === 'TUTOR'" class="tutor">
            <h3 class="subtitulo">Cadastro de tutor</h3>
            <p class="apoio">O usuário Tutor enxerga só os animais ligados a este cadastro, da mesma empresa do vínculo.</p>
            <CampoTexto id-campo="busca-tutor" rotulo="Buscar tutor por nome" placeholder="Digite parte do nome" :model-value="buscaTutor" @update:model-value="(v: string | number | null) => buscarTutor(String(v ?? ''))" />
            <CampoSelect
              id-campo="vinculo-tutor"
              rotulo="Tutor"
              obrigatorio
              placeholder="Selecione o tutor"
              :opcoes="opcoesTutor"
              :model-value="String(valores.tutorId ?? '')"
              :erro="errosVinculos.tutor ?? ''"
              :apoio="valores.companyIds && (valores.companyIds as string[]).length === 0 ? 'Escolha a empresa para listar os tutores.' : ''"
              @update:model-value="(v: string | null) => escolherTutor(v ?? '')"
            />
          </div>
        </section>
      </template>
    </FormularioCrud>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import VinculosUsuario from '@/components/cadastros/VinculosUsuario.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Carregando from '@/components/ui/Carregando.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import FormularioCrud from '@/components/ui/FormularioCrud.vue'
import { OPCOES_PERFIL, ROTULO_PERFIL } from '@/data/rotulosAdmin'
import { PAGINAS } from '@/data/paginas'
import { empresas, enderecos, tutores, usuarios } from '@/services/admin'
import { mensagemDeErro } from '@/services/api'
import { descreverErro } from '@/services/erros'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AddressDto, CompanyDto, TutorDto, UserDto } from '@/types/admin'
import type { FieldError, Perfil } from '@/types/api'
import type { MigalhaUi, OpcaoUi, SecaoCrud } from '@/types/ui'
import { uuidV7 } from '@/utils/uuid'
import { regraDoPerfil, validarVinculos, type ErrosVinculos } from '@/utils/vinculos'

type ValoresUsuario = { name: string; email: string; profile: Perfil; companyIds: string[]; addressIds: string[]; tutorId: string }

const iguais = (a: string[], b: string[]): boolean => a.length === b.length && [...a].sort().join('|') === [...b].sort().join('|')

/**
 * Usuário: criar e editar (telas.md §3.15, contratos §5.1 U2 a U4, U6).
 * Cardinalidade dos vínculos conferida antes de enviar (`utils/vinculos.ts`); o servidor revalida (422 `invalid-links`).
 * O perfil só se escolhe na criação. Na edição, dados vão por PATCH (só o que mudou + `baseVersion`) e vínculos por PUT.
 */
@Component({ components: { CabecalhoPagina, CampoSelect, CampoTexto, Carregando, ControleSegmentado, EstadoErro, FormularioCrud, VinculosUsuario } })
export default class UsuarioFormView extends Vue {
  readonly opcoesPerfil: OpcaoUi[] = OPCOES_PERFIL.map((o) => ({ ...o }))
  valores: ValoresUsuario = { name: '', email: '', profile: 'VET', companyIds: [], addressIds: [], tutorId: '' }
  original: UserDto | null = null
  empresasDisponiveis: CompanyDto[] = []
  enderecosPorEmpresa: Record<string, AddressDto[]> = {}
  carregandoEnderecos: string[] = []
  tutoresEncontrados: TutorDto[] = []
  buscaTutor = ''
  carregando = true
  erroCarga = ''
  salvando = false
  erroGeral = ''
  errosCampos: FieldError[] = []
  errosVinculos: ErrosVinculos = {}
  private temporizadorTutor: ReturnType<typeof setTimeout> | null = null

  get idUsuario(): string {
    return String(this.$route.params.id ?? '')
  }
  get editando(): boolean {
    return this.idUsuario !== ''
  }
  get titulo(): string {
    return this.editando ? PAGINAS.usuarioEditar.titulo : PAGINAS.usuarioNovo.titulo
  }
  get migalhas(): MigalhaUi[] {
    return [{ rotulo: 'Usuários e vínculos', para: '/cadastros/usuarios' }, { rotulo: this.editando ? (this.original?.name ?? 'Editar') : 'Novo usuário' }]
  }
  get perfil(): Perfil {
    return this.valores.profile
  }
  get regra(): string {
    return regraDoPerfil(this.perfil)
  }
  get secoes(): SecaoCrud[] {
    return [
      {
        campos: [
          { chave: 'name', rotulo: 'Nome', tipo: 'texto', obrigatorio: true },
          { chave: 'email', rotulo: 'E-mail', tipo: 'texto', obrigatorio: true, apoio: this.editando ? '' : 'Enviaremos a este e-mail o link para a pessoa definir a senha.' },
          { chave: 'profile', rotulo: 'Perfil', tipo: 'segmentado', obrigatorio: true, opcoes: this.opcoesPerfil },
        ],
      },
    ]
  }
  get opcoesTutor(): OpcaoUi[] {
    return this.tutoresEncontrados.filter((t) => !t.anonymized).map((t) => ({ valor: t.id, rotulo: t.name }))
  }

  mounted(): void {
    void this.carregar()
  }

  rotuloPerfil(p: string): string {
    return ROTULO_PERFIL[p as Perfil] ?? p
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erroCarga = ''
    try {
      this.empresasDisponiveis = await empresas.todas()
      if (this.editando) {
        const u = await usuarios.obter(this.idUsuario)
        this.original = u
        this.valores = { name: u.name, email: u.email, profile: u.profile, companyIds: u.companies.map((c) => c.id), addressIds: u.addresses.map((a) => a.id), tutorId: u.tutorId ?? '' }
        await Promise.all(u.companies.map((c) => this.carregarEnderecos(c.id)))
        if (u.profile === 'TUTOR' && u.companies[0]) await this.listarTutores('')
        if (u.tutorId && !this.tutoresEncontrados.some((t) => t.id === u.tutorId)) {
          try {
            this.tutoresEncontrados = [...this.tutoresEncontrados, await tutores.obter(u.tutorId)]
          } catch {
            /* o vínculo continua válido; só não há nome para exibir */
          }
        }
      }
    } catch (e) {
      this.erroCarga = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  async carregarEnderecos(companyId: string): Promise<void> {
    if (this.enderecosPorEmpresa[companyId] || this.carregandoEnderecos.includes(companyId)) return
    this.carregandoEnderecos = [...this.carregandoEnderecos, companyId]
    try {
      this.enderecosPorEmpresa = { ...this.enderecosPorEmpresa, [companyId]: await enderecos.daEmpresa(companyId) }
    } catch (e) {
      this.erroGeral = mensagemDeErro(e)
    } finally {
      this.carregandoEnderecos = this.carregandoEnderecos.filter((c) => c !== companyId)
    }
    if (this.perfil === 'TUTOR') void this.listarTutores(this.buscaTutor)
  }

  /** Atualiza um campo de `valores`; trocar o perfil na criação limpa o que o novo perfil não admite. */
  atualizarValor<K extends keyof ValoresUsuario>(chave: K, valor: ValoresUsuario[K]): void {
    this.valores = { ...this.valores, [chave]: valor }
    this.errosVinculos = {}
    if (chave === 'companyIds' && this.perfil === 'TUTOR') {
      this.valores = { ...this.valores, tutorId: '' }
      void this.listarTutores(this.buscaTutor)
    }
  }

  /** Recebe o v-model do FormularioCrud e trata a troca de perfil (só na criação). */
  aoAlterarForm(novo: Record<string, unknown>): void {
    const v = novo as unknown as ValoresUsuario
    if (v.profile !== this.valores.profile) {
      // Administrador não tem vínculos; os demais mantêm a seleção e o aviso de cardinalidade orienta a escolha.
      this.valores = v.profile === 'ADMIN' ? { ...v, companyIds: [], addressIds: [], tutorId: '' } : { ...v, tutorId: '' }
      this.errosVinculos = {}
      return
    }
    this.valores = v
  }

  async listarTutores(q: string): Promise<void> {
    const empresa = this.valores.companyIds[0]
    if (!empresa) {
      this.tutoresEncontrados = []
      return
    }
    try {
      this.tutoresEncontrados = (await tutores.buscar(q, empresa)).items
    } catch (e) {
      this.erroGeral = mensagemDeErro(e)
    }
  }
  buscarTutor(texto: string): void {
    this.buscaTutor = texto
    if (this.temporizadorTutor) clearTimeout(this.temporizadorTutor)
    this.temporizadorTutor = setTimeout(() => void this.listarTutores(texto.trim()), 300)
  }
  escolherTutor(id: string): void {
    this.valores = { ...this.valores, tutorId: id }
    this.errosVinculos = {}
  }

  validar(): boolean {
    const campos: FieldError[] = []
    if (!this.valores.name.trim()) campos.push({ field: 'name', code: 'REQUIRED', message: 'Informe o nome.' })
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(this.valores.email.trim())) campos.push({ field: 'email', code: 'INVALID_FORMAT', message: 'Informe um e-mail válido.' })
    const todos = Object.values(this.enderecosPorEmpresa).flat()
    const tutor = this.tutoresEncontrados.find((t) => t.id === this.valores.tutorId)
    const r = validarVinculos({
      perfil: this.perfil,
      companyIds: this.valores.companyIds,
      addressIds: this.valores.addressIds,
      enderecos: todos,
      tutorId: this.valores.tutorId || null,
      tutorCompanyId: tutor?.companyId ?? null,
    })
    this.errosCampos = campos
    this.errosVinculos = r.erros
    return campos.length === 0 && r.valido
  }

  async salvar(): Promise<void> {
    this.erroGeral = ''
    if (this.salvando || !this.validar()) return
    this.salvando = true
    try {
      if (this.editando && this.original) await this.salvarEdicao(this.original)
      else await this.salvarCriacao()
      void this.$router.push('/cadastros/usuarios')
    } catch (e) {
      const d = descreverErro(e)
      this.errosCampos = d.campos.filter((c) => c.field === 'name' || c.field === 'email')
      if (d.slug === 'email-already-used') this.errosCampos = [{ field: 'email', code: 'UNIQUE', message: d.geral }]
      else {
        const doVinculo = d.campos.find((c) => /companyIds|addressIds|tutorId/.test(c.field))
        if (doVinculo || d.slug === 'invalid-links') this.errosVinculos = { enderecos: doVinculo?.message ?? d.geral }
        else this.erroGeral = d.geral || d.campos.map((c) => c.message).join(' ')
      }
    } finally {
      this.salvando = false
    }
  }

  private async salvarCriacao(): Promise<void> {
    const v = this.valores
    const admin = v.profile === 'ADMIN'
    await usuarios.criar({
      id: uuidV7(),
      name: v.name.trim(),
      email: v.email.trim(),
      profile: v.profile,
      ...(v.profile === 'TUTOR' && v.tutorId ? { tutorId: v.tutorId } : {}),
      companyIds: admin ? [] : v.companyIds,
      addressIds: admin ? [] : v.addressIds,
    })
    LayoutStore.instancia.mostrarAviso('Usuário criado. Enviamos o e-mail para definir a senha.')
  }

  private async salvarEdicao(u: UserDto): Promise<void> {
    const v = this.valores
    const patch: { baseVersion: number; name?: string; email?: string; tutorId?: string | null } = { baseVersion: u.version }
    if (v.name.trim() !== u.name) patch.name = v.name.trim()
    if (v.email.trim() !== u.email) patch.email = v.email.trim()
    if (v.profile === 'TUTOR' && (v.tutorId || null) !== u.tutorId) patch.tutorId = v.tutorId || null
    if (Object.keys(patch).length > 1) await usuarios.atualizar(u.id, patch)

    const vinculosMudaram = u.profile !== 'ADMIN' && (!iguais(v.companyIds, u.companies.map((c) => c.id)) || !iguais(v.addressIds, u.addresses.map((a) => a.id)))
    if (vinculosMudaram) await usuarios.substituirVinculos(u.id, { companyIds: v.companyIds, addressIds: v.addressIds })
    LayoutStore.instancia.mostrarAviso('Usuário salvo.')
  }

  voltar(): void {
    void this.$router.push('/cadastros/usuarios')
  }
}
</script>

<style scoped>
.perfil-fixo, .perfil-escolha { display: flex; flex-direction: column; gap: 6px; }
.rotulo { font-size: var(--fs-support); font-weight: 700; }
.obrig { font-weight: 400; color: var(--color-ink-2); }
.valor { font-size: var(--fs-body); font-weight: 700; }
.secao-vinculos { display: flex; flex-direction: column; gap: 16px; }
.titulo-secao { font-size: var(--fs-h2); }
.subtitulo { font-size: 18px; font-weight: 700; }
.tutor { display: flex; flex-direction: column; gap: 12px; padding-top: 8px; }
</style>
