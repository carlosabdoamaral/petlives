<template>
  <div class="vinculos">
    <FaixaAviso v-if="perfil === 'ADMIN'" tom="info"><span>Administrador tem acesso global e não recebe vínculos com empresa ou endereço.</span></FaixaAviso>

    <template v-else>
      <p class="regra apoio">{{ regra }}</p>

      <!-- Veterinário: 1..n empresas, cada uma com os seus endereços -->
      <fieldset v-if="perfil === 'VET'" class="grupo" :aria-describedby="erros.empresas ? idErroEmpresas : undefined">
        <legend class="titulo">Empresas e endereços</legend>
        <p v-if="empresas.length === 0" class="apoio">Nenhuma empresa ativa cadastrada.</p>
        <div v-for="e in empresas" :key="e.id" class="empresa">
          <label class="opcao">
            <input type="checkbox" :checked="companyIds.includes(e.id)" @change="alternarEmpresa(e.id, ($event.target as HTMLInputElement).checked)" />
            <span class="nome">{{ rotuloEmpresa(e) }}</span>
          </label>
          <div v-if="companyIds.includes(e.id)" class="enderecos">
            <p v-if="carregandoEnderecos.includes(e.id)" class="apoio">Carregando endereços…</p>
            <template v-else>
              <p v-if="(enderecosPorEmpresa[e.id] ?? []).length === 0" class="apoio">Esta empresa ainda não tem endereços ativos.</p>
              <BotaoPl v-else variante="texto" :tamanho="40" @click="selecionarTodos(e.id)">Selecionar todos os endereços</BotaoPl>
              <label v-for="a in enderecosPorEmpresa[e.id] ?? []" :key="a.id" class="opcao filha">
                <input type="checkbox" :checked="addressIds.includes(a.id)" @change="alternarEndereco(a.id, ($event.target as HTMLInputElement).checked)" />
                <span>{{ a.name }} <span class="apoio">({{ a.city }}/{{ a.state }})</span></span>
              </label>
            </template>
          </div>
        </div>
        <p v-if="erros.empresas" :id="idErroEmpresas" class="mensagem-erro"><Icone nome="alert-octagon" :tamanho="18" /><span>{{ erros.empresas }}</span></p>
      </fieldset>

      <!-- Observador e Tutor: uma empresa (select) e endereços dessa empresa -->
      <template v-else>
        <CampoSelect
          id-campo="vinculo-empresa"
          rotulo="Empresa"
          obrigatorio
          placeholder="Selecione a empresa"
          :opcoes="opcoesEmpresa"
          :model-value="companyIds.length === 1 ? companyIds[0] : ''"
          :erro="erros.empresas ?? ''"
          @update:model-value="(v: string | null) => escolherEmpresaUnica(v ?? '')"
        />
        <FaixaAviso v-if="companyIds.length > 1" tom="atencao"><span>{{ rotuloPerfil }} tem um único vínculo. Escolha qual empresa manter.</span></FaixaAviso>
        <fieldset v-if="companyIds.length === 1" class="grupo" :aria-describedby="erros.enderecos ? idErroEnderecos : undefined">
          <legend class="titulo">Endereços</legend>
          <p v-if="carregandoEnderecos.includes(companyIds[0])" class="apoio">Carregando endereços…</p>
          <p v-else-if="(enderecosPorEmpresa[companyIds[0]] ?? []).length === 0" class="apoio">Esta empresa ainda não tem endereços ativos.</p>
          <label v-for="a in enderecosPorEmpresa[companyIds[0]] ?? []" :key="a.id" class="opcao">
            <input type="checkbox" :checked="addressIds.includes(a.id)" @change="alternarEndereco(a.id, ($event.target as HTMLInputElement).checked)" />
            <span>{{ a.name }} <span class="apoio">({{ a.city }}/{{ a.state }})</span></span>
          </label>
        </fieldset>
      </template>

      <p v-if="erros.enderecos" :id="idErroEnderecos" class="mensagem-erro"><Icone nome="alert-octagon" :tamanho="18" /><span>{{ erros.enderecos }}</span></p>
    </template>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import type { AddressDto, CompanyDto } from '@/types/admin'
