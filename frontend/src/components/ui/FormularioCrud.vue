<template>
  <PainelLateral v-if="modo === 'painel'" :titulo="titulo" :contexto="contexto" :permite-fechar="!salvando" @fechar="pedirCancelar">
    <form :id="idForm" class="formulario" novalidate @submit.prevent="salvar">
      <slot name="topo" />
      <FaixaAviso v-if="erroGeral" tom="critico"><span>{{ erroGeral }}</span></FaixaAviso>
      <div v-if="resumo.length" class="resumo" role="alert">
        <p>Corrija {{ resumo.length }} {{ resumo.length === 1 ? 'campo' : 'campos' }} para salvar.</p>
        <ul><li v-for="r in resumo" :key="r.chave"><a :href="`#${idDe(r.chave)}`" @click.prevent="focarCampo(r.chave)">{{ r.rotulo }}: {{ r.mensagem }}</a></li></ul>
      </div>
      <fieldset v-for="(s, i) in secoes" :key="i" class="secao">
        <legend v-if="s.titulo" class="titulo-secao">{{ s.titulo }}</legend>
        <div v-for="c in s.campos" :key="c.chave" class="linha-campo">
          <slot :name="`campo-${c.chave}`" :campo="c" :valor="modelValue[c.chave]" :erro="erroDe(c.chave)" :atualizar="(v: unknown) => atualizar(c.chave, v)">
            <CampoCrudItem :campo="c" :valor="modelValue[c.chave]" :erro="erroDe(c.chave)" :id-campo="idDe(c.chave)" @alterar="(v: unknown) => atualizar(c.chave, v)" />
          </slot>
        </div>
      </fieldset>
      <slot name="extra" />
    </form>
    <template #rodape>
      <BotaoPl variante="neutra" :tamanho="52" :desabilitado="salvando" @click="pedirCancelar">Cancelar</BotaoPl>
      <BotaoPl variante="primaria" :tamanho="52" :carregando="salvando" @click="salvar">{{ rotuloSalvar }}</BotaoPl>
    </template>
    <ModalDialogo v-if="confirmandoSaida" titulo="Descartar alterações?" contexto="Os dados digitados serão perdidos." @fechar="confirmandoSaida = false">
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" @click="confirmandoSaida = false">Continuar editando</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" @click="descartar">Descartar alterações</BotaoPl>
      </template>
    </ModalDialogo>
  </PainelLateral>

  <div v-else class="pagina">
    <Cartao class="cartao-form">
      <h2 v-if="titulo" class="titulo-pagina">{{ titulo }}</h2>
      <form :id="idForm" class="formulario" novalidate @submit.prevent="salvar">
        <slot name="topo" />
        <FaixaAviso v-if="erroGeral" tom="critico"><span>{{ erroGeral }}</span></FaixaAviso>
        <div v-if="resumo.length" class="resumo" role="alert">
          <p>Corrija {{ resumo.length }} {{ resumo.length === 1 ? 'campo' : 'campos' }} para salvar.</p>
          <ul><li v-for="r in resumo" :key="r.chave"><a :href="`#${idDe(r.chave)}`" @click.prevent="focarCampo(r.chave)">{{ r.rotulo }}: {{ r.mensagem }}</a></li></ul>
        </div>
        <fieldset v-for="(s, i) in secoes" :key="i" class="secao">
          <legend v-if="s.titulo" class="titulo-secao grande">{{ s.titulo }}</legend>
          <div v-for="c in s.campos" :key="c.chave" class="linha-campo">
            <slot :name="`campo-${c.chave}`" :campo="c" :valor="modelValue[c.chave]" :erro="erroDe(c.chave)" :atualizar="(v: unknown) => atualizar(c.chave, v)">
              <CampoCrudItem :campo="c" :valor="modelValue[c.chave]" :erro="erroDe(c.chave)" :id-campo="idDe(c.chave)" @alterar="(v: unknown) => atualizar(c.chave, v)" />
            </slot>
          </div>
        </fieldset>
        <slot name="extra" />
      </form>
    </Cartao>
    <div class="barra-acoes">
      <BotaoPl variante="neutra" :tamanho="48" :desabilitado="salvando" @click="pedirCancelar">Cancelar</BotaoPl>
      <BotaoPl variante="primaria" :tamanho="48" :carregando="salvando" @click="salvar">{{ rotuloSalvar }}</BotaoPl>
    </div>
    <ModalDialogo v-if="confirmandoSaida" titulo="Descartar alterações?" contexto="Os dados digitados serão perdidos." @fechar="confirmandoSaida = false">
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" @click="confirmandoSaida = false">Continuar editando</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" @click="descartar">Descartar alterações</BotaoPl>
      </template>
    </ModalDialogo>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from './BotaoPl.vue'
