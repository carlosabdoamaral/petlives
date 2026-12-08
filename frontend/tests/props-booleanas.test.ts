import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent } from 'vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'

// Atributo booleano sem valor (`<CampoTexto revelavel />`) precisa chegar como true: as props booleanas declaram `type: Boolean`.
describe('props booleanas em atributo sem valor', () => {
  it('revelavel sem valor mostra o botão "Mostrar senha"', () => {
    const Hospede = defineComponent({
      components: { CampoTexto },
      template: '<CampoTexto rotulo="Senha" tipo="password" revelavel model-value="" />',
    })
    const w = mount(Hospede)
    expect(w.find('button.alternar').exists()).toBe(true)
    expect(w.find('button.alternar').text()).toBe('Mostrar senha')
  })
})