import type { Perfil } from '@/types/api'
import type { OpcaoUi } from '@/types/ui'
import type { ErrosVinculos } from '@/utils/vinculos'
import { regraDoPerfil } from '@/utils/vinculos'
import { ROTULO_PERFIL } from '@/data/rotulosAdmin'
import { novoId } from '@/utils/ids'

/**
 * Seção "Vínculos" do formulário de usuário (telas.md §3.15). Muda conforme o perfil:
 * Veterinário escolhe 1..n empresas e os endereços de cada uma; Observador e Tutor escolhem uma empresa e seus endereços;
 * Administrador não tem vínculo. Recebe tudo por props; pede os endereços de uma empresa com `carregar-enderecos`.
 */
@Component({ components: { BotaoPl, CampoSelect, FaixaAviso, Icone }, emits: ['update:companyIds', 'update:addressIds', 'carregar-enderecos'] })
export default class VinculosUsuario extends Vue {
  @Prop({ required: true }) readonly perfil!: Perfil
  @Prop({ default: () => [] }) readonly empresas!: CompanyDto[]
  @Prop({ default: () => ({}) }) readonly enderecosPorEmpresa!: Record<string, AddressDto[]>
  @Prop({ default: () => [] }) readonly carregandoEnderecos!: string[]
  @Prop({ default: () => [] }) readonly companyIds!: string[]
  @Prop({ default: () => [] }) readonly addressIds!: string[]
  @Prop({ default: () => ({}) }) readonly erros!: ErrosVinculos

  readonly idErroEmpresas = novoId('vinc-erro-emp')
  readonly idErroEnderecos = novoId('vinc-erro-end')

  get regra(): string {
    return regraDoPerfil(this.perfil)
  }
  get rotuloPerfil(): string {
    return ROTULO_PERFIL[this.perfil]
  }
  get opcoesEmpresa(): OpcaoUi[] {
    return this.empresas.map((e) => ({ valor: e.id, rotulo: this.rotuloEmpresa(e) }))
  }
  rotuloEmpresa(e: CompanyDto): string {
    return e.tradeName || e.legalName
  }

  alternarEmpresa(id: string, marcada: boolean): void {
    if (marcada) {
      this.$emit('update:companyIds', [...this.companyIds, id])
      this.$emit('carregar-enderecos', id)
    } else {
      const ids = (this.enderecosPorEmpresa[id] ?? []).map((a) => a.id)
      this.$emit('update:companyIds', this.companyIds.filter((c) => c !== id))
      this.$emit('update:addressIds', this.addressIds.filter((a) => !ids.includes(a)))
    }
  }
  escolherEmpresaUnica(id: string): void {
    this.$emit('update:companyIds', id ? [id] : [])
    this.$emit('update:addressIds', [])
    if (id) this.$emit('carregar-enderecos', id)
  }
  alternarEndereco(id: string, marcado: boolean): void {
    this.$emit('update:addressIds', marcado ? [...this.addressIds, id] : this.addressIds.filter((a) => a !== id))
  }
  selecionarTodos(companyId: string): void {
    const ids = (this.enderecosPorEmpresa[companyId] ?? []).map((a) => a.id)
    this.$emit('update:addressIds', [...new Set([...this.addressIds, ...ids])])
  }
}
</script>

<style scoped>
.vinculos { display: flex; flex-direction: column; gap: 16px; }
.grupo { border: 0; margin: 0; padding: 0; min-width: 0; display: flex; flex-direction: column; gap: 10px; }
.titulo { padding: 0; font-size: var(--fs-support); font-weight: 700; margin-bottom: 4px; }
.empresa { padding: 8px 0; border-bottom: 1px solid var(--color-line); }
.empresa:last-of-type { border-bottom: 0; }
.opcao { display: flex; align-items: center; gap: 12px; min-height: 44px; font-size: var(--fs-body); }
.opcao input { width: 22px; height: 22px; accent-color: var(--color-pine); flex: none; }
.opcao .nome { font-weight: 700; }
.enderecos { margin-left: 34px; display: flex; flex-direction: column; gap: 2px; align-items: flex-start; }
.mensagem-erro { display: flex; gap: 8px; align-items: flex-start; color: var(--color-critical); font-size: 15px; font-weight: 700; }
</style>
