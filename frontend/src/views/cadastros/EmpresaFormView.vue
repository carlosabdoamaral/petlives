<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" :migalhas="migalhas" />

    <Carregando v-if="carregando" />
    <EstadoErro v-else-if="erroCarga" :mensagem="erroCarga" @repetir="carregar" />

    <FormularioCrud
      v-else
      :model-value="valores"
      :secoes="secoesEmpresa"
      modo="pagina"
      :titulo="editando ? 'Dados da empresa' : 'Nova empresa'"
      :erros="errosEmpresa"
      :erro-geral="erroGeral"
      :salvando="salvando"
      :rotulo-salvar="editando ? 'Salvar empresa' : 'Salvar e adicionar endereços'"
      @update:model-value="(v: Record<string, unknown>) => (valores = v as unknown as ValoresEmpresa)"
      @salvar="salvarEmpresa"
      @cancelar="voltar"
    >
      <template #extra>
        <EnderecosEmpresa
          v-if="editando && empresa"
          :empresa-id="empresa.id"
          :enderecos="listaEnderecos"
          @adicionar="abrirEndereco(null)"
          @editar="abrirEndereco"
          @inativar="(a: AddressDto) => { erroAcao = ''; alvoInativar = a }"
          @reativar="reativarEndereco"
          @historico="abrirHistorico"
        />
        <FaixaAviso v-else tom="info"><span>Depois de salvar a empresa você poderá cadastrar os endereços (CEP, cidade, coordenadas e tipo).</span></FaixaAviso>
      </template>
    </FormularioCrud>

    <FormularioCrud
      v-if="enderecoAberto"
      :key="enderecoEditado?.id ?? 'novo'"
      :model-value="valoresEndereco"
      :secoes="secoesEndereco"
      modo="painel"
      :titulo="enderecoEditado ? 'Editar endereço' : 'Adicionar endereço'"
      :contexto="enderecoEditado ? enderecoEditado.name : 'Endereço da empresa'"
      :erros="errosEndereco"
      :erro-geral="erroEndereco"
      :salvando="salvandoEndereco"
      @update:model-value="(v: Record<string, unknown>) => (valoresEndereco = v as unknown as ValoresEndereco)"
      @salvar="salvarEndereco"
      @cancelar="enderecoAberto = false"
    >
      <template #topo><p class="apoio">A busca automática de CEP não está disponível; preencha o endereço manualmente.</p></template>
    </FormularioCrud>

    <PainelLateral v-if="historico" :titulo="`Histórico de ${historico.name}`" contexto="Quem alterou, quando e o que mudou." @fechar="historico = null">
      <HistoricoCadastro :entradas="entradasHistorico" :carregando="carregandoHistorico" :erro="erroHistorico" @repetir="abrirHistorico(historico)" />
    </PainelLateral>

    <ModalDialogo v-if="alvoInativar" :titulo="`Inativar ${alvoInativar.name}?`" contexto="O endereço deixa de aparecer em novos cadastros, mas os registros existentes são mantidos. Só é possível inativar quando não há animais ativos nele." :permite-fechar="!processando" @fechar="alvoInativar = null">
      <FaixaAviso v-if="erroAcao" tom="critico"><span>{{ erroAcao }}</span></FaixaAviso>
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="processando" @click="alvoInativar = null">Cancelar</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" :carregando="processando" @click="confirmarInativarEndereco">Inativar endereço</BotaoPl>
      </template>
    </ModalDialogo>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import EnderecosEmpresa from '@/components/cadastros/EnderecosEmpresa.vue'
import HistoricoCadastro from '@/components/cadastros/HistoricoCadastro.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import FormularioCrud from '@/components/ui/FormularioCrud.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import PainelLateral from '@/components/ui/PainelLateral.vue'
import { OPCOES_TIPO_DOCUMENTO, OPCOES_TIPO_ENDERECO, OPCOES_UF } from '@/data/rotulosAdmin'
import { PAGINAS } from '@/data/paginas'
import { empresas, enderecos, historicoDe } from '@/services/admin'
import { mensagemDeErro } from '@/services/api'
import { descreverErro, mensagemDeAcao } from '@/services/erros'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AddressDto, AuditLogEntryDto, CompanyDto } from '@/types/admin'
import type { FieldError } from '@/types/api'
import type { MigalhaUi, SecaoCrud } from '@/types/ui'
import {
  corpoEmpresa,
  corpoEndereco,
  empresaParaValores,
  empresaVazia,
  enderecoParaValores,
  enderecoVazio,
  patchEmpresa,
  patchEndereco,
  validarEmpresa,
  validarEndereco,
  type ValoresEmpresa,
  type ValoresEndereco,
} from '@/utils/cadastroEmpresa'
import { uuidV7 } from '@/utils/uuid'

