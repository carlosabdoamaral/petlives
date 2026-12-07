<template>
  <div class="pagina com-rodape">
    <CabecalhoPagina :titulo="titulo" :subtitulo="subtitulo" :migalhas="migalhas" />

    <Carregando v-if="carregandoTela" variante="cartao" :quantidade="3" />
    <EstadoErro v-else-if="erroTela" :mensagem="erroTela" :correlation-id="correlacaoErro" @repetir="iniciar" />

    <template v-else-if="encontro && animal">
      <FaixaAviso v-if="retomado" tom="info">Você retomou um atendimento aberto deste animal. As aferições já gravadas aparecem abaixo.</FaixaAviso>

      <Cartao titulo="Dados do atendimento">
        <div class="dados-gerais">
          <CampoTexto v-model="eventoLocal" rotulo="Data e hora do evento" tipo="datetime-local" :erro="erroEvento" />
          <CampoSelect v-model="contexto" rotulo="Contexto da aferição" :opcoes="opcoesContexto" apoio="Fora de repouso, a faixa não muda, mas o alerta pode ser rebaixado." />
        </div>
      </Cartao>

      <div class="grade">
        <div class="coluna">
          <Cartao titulo="Sinais vitais">
            <div class="linhas">
              <template v-for="c in configuracoes" :key="c.tipo">
                <LinhaAfericao
                  :id-base="`af-${c.tipo}`"
                  :nome="c.nome"
                  :unidade="unidadeDe(c.unidade)"
                  :unidade-api="c.unidade"
                  :referencia="referenciaTexto(c)"
                  :valor="dados[c.tipo].texto"
                  :estado="estadoDe(c.tipo)"
                  :texto-fora-faixa="foraDaFaixaTexto(c.tipo)"
                  :aviso-informativo="avisoInformativo(c.tipo)"
                  :limite="dados[c.tipo].limite"
                  :erro="dados[c.tipo].erro"
                  :gravando="dados[c.tipo].gravando"
                  :salvo-em="salvoEmTexto(c.tipo)"
                  @update:valor="mudarTexto(c.tipo, $event)"
                  @confirmar="confirmarLinha(c.tipo)"
                  @usar-sugestao="usarSugestao(c.tipo)"
                >
                  <template #extra>
                    <ControleSegmentado
                      v-if="c.tipo === 'TEMPERATURE'"
                      :model-value="dados.TEMPERATURE.metodo"
                      :opcoes="opcoesVia"
                      rotulo="Via de aferição da temperatura"
                      compacto
                      @update:model-value="dados.TEMPERATURE.metodo = $event"
                    />
                    <ControleSegmentado
                      v-else-if="c.tipo === 'WEIGHT'"
                      :model-value="dados.WEIGHT.metodo"
                      :opcoes="opcoesMetodoPeso"
                      rotulo="Método de pesagem"
                      compacto
                      @update:model-value="dados.WEIGHT.metodo = $event"
                    />
                    <CampoSelect
                      v-else-if="c.tipo === 'RESPIRATORY_RATE'"
                      v-model="padraoRespiratorio"
                      rotulo="Padrão respiratório"
                      placeholder="Não informado"
                      :opcoes="opcoesPadraoRespiratorio"
                    />
                  </template>
                </LinhaAfericao>
                <AvisoForaDaFaixa
                  v-if="mostrarAviso(c.tipo)"
                  :rotulo="c.nome"
                  :salvando="dados[c.tipo].notaSalvando"
                  :erro="dados[c.tipo].notaErro"
                  @reaferir="reaferir(c.tipo)"
                  @anotar="manterEAnotar(c.tipo, $event)"
                />
              </template>
            </div>
          </Cartao>

          <Cartao titulo="Pressão arterial (opcional)">
            <div class="pa">
              <LinhaAfericao
                id-base="af-PA"
                nome="Pressão sistólica"
                unidade="mmHg"
                unidade-api="mmHg"
                :valor="pa.texto"
                :estado="pa.limite ? 'erro' : pa.salvo ? 'gravado' : 'vazio'"
                :limite="pa.limite"
                :erro="pa.erro"
                :gravando="pa.gravando"
                inputmode="numeric"
                :salvo-em="pa.salvo ? `Registrado ${horaDe(pa.salvo)}` : ''"
                @update:valor="pa.texto = $event; pa.limite = null; pa.erro = ''"
                @usar-sugestao="usarSugestaoPa"
              >
                <template #extra>
                  <CampoTexto v-model="pa.texto2" rotulo="Pressão diastólica (mmHg)" inputmode="numeric" />
                  <ControleSegmentado v-model="pa.metodo" :opcoes="opcoesMetodoPa" rotulo="Método de aferição da pressão" :compacto="true" />
                </template>
              </LinhaAfericao>
              <BotaoPl variante="tonal" :tamanho="44" :carregando="pa.gravando" @click="registrarPa">Registrar pressão</BotaoPl>
            </div>
          </Cartao>
        </div>

        <div class="coluna">
          <Cartao titulo="Contador de FC e FR">
            <ContadorBatidas :especie="animal?.species.code ?? ''" @usar="usarContagem" @contando="contando = $event" />
          </Cartao>

          <Cartao titulo="Hidratação e condição corporal">
            <div class="avaliacao">
              <SeletorHidratacao
                :faixas="faixasHidratacao"
                :limite="hid.limite"
                :erro="hid.erro"
                :salvo="hid.salvo ? `Registrado ${horaDe(hid.salvo)}` : ''"
                :gravando="hid.gravando"
                :registrada="!!hid.salvo"
                @escolher="rascunharHidratacao"
                @confirmar="confirmarHidratacao"
              />
              <div v-if="escala" class="ecc">
                <Contador
                  :model-value="ecc.valor"
                  rotulo="Condição corporal"
                  :apoio="`Ideal: ${escala.idealMin} a ${escala.idealMax} de ${escala.maxScore}`"
                  :min="escala.minScore"
                  :max="escala.maxScore"
                  :passo="escala.step"
                  @update:model-value="mudarEcc"
                />
                <p v-if="ecc.limite" class="msg-limite" role="alert"><Icone nome="alert-octagon" :tamanho="20" /> {{ ecc.limite }}</p>
                <p v-else-if="ecc.erro" class="msg-aviso" role="alert"><Icone nome="alert-triangle" :tamanho="18" /> {{ ecc.erro }}</p>
                <p v-if="ecc.salvo" class="salvo"><Icone nome="check-circle" :tamanho="16" /> Registrado {{ horaDe(ecc.salvo) }}</p>
              </div>
              <p v-else class="apoio">Escala de condição corporal indisponível para esta espécie.</p>
            </div>
          </Cartao>
        </div>
      </div>

      <Cartao titulo="Anamnese">
        <FormularioAnamnese v-model:respostas="respostas" v-model:texto-livre="textoLivreAnamnese" :modelo="modeloAnamnese" />
      </Cartao>

      <Cartao titulo="Observações">
        <CampoArea v-model="observacoes" rotulo="Observações gerais e condutas" :linhas="4" :maxlength="2000" />
      </Cartao>

      <div v-if="alertasGerados.length" class="alertas-gerados" role="status">
        <h2 class="sr-only">Sinalizações geradas</h2>
        <FaixaAviso v-for="a in alertasGerados" :key="a.id" tom="atencao">
          <span>{{ a.summary }} <span class="regra">Regra {{ a.ruleCode }}</span></span>
        </FaixaAviso>
      </div>
    </template>

    <div v-if="encontro && animal" class="rodape-fixo">
      <p v-if="erroFinalizar" class="erro-final" role="alert">{{ erroFinalizar }}</p>
      <p id="fin-ajuda" class="ajuda-final" :class="{ bloqueio: !!motivoBloqueio }">{{ motivoBloqueio || 'Alertas são sinais de apoio: a conduta é sua.' }}</p>
      <div class="botoes">
        <BotaoPl variante="neutra" :tamanho="52" @click="cancelar">Cancelar</BotaoPl>
        <BotaoPl variante="primaria" :tamanho="52" icone="check-circle" :desabilitado="!!motivoBloqueio" :carregando="finalizando" aria-describedby="fin-ajuda" @click="finalizar">Finalizar atendimento</BotaoPl>
      </div>
    </div>

    <ModalDialogo v-if="confirmandoSaida" titulo="Sair do atendimento?" :contexto="textoSaida" @fechar="confirmandoSaida = false">
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" @click="confirmandoSaida = false">Continuar atendimento</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" @click="sair">Sair do atendimento</BotaoPl>
      </template>
    </ModalDialogo>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Cartao from '@/components/ui/Cartao.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import Contador from '@/components/ui/Contador.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import Icone from '@/components/ui/Icone.vue'
