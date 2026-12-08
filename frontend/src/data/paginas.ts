/** Fonte única de título e descrição de cada página (usada pelo router para `document.title` e meta description). */
export interface InfoPagina {
  titulo: string
  descricao: string
}

export const PAGINAS = {
  entrar: { titulo: 'Entrar', descricao: 'Acesse o PetLives com seu e-mail e senha.' },
  esqueciSenha: { titulo: 'Esqueci a senha', descricao: 'Receba um link por e-mail para criar uma nova senha.' },
  redefinirSenha: { titulo: 'Redefinir senha', descricao: 'Crie uma nova senha para acessar o PetLives.' },
  painel: { titulo: 'Hoje', descricao: 'Resumo do dia: animais ativos, atendimentos, alertas, agenda sanitária, partos previstos e plano alimentar.' },
  animais: { titulo: 'Animais', descricao: 'Lista de animais com busca e filtros por local, espécie e situação.' },
  animalNovo: { titulo: 'Cadastrar animal', descricao: 'Cadastro de um novo animal.' },
  animalEditar: { titulo: 'Editar cadastro do animal', descricao: 'Edição dos dados de cadastro do animal.' },
  fichaAnimal: { titulo: 'Ficha do animal', descricao: 'Histórico clínico, vacinas, reprodução, plano alimentar e genealogia do animal.' },
  novoAtendimento: { titulo: 'Novo atendimento', descricao: 'Registro de aferições, anamnese e observações do atendimento.' },
  atendimentos: { titulo: 'Atendimentos', descricao: 'Atendimentos registrados, com filtros por período, local, espécie e veterinário.' },
  agenda: { titulo: 'Agenda', descricao: 'Agenda sanitária, reprodutiva e do plano alimentar.' },
  sincronizacao: { titulo: 'Sincronização', descricao: 'Central de conflitos de sincronização entre servidor e dispositivos.' },
  relatorios: { titulo: 'Relatórios', descricao: 'Relatórios com pré-visualização e exportação em CSV.' },
  empresas: { titulo: 'Empresas e endereços', descricao: 'Cadastro de empresas e seus endereços.' },
  empresaNova: { titulo: 'Adicionar empresa', descricao: 'Cadastro de uma nova empresa e seus endereços.' },
  empresaEditar: { titulo: 'Editar empresa', descricao: 'Edição dos dados da empresa e de seus endereços.' },
  avaliacaoAmbiental: { titulo: 'Avaliação ambiental', descricao: 'Avaliação ambiental do endereço: abrigo, água, higiene, densidade e riscos.' },
  avaliacoesAmbientais: { titulo: 'Avaliações ambientais', descricao: 'Endereços do seu escopo com a data e o índice da avaliação ambiental mais recente.' },
  usuarios: { titulo: 'Usuários e vínculos', descricao: 'Usuários, perfis e vínculos com empresas e endereços.' },
  usuarioNovo: { titulo: 'Novo usuário', descricao: 'Cadastro de usuário com perfil e vínculos.' },
  usuarioEditar: { titulo: 'Editar usuário', descricao: 'Edição do usuário, perfil e vínculos.' },
  tutores: { titulo: 'Tutores', descricao: 'Cadastro de tutores.' },
  catalogos: { titulo: 'Catálogos', descricao: 'Espécies, raças, vacinas, alimentos, faixas de referência, limites rígidos e regras de alerta.' },
  regraAlertaNova: { titulo: 'Adicionar regra de alerta', descricao: 'Cadastro de uma nova regra de alerta.' },
  regraAlertaEditar: { titulo: 'Editar regra de alerta', descricao: 'Edição da regra de alerta.' },
  auditoria: { titulo: 'Auditoria', descricao: 'Registro de ações no sistema, somente leitura.' },
  privacidade: { titulo: 'Privacidade e LGPD', descricao: 'Exportação e anonimização de dados de tutores.' },
  meusAnimais: { titulo: 'Meus animais', descricao: 'Seus animais, próximas vacinas e alimentação de hoje.' },
  meuAnimal: { titulo: 'Meu animal', descricao: 'Vacinas, plano alimentar e dados do seu animal.' },
  minhaConta: { titulo: 'Minha conta', descricao: 'Seus dados de acesso.' },
  semPermissao: { titulo: 'Sem permissão', descricao: 'Você não tem acesso a esta área.' },
  naoEncontrado: { titulo: 'Página não encontrada', descricao: 'A página que você procura não existe.' },
} as const satisfies Record<string, InfoPagina>

export type ChavePagina = keyof typeof PAGINAS