/**
 * Empresa e endereços (telas.md §3.14, contratos §5.2). Página inteira.
 * Na criação, salva a empresa e abre a edição para cadastrar endereços; na edição, endereços ficam em painel lateral
 * e salvam na hora (D3/D4). Alterações usam PATCH com `baseVersion` (LWW por campo; 409 `field-conflict`).
 */
@Component({ components: { BotaoPl, CabecalhoPagina, Carregando, EnderecosEmpresa, EstadoErro, FaixaAviso, FormularioCrud, HistoricoCadastro, ModalDialogo, PainelLateral } })
export default class EmpresaFormView extends Vue {
  valores: ValoresEmpresa = empresaVazia()
  empresa: CompanyDto | null = null
  listaEnderecos: AddressDto[] = []
  carregando = true
  erroCarga = ''
  salvando = false
  erroGeral = ''
  errosEmpresa: FieldError[] = []

  enderecoAberto = false
  enderecoEditado: AddressDto | null = null
  valoresEndereco: ValoresEndereco = enderecoVazio()
  errosEndereco: FieldError[] = []
  erroEndereco = ''
  salvandoEndereco = false

  alvoInativar: AddressDto | null = null
  processando = false
  erroAcao = ''
  historico: AddressDto | null = null
  entradasHistorico: AuditLogEntryDto[] = []
  carregandoHistorico = false
  erroHistorico = ''

  get idEmpresa(): string {
    return String(this.$route.params.id ?? '')
  }
  get editando(): boolean {
    return this.idEmpresa !== ''
  }
  get titulo(): string {
    return this.editando ? PAGINAS.empresaEditar.titulo : PAGINAS.empresaNova.titulo
  }
  get migalhas(): MigalhaUi[] {
    return [{ rotulo: 'Empresas e endereços', para: '/cadastros/empresas' }, { rotulo: this.editando ? (this.empresa?.tradeName || this.empresa?.legalName || 'Editar') : 'Nova empresa' }]
  }
  get secoesEmpresa(): SecaoCrud[] {
    return [
      {
        campos: [
          { chave: 'legalName', rotulo: 'Razão social', tipo: 'texto', obrigatorio: true },
          { chave: 'tradeName', rotulo: 'Nome fantasia', tipo: 'texto' },
          { chave: 'documentType', rotulo: 'Tipo de documento', tipo: 'select', opcoes: OPCOES_TIPO_DOCUMENTO },
          { chave: 'documentNumber', rotulo: 'Número do documento', tipo: 'texto', apoio: 'CNPJ ou outro documento da empresa.' },
          { chave: 'contactEmail', rotulo: 'E-mail de contato', tipo: 'texto' },
          { chave: 'contactPhone', rotulo: 'Telefone de contato', tipo: 'texto' },
        ],
      },
    ]
  }
  get secoesEndereco(): SecaoCrud[] {
    return [
      {
        campos: [
          { chave: 'name', rotulo: 'Apelido do endereço', tipo: 'texto', obrigatorio: true, placeholder: 'Ex.: Fazenda Sul' },
          { chave: 'type', rotulo: 'Tipo', tipo: 'select', obrigatorio: true, opcoes: OPCOES_TIPO_ENDERECO },
          { chave: 'postalCode', rotulo: 'CEP', tipo: 'texto', placeholder: '00000-000' },
          { chave: 'street', rotulo: 'Logradouro', tipo: 'texto' },
          { chave: 'number', rotulo: 'Número', tipo: 'texto' },
          { chave: 'complement', rotulo: 'Complemento', tipo: 'texto' },
          { chave: 'district', rotulo: 'Bairro', tipo: 'texto' },
          { chave: 'city', rotulo: 'Cidade', tipo: 'texto', obrigatorio: true },
          { chave: 'state', rotulo: 'UF', tipo: 'select', obrigatorio: true, opcoes: OPCOES_UF },
          { chave: 'country', rotulo: 'País (sigla)', tipo: 'texto', obrigatorio: true, apoio: 'BR para Brasil.' },
          { chave: 'latitude', rotulo: 'Latitude', tipo: 'numero', apoio: 'Entre −90 e 90. Ex.: −28,4821' },
          { chave: 'longitude', rotulo: 'Longitude', tipo: 'numero', apoio: 'Entre −180 e 180. Ex.: −49,0103' },
        ],
      },
    ]
  }