import LinhaAfericao, { type EstadoLinhaAfericao } from '@/components/atendimento/LinhaAfericao.vue'
import AvisoForaDaFaixa from '@/components/atendimento/AvisoForaDaFaixa.vue'
import ContadorBatidas, { type ModoContagem, type ResultadoContagem } from '@/components/atendimento/ContadorBatidas.vue'
import SeletorHidratacao, { type EscolhaHidratacao } from '@/components/atendimento/SeletorHidratacao.vue'
import FormularioAnamnese, { type RespostasAnamnese } from '@/components/atendimento/FormularioAnamnese.vue'
import { PAGINAS } from '@/data/paginas'
import { ProblemaApi, mensagemDeErro } from '@/services/api'
import { obterAnimal } from '@/services/animais'
import { abrirAtendimento, finalizarAtendimento, obterAtendimento, registrarAfericao, registrarAnamnese } from '@/services/registroClinico'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AnimalDetail } from '@/types/animal'
import type { AlertDto, EncounterDto, MeasurementContext, MeasurementCreateRequest, MeasurementDto, MeasurementType, ReferenciaAtendimento } from '@/types/clinico'
import type { EscalaEcc, ModeloAnamnese, ReferenciaHidratacao } from '@/types/catalogo'
import type { MigalhaUi, OpcaoUi } from '@/types/ui'
import {
  ROTULO_CONTEXTO,
  ROTULO_METODO_PESO,
  ROTULO_PADRAO_RESPIRATORIO,
  ROTULO_VIA_TEMPERATURA,
  deInputLocal,
  extrairLimiteRigido,
  detalhesDeSinais,
  extrairUuid,
  paraInputLocal,
  textoForaDaFaixa,
  textoReferencia,
  unidadeExibicao,
  type LimiteRigido,
} from '@/utils/afericao'
import { formatarHora, formatarIdade, formatarNumero, lerDecimal } from '@/utils/formatacao'
import { uuidV7 } from '@/utils/uuid'

