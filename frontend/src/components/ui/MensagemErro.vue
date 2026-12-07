<template>
  <p class="mensagem-erro" :role="semAlerta ? undefined : 'alert'"><Icone nome="alert-octagon" :tamanho="18" /><span><slot /></span></p>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'

/**
 * Mensagem de erro de campo ou de grupo: ícone alert-octagon + texto em crítico (nunca só cor). Mesmo visual do `.mensagem-erro`
 * dos campos (`campo.css`). `role="alert"` por padrão; use `sem-alerta` quando o texto já é anunciado por `aria-describedby`.
 */
@Component({ components: { Icone } })
export default class MensagemErro extends Vue {
  @Prop({ type: Boolean, default: false }) readonly semAlerta!: boolean
}
</script>

<style scoped>
.mensagem-erro { display: flex; gap: 8px; align-items: flex-start; margin: 0; color: var(--color-critical); font-size: 15px; font-weight: 700; line-height: 1.35; }
.mensagem-erro > :first-child { margin-top: 1px; flex: none; }
</style>
