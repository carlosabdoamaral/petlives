/**
 * Usuários da demonstração (senha única `demo`). Módulo pequeno e sem dependências: a tela de login lista estes e-mails
 * sem carregar o servidor simulado.
 */
import type { Perfil } from '@/types/api'

export const SENHA_DEMO = 'demo'

export interface UsuarioDemoInfo {
  email: string
  nome: string
  perfil: Perfil
  /** Texto curto para a nota da tela de login. */
  descricao: string
}

export const USUARIOS_DEMO: readonly UsuarioDemoInfo[] = [
  { email: 'maria.bernardo@demo.petlives', nome: 'Maria Eduarda dos Santos Bernardo', perfil: 'VET', descricao: 'Veterinária (registra atendimentos)' },
  { email: 'francis.pazini@demo.petlives', nome: 'Francis Leonardo Pazini', perfil: 'VET', descricao: 'Veterinário' },
  { email: 'jaqueline.seugling@demo.petlives', nome: 'Jaqueline Seugling', perfil: 'VET', descricao: 'Veterinária' },
  { email: 'ana.daniela@demo.petlives', nome: 'Ana Daniela', perfil: 'VET', descricao: 'Veterinária' },
  { email: 'admin@demo.petlives', nome: 'Administrador Unisul', perfil: 'ADMIN', descricao: 'Administrador (cadastros, catálogos, auditoria)' },
  { email: 'observador@demo.petlives', nome: 'Observador Unisul', perfil: 'OBSERVER', descricao: 'Observador (somente leitura, sem dados de tutor)' },
  { email: 'wagner@demo.petlives', nome: 'Wagner', perfil: 'TUTOR', descricao: 'Tutor (área "Meus animais")' },
  { email: 'dayana@demo.petlives', nome: 'Dayana', perfil: 'TUTOR', descricao: 'Tutora (área "Meus animais")' },
]