interface ConfigLinha {
  tipo: MeasurementType
  nome: string
  unidade: string
  quantidade: string
  metodoPadrao: string | null
  inteiro: boolean
}

interface EstadoLinha {
  texto: string
  texto2: string
  salvo: MeasurementDto | null
  gravando: boolean
  limite: LimiteRigido | null
  erro: string
  metodo: string
  detalhesExtra: Record<string, unknown>
  idPendente: string | null
  rejeitado: number | null
  reaferindo: boolean
  notaErro: string
  notaSalvando: boolean
}

const CONFIGURACOES: ConfigLinha[] = [
  { tipo: 'TEMPERATURE', nome: 'Temperatura', unidade: 'degC', quantidade: 'TEMPERATURE', metodoPadrao: 'RECTAL', inteiro: false },
  { tipo: 'HEART_RATE', nome: 'Frequência cardíaca', unidade: 'bpm', quantidade: 'HEART_RATE', metodoPadrao: 'AUSCULTATION', inteiro: true },
  { tipo: 'RESPIRATORY_RATE', nome: 'Frequência respiratória', unidade: 'mpm', quantidade: 'RESPIRATORY_RATE', metodoPadrao: 'OBSERVATION', inteiro: true },
  { tipo: 'CRT', nome: 'TPC', unidade: 's', quantidade: 'CRT', metodoPadrao: null, inteiro: false },
  { tipo: 'WEIGHT', nome: 'Peso', unidade: 'kg', quantidade: 'WEIGHT', metodoPadrao: 'SCALE', inteiro: false },
]

const novaLinha = (metodo: string | null): EstadoLinha => ({
  texto: '',
  texto2: '',
  salvo: null,
  gravando: false,
  limite: null,
  erro: '',
  metodo: metodo ?? '',
  detalhesExtra: {},
  idPendente: null,
  rejeitado: null,
  reaferindo: false,
  notaErro: '',
  notaSalvando: false,
})

const opcoesDe = (mapa: Record<string, string>): OpcaoUi[] => Object.entries(mapa).map(([valor, rotulo]) => ({ valor, rotulo }))

/**
 * Novo atendimento no portal (telas.md §3.9, desenhos 1A, 1B e 1C), fluxo do contrato §7.1:
 * abre o atendimento (E2, id UUID v7 para reenvio idempotente; 409 `encounter-already-open` retoma o aberto),
 * grava cada aferição ao confirmar o campo (E4), registra a anamnese (E5) e finaliza (E6).
 * - Limite rígido (422): valor e sublinhado críticos, mensagem com o intervalo aceito, sugestão "Usar valor"; nada é gravado.
 * - Fora da faixa (201 com `referenceStatus` ABOVE/BELOW): linha âmbar e cartão de apoio com "Reaferir" e
 *   "Manter e anotar"; nunca bloqueia. O status vem do servidor, não de conta no cliente.
 * - Só o limite rígido não resolvido (ou atendimento vazio) desabilita "Finalizar".
 */
@Component({
  components: {
    CabecalhoPagina, Cartao, Carregando, EstadoErro, FaixaAviso, BotaoPl, CampoTexto, CampoSelect, CampoArea, Contador, ControleSegmentado,
    ModalDialogo, Icone, LinhaAfericao, AvisoForaDaFaixa, ContadorBatidas, SeletorHidratacao, FormularioAnamnese,
  },
})
export default class NovoAtendimentoView extends Vue {
  readonly titulo: string = PAGINAS.novoAtendimento.titulo
  readonly configuracoes = CONFIGURACOES
  readonly sessao = SessaoStore.instancia
  readonly catalogo = CatalogoStore.instancia

  animal: AnimalDetail | null = null
  encontro: EncounterDto | null = null
  carregandoTela = true
  erroTela = ''
  correlacaoErro: string | null = null
  retomado = false

  eventoLocal = paraInputLocal()
  contexto: MeasurementContext = 'REST'
  padraoRespiratorio = ''
  contando: ModoContagem | null = null

