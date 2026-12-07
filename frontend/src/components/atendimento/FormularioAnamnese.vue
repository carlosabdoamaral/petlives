<template>
  <div class="anamnese">
    <p v-if="!modelo" class="apoio">Nenhum modelo de anamnese disponível nos catálogos.</p>
    <template v-else>
      <details v-for="(s, i) in modelo.sections" :key="s.code" class="secao" :open="i === 0">
        <summary>{{ s.title }}<span v-if="preenchidos(s.code) > 0" class="contagem"> · {{ preenchidos(s.code) }} preenchido(s)</span></summary>
        <div class="campos">
          <template v-for="c in s.fields" :key="c.code">
            <CampoSelect
              v-if="c.type === 'SELECT'"
              :model-value="textoDe(s.code, c.code)"
              :rotulo="c.label"
              :opcoes="opcoesDe(c.options)"
              placeholder="Não informado"
              @update:model-value="definir(s.code, c.code, $event)"
            />
            <fieldset v-else-if="c.type === 'MULTISELECT'" class="multi">
              <legend>{{ c.label }}</legend>
              <label v-for="o in c.options ?? []" :key="o" class="opcao-multi">
                <input type="checkbox" :checked="listaDe(s.code, c.code).includes(o)" @change="alternar(s.code, c.code, o, ($event.target as HTMLInputElement).checked)" />
                <span>{{ o }}</span>
              </label>
            </fieldset>
            <div v-else-if="c.type === 'BOOLEAN'" class="booleano">
              <span :id="`${uid}-${s.code}-${c.code}`" class="rotulo-bool">{{ c.label }}</span>
              <ControleSegmentado :model-value="booleanoDe(s.code, c.code)" :opcoes="OPCOES_BOOL" :rotulo="c.label" :compacto="true" @update:model-value="definirBool(s.code, c.code, $event)" />
            </div>
            <CampoTexto
              v-else-if="c.type === 'NUMBER'"
              :model-value="textoDe(s.code, c.code)"
              :rotulo="c.label"
              inputmode="decimal"
              @update:model-value="definirNumero(s.code, c.code, String($event))"
            />
            <CampoTexto v-else :model-value="textoDe(s.code, c.code)" :rotulo="c.label" :maxlength="500" @update:model-value="definir(s.code, c.code, String($event))" />
          </template>
        </div>
      </details>
    </template>
    <CampoArea :model-value="textoLivre" rotulo="Texto livre da anamnese" :linhas="3" @update:model-value="$emit('update:textoLivre', String($event ?? ''))" />
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import type { ModeloAnamnese } from '@/types/catalogo'
import type { OpcaoUi } from '@/types/ui'
import { lerDecimal } from '@/utils/formatacao'
import { novoId } from '@/utils/ids'

export type RespostasAnamnese = Record<string, Record<string, unknown>>

/**
 * Formulário estruturado da anamnese, gerado do modelo do catálogo (`anamnesisTemplates`): seções recolhíveis com
 * campos de texto, seleção, múltipla escolha, número e sim/não. Só emite respostas preenchidas
 * (`update:respostas`), no formato `{ seção: { campo: valor } }` do contrato (§7.1 E5).
 */
@Component({ components: { CampoSelect, CampoTexto, CampoArea, ControleSegmentado }, emits: ['update:respostas', 'update:textoLivre'] })
export default class FormularioAnamnese extends Vue {
  @Prop({ default: null }) readonly modelo!: ModeloAnamnese | null
  @Prop({ default: () => ({}) }) readonly respostas!: RespostasAnamnese
  @Prop({ default: '' }) readonly textoLivre!: string

  readonly uid = novoId('anamnese')
  readonly OPCOES_BOOL: OpcaoUi[] = [
    { valor: 'sim', rotulo: 'Sim' },
    { valor: 'nao', rotulo: 'Não' },
  ]

  opcoesDe(opcoes: string[] | undefined): OpcaoUi[] {
    return (opcoes ?? []).map((o) => ({ valor: o, rotulo: o }))
  }

  valor(secao: string, campo: string): unknown {
    return this.respostas[secao]?.[campo]
  }
  textoDe(secao: string, campo: string): string {
    const v = this.valor(secao, campo)
    return typeof v === 'string' ? v : typeof v === 'number' ? String(v).replace('.', ',') : ''
  }
  listaDe(secao: string, campo: string): string[] {
    const v = this.valor(secao, campo)
    return Array.isArray(v) ? (v as string[]) : []
  }
  booleanoDe(secao: string, campo: string): string | null {
    const v = this.valor(secao, campo)
    return v === true ? 'sim' : v === false ? 'nao' : null
  }
  preenchidos(secao: string): number {
    return Object.keys(this.respostas[secao] ?? {}).length
  }

  private emitir(secao: string, campo: string, valor: unknown): void {
    const copia: RespostasAnamnese = {}
    for (const [s, campos] of Object.entries(this.respostas)) copia[s] = { ...campos }
    const vazio = valor === undefined || valor === null || valor === '' || (Array.isArray(valor) && valor.length === 0)
    if (vazio) {
      if (copia[secao]) {
        delete copia[secao][campo]
        if (Object.keys(copia[secao]).length === 0) delete copia[secao]
      }
    } else {
      copia[secao] = { ...(copia[secao] ?? {}), [campo]: valor }
    }
    this.$emit('update:respostas', copia)
  }

  definir(secao: string, campo: string, valor: string): void {
    this.emitir(secao, campo, valor.trim() === '' ? undefined : valor)
  }
  definirNumero(secao: string, campo: string, texto: string): void {
    this.emitir(secao, campo, lerDecimal(texto) ?? undefined)
  }
  definirBool(secao: string, campo: string, valor: string): void {
    this.emitir(secao, campo, valor === 'sim')
  }
  alternar(secao: string, campo: string, opcao: string, marcado: boolean): void {
    const atual = this.listaDe(secao, campo)
    this.emitir(secao, campo, marcado ? [...atual.filter((o) => o !== opcao), opcao] : atual.filter((o) => o !== opcao))
  }
}
</script>

<style scoped>
.anamnese { display: flex; flex-direction: column; gap: 12px; }
.secao { border-radius: 16px; background: var(--color-ground); padding: 2px 14px; }
.secao summary { min-height: var(--touch-min); display: flex; align-items: center; font-size: var(--fs-lead); font-weight: 700; cursor: pointer; }
.contagem { font-weight: 400; color: var(--color-ink-3); font-size: var(--fs-support); }
.campos { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr)); gap: 12px 16px; padding: 4px 0 12px; }
.multi { border: 0; padding: 0; margin: 0; display: flex; flex-direction: column; gap: 6px; grid-column: 1 / -1; }
.multi legend { font-size: 14px; font-weight: 700; margin-bottom: 6px; padding: 0; }
.opcao-multi { display: inline-flex; align-items: center; gap: 10px; min-height: var(--touch-min); }
.multi { flex-direction: row; flex-wrap: wrap; gap: 4px 20px; }
.multi legend { width: 100%; }
.opcao-multi input { width: 22px; height: 22px; accent-color: var(--color-pine); }
.booleano { display: flex; flex-direction: column; gap: 6px; }
.rotulo-bool { font-size: 14px; font-weight: 700; }
</style>
