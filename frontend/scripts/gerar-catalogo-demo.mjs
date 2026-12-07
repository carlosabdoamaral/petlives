// Gera src/demo/catalogoSemente.json a partir de docs/semente-clinica.json (sem os textos de fonte, que são longos).
// Uso: node scripts/gerar-catalogo-demo.mjs
import { readFileSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const entrada = fileURLToPath(new URL('../../docs/semente-clinica.json', import.meta.url))
const saida = fileURLToPath(new URL('../src/demo/catalogoSemente.json', import.meta.url))
const semente = JSON.parse(readFileSync(entrada, 'utf8'))
const enxuto = JSON.parse(JSON.stringify(semente, (k, v) => (k === 'source' || k === 'decisionsDoc' ? undefined : v)))
delete enxuto.meta
const texto = JSON.stringify(enxuto)
writeFileSync(saida, texto)
console.log('ok', saida, Buffer.byteLength(texto), 'bytes')