  dados: Record<string, EstadoLinha> = Object.fromEntries(CONFIGURACOES.map((c) => [c.tipo, novaLinha(c.metodoPadrao)]))
  pa: EstadoLinha = novaLinha('DOPPLER')
  /** `rascunho`: avaliação composta na tela e ainda não confirmada (nada foi gravado). `idPendente` evita duplicar no reenvio. */
  hid = { salvo: null as MeasurementDto | null, limite: '', erro: '', rascunho: null as EscolhaHidratacao | null, gravando: false, idPendente: null as string | null }
  ecc = { valor: null as number | null, salvo: null as MeasurementDto | null, limite: '', erro: '' }
  private temporizadorEcc: ReturnType<typeof setTimeout> | null = null

  respostas: RespostasAnamnese = {}
  textoLivreAnamnese = ''
  anamneseGravada = false
  observacoes = ''

  alertasGerados: AlertDto[] = []
  erroEvento = ''
  erroFinalizar = ''
  finalizando = false
  confirmandoSaida = false

  readonly opcoesContexto: OpcaoUi[] = opcoesDe(ROTULO_CONTEXTO)
  readonly opcoesVia: OpcaoUi[] = opcoesDe(ROTULO_VIA_TEMPERATURA)
  readonly opcoesMetodoPeso: OpcaoUi[] = ['SCALE', 'WEIGHT_TAPE', 'VISUAL_ESTIMATE'].map((v) => ({ valor: v, rotulo: ROTULO_METODO_PESO[v] }))
  readonly opcoesPadraoRespiratorio: OpcaoUi[] = opcoesDe(ROTULO_PADRAO_RESPIRATORIO)
  readonly opcoesMetodoPa: OpcaoUi[] = [
    { valor: 'DOPPLER', rotulo: 'Doppler' },
    { valor: 'OSCILLOMETRIC', rotulo: 'Oscilométrico' },
  ]

  get animalId(): string {
    return String(this.$route.params.id ?? '')
  }

  get subtitulo(): string {
    const a = this.animal
    if (!a) return ''
    const raca = a.breed?.name ?? (a.breedKind === 'UNDEFINED' ? 'SRD' : a.species.name)
    const sexo = a.sex === 'MALE' ? 'Macho' : a.sex === 'FEMALE' ? 'Fêmea' : 'Sexo indefinido'
    return `${a.name} · ${raca} · ${formatarIdade(a.ageMonths)} · ${sexo} — ${this.sessao.nome} · ${a.address.name}`
  }

  get migalhas(): MigalhaUi[] {
    return [{ rotulo: 'Animais', para: '/animais' }, { rotulo: this.animal?.name ?? 'Animal', para: `/animais/${this.animalId}` }, { rotulo: 'Novo atendimento' }]
  }

  get escala(): EscalaEcc | null {
    return this.animal ? this.catalogo.escalaEcc(this.animal.species.id) : null
  }
  get modeloAnamnese(): ModeloAnamnese | null {
    return this.animal ? this.catalogo.modeloAnamnese(this.animal.species.id) : null
  }
  get faixasHidratacao(): ReferenciaHidratacao[] {
    return this.catalogo.dados?.hydrationReferences ?? []
  }

  get temLimiteAberto(): boolean {
    return Object.values(this.dados).some((l) => l.limite !== null) || this.pa.limite !== null || !!this.hid.limite || !!this.ecc.limite
  }
  get temAlgumRegistro(): boolean {
    const gravou = Object.values(this.dados).some((l) => l.salvo) || !!this.pa.salvo || !!this.hid.salvo || !!this.ecc.salvo || (this.encontro?.measurements.length ?? 0) > 0 || !!this.encontro?.anamnesis
    const digitou = Object.values(this.dados).some((l) => lerDecimal(l.texto) !== null)
    return gravou || digitou || !!this.hid.rascunho || Object.keys(this.respostas).length > 0 || this.textoLivreAnamnese.trim() !== '' || this.observacoes.trim() !== ''
  }
  get gravandoAlgo(): boolean {
    return Object.values(this.dados).some((l) => l.gravando) || this.pa.gravando || this.hid.gravando
  }
  /** Mensagem do motivo de "Finalizar" estar desabilitado (ligada por `aria-describedby`). */
  get motivoBloqueio(): string {
    if (this.temLimiteAberto) return 'Corrija o valor impossível indicado acima para finalizar.'
    if (!this.temAlgumRegistro) return 'Registre ao menos uma aferição, anamnese ou observação para finalizar.'
    return ''
  }
  get temTextoDigitado(): boolean {
    return Object.values(this.dados).some((l) => l.texto.trim() !== '') || !!this.hid.rascunho || Object.keys(this.respostas).length > 0 || this.observacoes.trim() !== ''
  }
  get jaGravouAlgo(): boolean {
    return Object.values(this.dados).some((l) => l.salvo) || !!this.pa.salvo || !!this.hid.salvo || !!this.ecc.salvo || (this.encontro?.measurements.length ?? 0) > 0
  }
  get textoSaida(): string {
    return this.jaGravouAlgo
      ? 'O atendimento continua aberto e as aferições já gravadas ficam registradas. Você pode retomá-lo depois.'
      : 'Os dados digitados nesta tela serão perdidos.'
  }

