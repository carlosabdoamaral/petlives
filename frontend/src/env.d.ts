/// <reference types="vite/client" />
declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<object, object, unknown>
  export default component
}

/** Build de demonstração (vite.config.ts `define`): servidor simulado no navegador, sem backend. */
declare const __DEMO__: boolean
