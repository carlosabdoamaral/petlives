<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" subtitulo="Tutores e os animais ligados a eles.">
      <template v-if="podeCadastrar" #acoes><BotaoPl :tamanho="48" icone="plus" @click="abrirFormulario(null)">Adicionar tutor</BotaoPl></template>
    </CabecalhoPagina>

    <TabelaCrud
      :colunas="colunas"
      :linhas="lista.itens"
      chave-linha="id"
      rotulo-tabela="Tutores"
      placeholder-busca="Buscar por nome, telefone ou e-mail"
      :permite-inativos="false"
      :somente-leitura="!podeCadastrar"
      :carregando="lista.carregando && !lista.carregado"
      :erro="lista.erro && !lista.carregado ? mensagemDeErro(lista.erro) : ''"
      :correlation-id="lista.erro ? lista.erro.correlationId : null"
      :tem-mais="lista.temMais"
      :restantes="lista.restantes"
      :carregando-mais="lista.carregando && lista.carregado"
      :erro-mais="lista.erro && lista.carregado ? mensagemDeErro(lista.erro) : ''"
      :total="lista.carregado ? lista.totalCount : null"
      texto-vazio="Nenhum tutor encontrado com esses filtros."
      @buscar="buscar"
      @editar="(l: Record<string, unknown>) => abrirFormulario(l as unknown as TutorDto)"
      @acao="aoAcionar"
      @carregar-mais="lista.carregarMais()"
      @repetir="recarregar"
    >
      <template #filtros>
        <CampoSelect id-campo="filtro-empresa" rotulo="Empresa" placeholder="Todas as empresas" :opcoes="opcoesEmpresa" :model-value="empresaFiltro" @update:model-value="(v: string | null) => filtrarEmpresa(v ?? '')" />
      </template>
      <template #celula-name="{ linha }">
        <strong>{{ linha.name }}</strong>
        <span v-if="linha.anonymized" class="selo-anonimo"><Icone nome="shield" :tamanho="14" /> Anonimizado</span>
      </template>
      <template #celula-companyId="{ linha }">{{ nomeEmpresa(linha.companyId) }}</template>
    </TabelaCrud>

    <FormularioCrud
      v-if="formularioAberto"
      :key="editado?.id ?? 'novo'"
      :model-value="valores"
      :secoes="secoes"
      modo="painel"
      :titulo="editado ? 'Editar tutor' : 'Adicionar tutor'"
      :contexto="editado ? editado.name : 'Cadastro de tutor'"
      :erros="errosForm"
      :erro-geral="erroGeral"
      :salvando="salvando"
      @update:model-value="(v: Record<string, unknown>) => (valores = v as unknown as ValoresTutor)"
      @salvar="salvar"
      @cancelar="formularioAberto = false"
    />

    <PainelLateral v-if="historico" :titulo="`Histórico de ${historico.name}`" contexto="Valores pessoais aparecem protegidos." @fechar="historico = null">
      <HistoricoCadastro :entradas="entradasHistorico" :carregando="carregandoHistorico" :erro="erroHistorico" @repetir="abrirHistorico(historico)" />
    </PainelLateral>

    <ModalDialogo v-if="alvoInativar" :titulo="`Inativar ${alvoInativar.name}?`" contexto="O tutor deixa de aparecer em novos cadastros. Só é possível inativar tutor sem animais." :permite-fechar="!processando" @fechar="alvoInativar = null">
      <FaixaAviso v-if="erroAcao" tom="critico"><span>{{ erroAcao }}</span></FaixaAviso>
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="processando" @click="alvoInativar = null">Cancelar</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" :carregando="processando" @click="confirmarInativar">Inativar tutor</BotaoPl>
      </template>
    </ModalDialogo>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import HistoricoCadastro from '@/components/cadastros/HistoricoCadastro.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import FormularioCrud from '@/components/ui/FormularioCrud.vue'
import Icone from '@/components/ui/Icone.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import PainelLateral from '@/components/ui/PainelLateral.vue'
import TabelaCrud from '@/components/ui/TabelaCrud.vue'
import { PAGINAS } from '@/data/paginas'
import { escopoPortal, historicoDe, tutores } from '@/services/admin'
import { mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { descreverErro, mensagemDeAcao } from '@/services/erros'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AuditLogEntryDto, TutorDto } from '@/types/admin'
import type { FieldError } from '@/types/api'
import type { ColunaCrud, OpcaoUi, SecaoCrud } from '@/types/ui'
import { corpoTutor, patchTutor, tutorParaValores, tutorVazio, validarTutor, type ValoresTutor } from '@/utils/cadastroTutor'
import { uuidV7 } from '@/utils/uuid'

/**
 * Tutores (telas.md §3.14, contratos §6.3 T1 a T5). ADMIN e VET criam e editam dentro do escopo (S-TUTORREC no servidor).
 * Dados pessoais só aparecem aqui para quem tem permissão; o Observador nunca chega a esta tela.
 */
@Component({ components: { BotaoPl, CabecalhoPagina, CampoSelect, FaixaAviso, FormularioCrud, HistoricoCadastro, Icone, ModalDialogo, PainelLateral, TabelaCrud } })
export default class TutoresView extends Vue {
  readonly titulo: string = PAGINAS.tutores.titulo
  readonly mensagemDeErro = mensagemDeErro
  readonly colunas: ColunaCrud[] = [
    { chave: 'name', rotulo: 'Nome', titulo: true },
    { chave: 'phone', rotulo: 'Telefone' },
    { chave: 'email', rotulo: 'E-mail' },
    { chave: 'companyId', rotulo: 'Empresa' },
    { chave: 'animalCount', rotulo: 'Animais' },
  ]