  async mounted(): Promise<void> {
    await this.iniciar()
  }

  beforeUnmount(): void {
    if (this.temporizadorEcc) clearTimeout(this.temporizadorEcc)
  }

  async iniciar(): Promise<void> {
    this.carregandoTela = true
    this.erroTela = ''
    this.correlacaoErro = null
    try {
      const [animal] = await Promise.all([obterAnimal(this.animalId), this.catalogo.carregar()])
      this.animal = animal
      this.encontro = await this.abrirOuRetomar()
      this.carregarGravadas(this.encontro)
    } catch (e) {
      this.erroTela = mensagemDeErro(e)
      this.correlacaoErro = e instanceof ProblemaApi ? e.correlationId : null
    } finally {
      this.carregandoTela = false
    }
  }

  private async abrirOuRetomar(): Promise<EncounterDto> {
    try {
      return await abrirAtendimento({ id: uuidV7(), animalId: this.animalId, startedAt: new Date().toISOString() })
    } catch (e) {
      if (e instanceof ProblemaApi && e.slug === 'encounter-already-open') {
        const id = extrairUuid(e.detalhe)
        if (id) {
          this.retomado = true
          return await obterAtendimento(id)
        }
      }
      throw e
    }
  }

  /** Atendimento retomado: marca nas linhas as aferições vigentes mais recentes. */
  private carregarGravadas(e: EncounterDto): void {
    this.alertasGerados = [...e.alerts]
    const porTipo = new Map<MeasurementType, MeasurementDto>()
    for (const m of [...e.measurements].sort((a, b) => a.authorship.recordedAt.localeCompare(b.authorship.recordedAt))) porTipo.set(m.type, m)
    for (const c of CONFIGURACOES) {
      const m = porTipo.get(c.tipo)
      if (!m) continue
      this.dados[c.tipo].salvo = m
      this.dados[c.tipo].texto = m.numericValue === null ? '' : formatarNumero(m.numericValue)
      if (m.method) this.dados[c.tipo].metodo = m.method
    }
    const h = porTipo.get('HYDRATION')
    if (h) this.hid.salvo = h
    const b = porTipo.get('BCS')
    if (b) {
      this.ecc.salvo = b
      this.ecc.valor = b.numericValue
    }
    if (e.anamnesis) this.anamneseGravada = true
  }

  // ------------------------------------------------------------ apresentação das linhas

  unidadeDe(u: string): string {
    return unidadeExibicao(u)
  }

  referenciaDeConfig(c: ConfigLinha): ReferenciaAtendimento | null {
    const lista = (this.encontro?.references ?? []).filter((r) => r.quantity === c.quantidade)
    if (lista.length === 0) return null
    if (c.tipo === 'TEMPERATURE') {
      const via = this.dados.TEMPERATURE.metodo
      return lista.find((r) => r.temperatureRoute === via) ?? lista.find((r) => r.temperatureRoute === null) ?? lista[0]
    }
    return lista[0]
  }

  referenciaTexto(c: ConfigLinha): string {
    const r = this.referenciaDeConfig(c)
    return r ? textoReferencia(r, r.basis === 'BREED_WEIGHT' ? 'ref. da raça' : 'ref.') : ''
  }

  estadoDe(tipo: string): EstadoLinhaAfericao {
    const l = this.dados[tipo]
    if (l.limite) return 'erro'
    if (this.contando && l.texto.trim() === '' && ((this.contando === 'FC' && tipo === 'HEART_RATE') || (this.contando === 'FR' && tipo === 'RESPIRATORY_RATE'))) return 'contando'
    if (l.salvo && !l.reaferindo) return l.salvo.referenceStatus === 'ABOVE' || l.salvo.referenceStatus === 'BELOW' ? 'fora' : 'gravado'
    return 'vazio'
  }

  foraDaFaixaTexto(tipo: string): string {
    const l = this.dados[tipo]
    if (!l.salvo || l.reaferindo || l.limite) return ''
    const c = CONFIGURACOES.find((x) => x.tipo === tipo) as ConfigLinha
    return textoForaDaFaixa(l.salvo.referenceStatus, l.salvo.reference ?? this.referenciaDeConfig(c)) ?? ''
  }

  avisoInformativo(tipo: string): string {
    const l = this.dados[tipo]
    return l.salvo && !l.reaferindo && l.salvo.referenceStatus === 'NOT_COMPARABLE' ? 'Via não comparável com a faixa de referência.' : ''
  }

  mostrarAviso(tipo: string): boolean {
    const l = this.dados[tipo]
    return !!l.salvo && !l.reaferindo && !l.limite && !l.salvo.note && (l.salvo.referenceStatus === 'ABOVE' || l.salvo.referenceStatus === 'BELOW')
  }