import CampoCrudItem from './CampoCrudItem.vue'
import Cartao from './Cartao.vue'
import FaixaAviso from './FaixaAviso.vue'
import ModalDialogo from './ModalDialogo.vue'
import PainelLateral from './PainelLateral.vue'
import type { FieldError } from '@/types/api'
import type { CampoCrud, SecaoCrud } from '@/types/ui'
import { novoId } from '@/utils/ids'

/**
 * Formulário do padrão CRUD (telas.md §3.14), configurado por `secoes` (SecaoCrud[] com CampoCrud[]).
 * - `modo="painel"`: drawer de 560 px (renderize com `v-if`); `modo="pagina"`: cartão em página inteira com barra de ações.
 * - v-model é o objeto da entidade (o componente emite uma cópia a cada alteração; campos 'numero' viram number,
 *   'sim-nao' viram boolean | null).
 * - `erros`: `Problem.errors` da API; cada erro vai ao campo de mesmo `field` e entra no resumo
 *   "Corrija N campos para salvar." com links. `erroGeral` mostra uma faixa (ex.: 409 field-conflict).
 * - Alterações não salvas: Cancelar/Esc/scrim pedem confirmação "Descartar alterações?".
 * - Eventos: `update:modelValue`, `salvar`, `cancelar`. Slots: `campo-<chave>` (campo customizado com
 *   `{campo, valor, erro, atualizar}`), `topo`, `extra`.
 * - `redefinirBase()` (via ref) marca o estado atual como salvo.
 */
@Component({
  components: { BotaoPl, CampoCrudItem, Cartao, FaixaAviso, ModalDialogo, PainelLateral },
  emits: ['update:modelValue', 'salvar', 'cancelar'],
})
export default class FormularioCrud extends Vue {
  @Prop({ required: true }) readonly modelValue!: Record<string, unknown>
  @Prop({ required: true }) readonly secoes!: SecaoCrud[]
  @Prop({ default: '' }) readonly titulo!: string
  @Prop({ default: '' }) readonly contexto!: string
  @Prop({ default: 'painel' }) readonly modo!: 'painel' | 'pagina'
  @Prop({ default: () => [] }) readonly erros!: FieldError[]
  @Prop({ default: '' }) readonly erroGeral!: string
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: 'Salvar' }) readonly rotuloSalvar!: string

  readonly uid = novoId('crud')
  readonly idForm = novoId('form')
  confirmandoSaida = false
  private base = ''

  created(): void {
    this.base = JSON.stringify(this.modelValue)
  }

  get sujo(): boolean {
    return JSON.stringify(this.modelValue) !== this.base
  }
  get todosCampos(): CampoCrud[] {
    return this.secoes.flatMap((s) => s.campos)
  }
  get resumo(): { chave: string; rotulo: string; mensagem: string }[] {
    const saida: { chave: string; rotulo: string; mensagem: string }[] = []
    for (const c of this.todosCampos) {
      const m = this.erroDe(c.chave)
      if (m) saida.push({ chave: c.chave, rotulo: c.rotulo, mensagem: m })
    }
    return saida
  }

  idDe(chave: string): string {
    return `${this.uid}-${chave.replace(/[^a-zA-Z0-9_-]/g, '-')}`
  }
  erroDe(chave: string): string {
    return this.erros.find((e) => e.field === chave)?.message ?? ''
  }
  focarCampo(chave: string): void {
    document.getElementById(this.idDe(chave))?.focus()
  }

  atualizar(chave: string, valor: unknown): void {
    this.$emit('update:modelValue', { ...this.modelValue, [chave]: valor })
  }

  salvar(): void {
    if (!this.salvando) this.$emit('salvar')
  }
  pedirCancelar(): void {
    if (this.salvando) return
    if (this.sujo) this.confirmandoSaida = true
    else this.$emit('cancelar')
  }
  descartar(): void {
    this.confirmandoSaida = false
    this.$emit('cancelar')
  }
  redefinirBase(): void {
    this.base = JSON.stringify(this.modelValue)
  }
}
</script>

<style scoped>
.formulario { display: flex; flex-direction: column; gap: 24px; }
.secao { border: 0; margin: 0; padding: 0; min-width: 0; display: flex; flex-direction: column; gap: 16px; }
.titulo-secao { padding: 0; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 20px; letter-spacing: var(--display-tracking); margin-bottom: 4px; }
.titulo-secao.grande { font-size: var(--fs-h2); }
.titulo-pagina { margin-bottom: 20px; }
.resumo { padding: 14px 18px; border-radius: 20px; background: var(--color-critical-bg); color: var(--color-critical); font-size: 15px; }
.resumo p { font-weight: 700; }
.resumo ul { margin: 6px 0 0; padding-left: 20px; }
.resumo a { color: var(--color-critical); }
.pagina { display: flex; flex-direction: column; gap: 20px; max-width: 720px; }
.barra-acoes { position: sticky; bottom: 0; display: flex; justify-content: flex-end; gap: 10px; padding: 14px 0; background: var(--color-ground); }
@media (max-width: 899px) { .barra-acoes > * { flex: 1; } }
</style>
