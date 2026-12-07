// Ambiente de testes: limpa o armazenamento local entre testes.
import { afterEach } from 'vitest'
afterEach(() => localStorage.clear())