  horaDe(m: MeasurementDto): string {
    return formatarHora(m.authorship.recordedAt)
  }

  salvoEmTexto(tipo: string): string {
    const l = this.dados[tipo]
    if (!l.salvo || l.reaferindo) return ''
    return `Registrado ${this.horaDe(l.salvo)}${l.salvo.note ? ' · com anotação' : ''}`
  }

  // ------------------------------------------------------------ gravação

  mudarTexto(tipo: string, texto: string): void {
    const l = this.dados[tipo]
    l.texto = texto
    l.limite = null
    l.erro = ''
    l.idPendente = null
    l.rejeitado = null
  }

  private eventoIso(): string | null {
    const iso = deInputLocal(this.eventoLocal)
    this.erroEvento = iso ? '' : 'Informe a data e a hora do evento.'
    return iso
  }

  private montarRequisicao(c: ConfigLinha, valor: number, nota?: string): MeasurementCreateRequest | null {
    const eventAt = this.eventoIso()
    if (!eventAt) return null
    const l = this.dados[c.tipo]
    const detalhes: Record<string, unknown> = { ...l.detalhesExtra }
    if (c.tipo === 'RESPIRATORY_RATE' && this.padraoRespiratorio) detalhes.respiratoryPattern = this.padraoRespiratorio
    l.idPendente ??= uuidV7()
    return {
      id: l.idPendente,
      type: c.tipo,
      numericValue: valor,
      unit: c.unidade,
      ...(c.metodoPadrao ? { method: l.metodo || c.metodoPadrao } : {}),
      details: detalhes,
      ...(nota ? { note: nota } : {}),
      context: this.contexto,
      eventAt,
    }
  }

  async confirmarLinha(tipo: string): Promise<void> {
    const c = CONFIGURACOES.find((x) => x.tipo === tipo) as ConfigLinha
    const l = this.dados[tipo]
    if (l.gravando || l.texto.trim() === '') return
    const valor = lerDecimal(l.texto)
    if (valor === null) {
      l.erro = 'Informe um número, com vírgula ou ponto.'
      return
    }
    if (l.rejeitado === valor) return
    if (l.salvo && !l.reaferindo && l.salvo.numericValue === valor) return
    await this.enviarLinha(c, valor)
  }

  private async enviarLinha(c: ConfigLinha, valor: number, nota?: string): Promise<boolean> {
    if (!this.encontro) return false
    const l = this.dados[c.tipo]
    const corpo = this.montarRequisicao(c, valor, nota)
    if (!corpo) return false
    l.gravando = true
    l.erro = ''
    l.limite = null
    try {
      const r = await registrarAfericao(this.encontro.id, corpo)
      l.salvo = r.measurement
      l.reaferindo = false
      l.idPendente = null
      l.detalhesExtra = {}
      l.rejeitado = null
      this.acumularAlertas(r.alerts)
      return true
    } catch (e) {
      const limite = extrairLimiteRigido(e)
      if (limite) {
        l.limite = limite
        l.rejeitado = valor
        l.idPendente = null
      } else {
        l.erro = mensagemDeErro(e)
      }
      return false
    } finally {
      l.gravando = false
    }
  }

  async usarSugestao(tipo: string): Promise<void> {
    const l = this.dados[tipo]
    const s = l.limite?.sugestao
    if (s === null || s === undefined) return
    l.texto = formatarNumero(s)
    l.limite = null
    l.rejeitado = null
    await this.confirmarLinha(tipo)
  }

  reaferir(tipo: string): void {
    const l = this.dados[tipo]
    l.reaferindo = true
    l.texto = ''
    l.rejeitado = null
    void this.$nextTick(() => document.getElementById(`af-${tipo}-valor`)?.focus())
  }

  async manterEAnotar(tipo: string, nota: string): Promise<void> {
    const c = CONFIGURACOES.find((x) => x.tipo === tipo) as ConfigLinha
    const l = this.dados[tipo]
    if (!l.salvo || l.salvo.numericValue === null) return
    l.notaSalvando = true
    l.notaErro = ''
    // Contrato §7.1: "Manter e anotar" reenvia a mesma aferição com `note` (as duas ficam no histórico).
    l.idPendente = null
    const ok = await this.enviarLinha(c, l.salvo.numericValue, nota)
    l.notaSalvando = false
    if (!ok) l.notaErro = l.erro || l.limite?.mensagem || 'Não foi possível gravar a anotação.'
  }

  usarContagem(r: ResultadoContagem): void {
    const tipo = r.modo === 'FC' ? 'HEART_RATE' : 'RESPIRATORY_RATE'
    const l = this.dados[tipo]
    l.texto = String(r.valor)
    // countSeconds = tempo efetivamente contado (REV-01), não a janela escolhida.
    l.detalhesExtra = { countSeconds: r.segundos, rawCount: r.toques }
    l.limite = null
    l.rejeitado = null
    l.idPendente = null
    void this.confirmarLinha(tipo)
  }

