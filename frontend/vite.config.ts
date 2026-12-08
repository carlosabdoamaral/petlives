/// <reference types="vitest" />
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

/**
 * Build normal: `dist`, base `/`. Build de demonstração (`npm run build:demo`, modo `demo` ou `VITE_DEMO=true`):
 * servidor simulado no navegador (src/demo), saída em `dist-demo` e base `/petlives/` para o GitHub Pages.
 */
export default defineConfig(({ mode }) => {
  const demo = mode === 'demo' || process.env.VITE_DEMO === 'true'
  return {
    plugins: [vue()],
    base: demo ? '/petlives/' : '/',
    define: { __DEMO__: JSON.stringify(demo) },
    resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
    build: { outDir: demo ? 'dist-demo' : 'dist' },
    server: { port: 5173, proxy: { '/api': { target: 'http://localhost:8080' } } },
    test: { environment: 'jsdom', include: ['tests/**/*.test.ts'], setupFiles: ['tests/setup.ts'] },
  }
})