  lista: PaginadorCursor<TutorDto> = tutores.paginador(() => ({}))
  busca = ''
  empresaFiltro = ''
  opcoesEmpresa: OpcaoUi[] = []

  formularioAberto = false
  editado: TutorDto | null = null
  valores: ValoresTutor = tutorVazio()
  errosForm: FieldError[] = []
  erroGeral = ''
  salvando = false

  alvoInativar: TutorDto | null = null
  processando = false
  erroAcao = ''
  historico: TutorDto | null = null
  entradasHistorico: AuditLogEntryDto[] = []
  carregandoHistorico = false
  erroHistorico = ''

  get podeCadastrar(): boolean {
    return SessaoStore.instancia.pode('tutor.cadastrar')
  }
  get secoes(): SecaoCrud[] {
    const criando = this.editado === null
    return [
      {
        campos: [
          ...(criando ? [{ chave: 'companyId', rotulo: 'Empresa', tipo: 'select' as const, obrigatorio: true, opcoes: this.opcoesEmpresa }] : []),
          { chave: 'name', rotulo: 'Nome', tipo: 'texto', obrigatorio: true },
          { chave: 'phone', rotulo: 'Telefone', tipo: 'texto', placeholder: '(48) 99999-0000' },
          { chave: 'email', rotulo: 'E-mail', tipo: 'texto' },
        ],
      },
    ]
  }

  created(): void {
    this.lista = tutores.paginador(() => ({ q: this.busca || undefined, companyId: this.empresaFiltro || undefined }))
  }
  mounted(): void {
    void this.recarregar()
    void this.carregarEmpresas()
  }

  async carregarEmpresas(): Promise<void> {
    try {
      const todas = await escopoPortal.empresas()
      this.opcoesEmpresa = todas.map((e) => ({ valor: e.id, rotulo: e.tradeName || e.legalName }))
    } catch {
      /* a lista funciona sem os nomes das empresas */
    }
  }
  nomeEmpresa(id: unknown): string {
    return this.opcoesEmpresa.find((o) => o.valor === id)?.rotulo ?? '—'
  }

  recarregar(): Promise<void> {
    return this.lista.carregarPrimeira()
  }
  buscar(texto: string): void {
    this.busca = texto
    void this.recarregar()
  }
  filtrarEmpresa(v: string): void {
    this.empresaFiltro = v
    void this.recarregar()
  }

  abrirFormulario(t: TutorDto | null): void {
    if (t?.anonymized) {
      LayoutStore.instancia.mostrarAviso('Tutor anonimizado não pode ser editado.')
      return
    }
    this.editado = t
    this.valores = t ? tutorParaValores(t) : tutorVazio(this.opcoesEmpresa.length === 1 ? this.opcoesEmpresa[0].valor : this.empresaFiltro)
    this.errosForm = []
    this.erroGeral = ''
    this.formularioAberto = true
  }

  async salvar(): Promise<void> {
    if (this.salvando) return
    this.erroGeral = ''
    this.errosForm = validarTutor(this.valores, this.editado === null)
    if (this.errosForm.length > 0) return
    this.salvando = true
    try {
      if (this.editado) {
        const patch = patchTutor(this.valores, this.editado)
        if (patch) await tutores.atualizar(this.editado.id, patch)
      } else {
        await tutores.criar({ id: uuidV7(), ...corpoTutor(this.valores) })
      }
      this.formularioAberto = false
      LayoutStore.instancia.mostrarAviso('Tutor salvo.')
      await this.recarregar()
    } catch (e) {
      const d = descreverErro(e)
      this.errosForm = d.campos
      this.erroGeral = d.geral
    } finally {
      this.salvando = false
    }
  }

  aoAcionar(e: { chave: string; linha: Record<string, unknown> }): void {
    const t = e.linha as unknown as TutorDto
    if (e.chave === 'inativar') {
      this.erroAcao = ''
      this.alvoInativar = t
    } else if (e.chave === 'historico') void this.abrirHistorico(t)
  }

  async abrirHistorico(t: TutorDto): Promise<void> {
    this.historico = t
    this.carregandoHistorico = true
    this.erroHistorico = ''
    this.entradasHistorico = []
    try {
      this.entradasHistorico = (await historicoDe('tutor', t.id)).items
    } catch (e) {
      this.erroHistorico = mensagemDeErro(e)
    } finally {
      this.carregandoHistorico = false
    }
  }

  async confirmarInativar(): Promise<void> {
    const t = this.alvoInativar
    if (!t || this.processando) return
    this.processando = true
    this.erroAcao = ''
    try {
      await tutores.inativar(t.id)
      this.alvoInativar = null
      LayoutStore.instancia.mostrarAviso('Tutor inativado.')
      await this.recarregar()
    } catch (e) {
      this.erroAcao = mensagemDeAcao(e)
    } finally {
      this.processando = false
    }
  }
}
</script>

<style scoped>
.selo-anonimo { display: inline-flex; align-items: center; gap: 4px; margin-left: 8px; padding: 2px 8px; border-radius: var(--radius-pill); background: var(--color-sand); font-size: 12px; font-weight: 700; }
</style>