  private acumularAlertas(novos: AlertDto[]): void {
    for (const a of novos) if (!this.alertasGerados.some((x) => x.id === a.id)) this.alertasGerados.push(a)
  }

  // pressão arterial (campo composto: só grava no botão)

  async registrarPa(): Promise<void> {
    if (!this.encontro || this.pa.gravando) return
    const sistolica = lerDecimal(this.pa.texto)
    if (sistolica === null) {
      this.pa.erro = 'Informe a pressão sistólica.'
      return
    }
    const diastolica = this.pa.texto2.trim() === '' ? null : lerDecimal(this.pa.texto2)
    if (this.pa.texto2.trim() !== '' && diastolica === null) {
      this.pa.erro = 'A pressão diastólica precisa ser um número.'
      return
    }
    const eventAt = this.eventoIso()
    if (!eventAt) return
    this.pa.gravando = true
    this.pa.erro = ''
    this.pa.limite = null
    try {
      this.pa.idPendente ??= uuidV7()
      const r = await registrarAfericao(this.encontro.id, {
        id: this.pa.idPendente,
        type: 'BLOOD_PRESSURE',
        unit: 'mmHg',
        method: this.pa.metodo,
        details: { readings: [{ systolic: sistolica, ...(diastolica !== null ? { diastolic: diastolica } : {}) }], site: 'LIMB' },
        context: this.contexto,
        eventAt,
      })
      this.pa.salvo = r.measurement
      this.pa.idPendente = null
      this.acumularAlertas(r.alerts)
    } catch (e) {
      const limite = extrairLimiteRigido(e)
      if (limite) this.pa.limite = limite
      else this.pa.erro = mensagemDeErro(e)
      this.pa.idPendente = null
    } finally {
      this.pa.gravando = false
    }
  }

  usarSugestaoPa(): void {
    const s = this.pa.limite?.sugestao
    if (s === null || s === undefined) return
    this.pa.texto = formatarNumero(s)
    this.pa.limite = null
    void this.registrarPa()
  }

  // hidratação e ECC

  /** Rascunho local da hidratação (REV-02/R-03): não grava nada; só guarda para confirmar ou salvar ao finalizar. */
  rascunharHidratacao(e: EscolhaHidratacao | null): void {
    this.hid.rascunho = e
    this.hid.limite = ''
    this.hid.erro = ''
  }

  /** Uma única aferição por avaliação, só na confirmação. Só os sinais marcados vão em `details`. */
  async confirmarHidratacao(e: EscolhaHidratacao): Promise<boolean> {
    if (!this.encontro || this.hid.salvo || this.hid.gravando) return !!this.hid.salvo
    const eventAt = this.eventoIso()
    if (!eventAt) return false
    this.hid.limite = ''
    this.hid.erro = ''
    this.hid.gravando = true
    try {
      this.hid.idPendente ??= uuidV7()
      const r = await registrarAfericao(this.encontro.id, {
        id: this.hid.idPendente,
        type: 'HYDRATION',
        numericValue: e.percentual,
        unit: 'percent',
        details: detalhesDeSinais(e.sinais),
        context: this.contexto,
        eventAt,
      })
      this.hid.salvo = r.measurement
      this.hid.idPendente = null
      this.acumularAlertas(r.alerts)
      return true
    } catch (err) {
      const limite = extrairLimiteRigido(err)
      if (limite) {
        this.hid.limite = limite.mensagem
        this.hid.idPendente = null
      } else {
        this.hid.erro = mensagemDeErro(err)
      }
      return false
    } finally {
      this.hid.gravando = false
    }
  }

  mudarEcc(valor: number): void {
    this.ecc.valor = valor
    this.ecc.limite = ''
    this.ecc.erro = ''
    if (this.temporizadorEcc) clearTimeout(this.temporizadorEcc)
    // Espera o veterinário parar de tocar no stepper antes de gravar (cada gravação é uma aferição imutável).
    this.temporizadorEcc = setTimeout(() => void this.gravarEcc(), 700)
  }

  private async gravarEcc(): Promise<void> {
    this.temporizadorEcc = null
    const esc = this.escala
    if (!this.encontro || !esc || this.ecc.valor === null) return
    if (this.ecc.salvo?.numericValue === this.ecc.valor) return
    const eventAt = this.eventoIso()
    if (!eventAt) return
    try {
      const r = await registrarAfericao(this.encontro.id, {
        id: uuidV7(),
        type: 'BCS',
        numericValue: this.ecc.valor,
        unit: 'score',
        details: { bcsScaleCode: esc.code, scaleMax: esc.maxScore },
        context: this.contexto,
        eventAt,
      })
      this.ecc.salvo = r.measurement
      this.acumularAlertas(r.alerts)
    } catch (err) {
      const limite = extrairLimiteRigido(err)
      if (limite) this.ecc.limite = limite.mensagem
      else this.ecc.erro = mensagemDeErro(err)
    }
  }

  // ------------------------------------------------------------ finalizar e sair