  mounted(): void {
    void this.carregar()
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erroCarga = ''
    try {
      if (this.editando) {
        const c = await empresas.obter(this.idEmpresa)
        this.empresa = c
        this.valores = empresaParaValores(c)
        this.listaEnderecos = c.addresses ?? (await enderecos.todosDaEmpresa(c.id))
      }
    } catch (e) {
      this.erroCarga = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  voltar(): void {
    void this.$router.push('/cadastros/empresas')
  }

  async salvarEmpresa(): Promise<void> {
    this.erroGeral = ''
    this.errosEmpresa = validarEmpresa(this.valores)
    if (this.salvando || this.errosEmpresa.length > 0) return
    this.salvando = true
    try {
      if (this.editando && this.empresa) {
        const patch = patchEmpresa(this.valores, this.empresa)
        if (patch) {
          this.empresa = await empresas.atualizar(this.empresa.id, patch)
          this.valores = empresaParaValores(this.empresa)
        }
        LayoutStore.instancia.mostrarAviso(patch ? 'Empresa salva.' : 'Nenhuma alteração para salvar.')
        if (patch) this.voltar()
      } else {
        const c = await empresas.criar({ id: uuidV7(), ...corpoEmpresa(this.valores) })
        LayoutStore.instancia.mostrarAviso('Empresa criada. Agora adicione os endereços.')
        await this.$router.replace(`/cadastros/empresas/${encodeURIComponent(c.id)}/editar`)
        await this.carregar()
      }
    } catch (e) {
      const d = descreverErro(e)
      this.errosEmpresa = d.slug === 'document-already-used' ? [{ field: 'documentNumber', code: 'UNIQUE', message: d.geral }] : d.campos
      if (d.slug !== 'document-already-used') this.erroGeral = d.geral
    } finally {
      this.salvando = false
    }
  }

  // ------------------------------------------------------------ endereços

  abrirEndereco(a: AddressDto | null): void {
    this.enderecoEditado = a
    this.valoresEndereco = a ? enderecoParaValores(a) : enderecoVazio()
    this.errosEndereco = []
    this.erroEndereco = ''
    this.enderecoAberto = true
  }

  async salvarEndereco(): Promise<void> {
    if (!this.empresa || this.salvandoEndereco) return
    this.erroEndereco = ''
    this.errosEndereco = validarEndereco(this.valoresEndereco)
    if (this.errosEndereco.length > 0) return
    this.salvandoEndereco = true
    try {
      if (this.enderecoEditado) {
        const patch = patchEndereco(this.valoresEndereco, this.enderecoEditado)
        if (patch) {
          const novo = await enderecos.atualizar(this.enderecoEditado.id, patch)
          this.listaEnderecos = this.listaEnderecos.map((x) => (x.id === novo.id ? novo : x))
        }
      } else {
        const novo = await enderecos.criar({ id: uuidV7(), ...corpoEndereco(this.valoresEndereco, this.empresa.id) })
        this.listaEnderecos = [...this.listaEnderecos, novo]
      }
      this.enderecoAberto = false
      LayoutStore.instancia.mostrarAviso('Endereço salvo.')
    } catch (e) {
      const d = descreverErro(e)
      this.errosEndereco = d.campos
      this.erroEndereco = d.geral
    } finally {
      this.salvandoEndereco = false
    }
  }

  async confirmarInativarEndereco(): Promise<void> {
    const a = this.alvoInativar
    if (!a || this.processando) return
    this.processando = true
    this.erroAcao = ''
    try {
      await enderecos.inativar(a.id)
      this.listaEnderecos = this.listaEnderecos.map((x) => (x.id === a.id ? { ...x, status: 'INACTIVE' } : x))
      this.alvoInativar = null
      LayoutStore.instancia.mostrarAviso(`${a.name} foi inativado.`)
    } catch (e) {
      this.erroAcao = mensagemDeAcao(e)
    } finally {
      this.processando = false
    }
  }

  async reativarEndereco(a: AddressDto): Promise<void> {
    try {
      const novo = await enderecos.atualizar(a.id, { baseVersion: a.version, status: 'ACTIVE' })
      this.listaEnderecos = this.listaEnderecos.map((x) => (x.id === a.id ? novo : x))
      LayoutStore.instancia.mostrarAviso(`${a.name} foi reativado.`)
    } catch (e) {
      LayoutStore.instancia.mostrarAviso(mensagemDeAcao(e))
    }
  }

  async abrirHistorico(a: AddressDto): Promise<void> {
    this.historico = a
    this.carregandoHistorico = true
    this.erroHistorico = ''
    this.entradasHistorico = []
    try {
      this.entradasHistorico = (await historicoDe('address', a.id)).items
    } catch (e) {
      this.erroHistorico = mensagemDeErro(e)
    } finally {
      this.carregandoHistorico = false
    }
  }
}
</script>