  private respostasLimpas(): RespostasAnamnese {
    return this.respostas
  }

  async finalizar(): Promise<void> {
    if (this.motivoBloqueio || this.finalizando || !this.encontro) return
    this.finalizando = true
    this.erroFinalizar = ''
    try {
      if (this.temporizadorEcc) {
        clearTimeout(this.temporizadorEcc)
        await this.gravarEcc()
      }
      // Hidratação composta e não confirmada: grava uma única aferição ao salvar o atendimento.
      if (this.hid.rascunho && !this.hid.salvo && !(await this.confirmarHidratacao(this.hid.rascunho))) {
        this.erroFinalizar = this.hid.limite ? 'Há um valor impossível a corrigir antes de finalizar.' : 'Não foi possível registrar a hidratação. Confirme-a ou limpe a escolha antes de finalizar.'
        return
      }
      for (const c of CONFIGURACOES) {
        if (this.dados[c.tipo].texto.trim() !== '') await this.confirmarLinha(c.tipo)
      }
      if (this.temLimiteAberto || this.gravandoAlgo) {
        this.erroFinalizar = 'Há um valor impossível a corrigir antes de finalizar.'
        return
      }
      const temAnamnese = Object.keys(this.respostas).length > 0 || this.textoLivreAnamnese.trim() !== ''
      if (temAnamnese && !this.anamneseGravada && this.modeloAnamnese) {
        const eventAt = this.eventoIso()
        if (!eventAt) return
        try {
          await registrarAnamnese(this.encontro.id, {
            id: uuidV7(),
            templateId: this.modeloAnamnese.id,
            answers: this.respostasLimpas(),
            ...(this.textoLivreAnamnese.trim() ? { freeText: this.textoLivreAnamnese.trim() } : {}),
            eventAt,
          })
          this.anamneseGravada = true
        } catch (e) {
          if (e instanceof ProblemaApi && e.slug === 'anamnesis-already-recorded') this.anamneseGravada = true
          else throw e
        }
      }
      await finalizarAtendimento(this.encontro.id, this.observacoes.trim() ? { notes: this.observacoes.trim() } : {})
      LayoutStore.instancia.mostrarAviso('Atendimento salvo.')
      await this.$router.push({ path: `/animais/${this.animalId}`, query: { aba: 'historico' } })
    } catch (e) {
      this.erroFinalizar = mensagemDeErro(e)
    } finally {
      this.finalizando = false
    }
  }

  cancelar(): void {
    if (this.temTextoDigitado || this.jaGravouAlgo) this.confirmandoSaida = true
    else void this.sair()
  }

  async sair(): Promise<void> {
    this.confirmandoSaida = false
    await this.$router.push(`/animais/${this.animalId}`)
  }
}
</script>

<style scoped>
.com-rodape { padding-bottom: 150px; }
.dados-gerais { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 16px; padding-bottom: 8px; }
.grade { display: grid; grid-template-columns: 1fr; gap: var(--grid-gap); align-items: start; }
@media (min-width: 1200px) { .grade { grid-template-columns: minmax(0, 1.4fr) minmax(0, 1fr); } }
.coluna { display: flex; flex-direction: column; gap: var(--grid-gap); min-width: 0; }
.linhas { display: flex; flex-direction: column; gap: 4px; padding-bottom: 8px; }
.pa { display: flex; flex-direction: column; gap: 12px; padding-bottom: 12px; }
.avaliacao { display: flex; flex-direction: column; gap: 24px; padding-bottom: 12px; }
.ecc { display: flex; flex-direction: column; gap: 8px; }
.msg-limite { display: flex; gap: 8px; align-items: flex-start; font-weight: 700; color: var(--color-critical); }
.msg-aviso { display: flex; gap: 8px; align-items: flex-start; font-size: 14px; font-weight: 700; color: var(--color-warning); }
.salvo { display: flex; align-items: center; gap: 6px; font-size: var(--fs-small); color: var(--color-pine-dark); }
.alertas-gerados { display: flex; flex-direction: column; gap: 8px; }
.regra { font-weight: 400; font-size: var(--fs-small); margin-left: 6px; }
.rodape-fixo {
  position: fixed; left: var(--sidebar-width); right: 0; bottom: 0; z-index: 5; display: flex; flex-direction: column; gap: 8px; align-items: flex-end;
  padding: 12px 48px 16px; background: var(--color-ground); box-shadow: 0 -1px 0 var(--color-line);
}
.botoes { display: flex; gap: 10px; }
.ajuda-final { font-size: var(--fs-small); color: var(--color-ink-3); }
.ajuda-final.bloqueio { color: var(--color-critical); font-weight: 700; }
.erro-final { font-size: 14px; font-weight: 700; color: var(--color-critical); }
@media (max-width: 899px) {
  .rodape-fixo { left: 0; padding: 12px 16px 16px; align-items: stretch; }
  .botoes { display: grid; grid-template-columns: 1fr 1.4fr; }
}
</style>
