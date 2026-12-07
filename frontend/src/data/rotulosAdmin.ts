/** Rótulos pt-BR e opções de seleção dos enums de administração (contratos §3, §5, §7.7). Dados estáticos. */
import type { OpcaoUi } from '@/types/ui'
import type { AgeGroup, Quantity, StatusSugestao, TipoDocumento, TipoEndereco, TipoRegra } from '@/types/admin'
import type { NotaAmbiente } from '@/types/ambiente'
import type { Perfil } from '@/types/api'
import type { Severity } from '@/types/alerta'

const opcoes = <T extends string>(r: Record<T, string>): OpcaoUi<T>[] => (Object.keys(r) as T[]).map((valor) => ({ valor, rotulo: r[valor] }))

export const ROTULO_TIPO_ENDERECO: Record<TipoEndereco, string> = {
  FARM: 'Propriedade rural',
  PRODUCTION_UNIT: 'Unidade de produção',
  LABORATORY: 'Laboratório',
  CLINIC: 'Clínica',
  STUD_FARM: 'Haras',
  OTHER: 'Outro',
}
export const OPCOES_TIPO_ENDERECO = opcoes(ROTULO_TIPO_ENDERECO)

export const ROTULO_TIPO_DOCUMENTO: Record<TipoDocumento, string> = { CNPJ: 'CNPJ', CPF: 'CPF', OTHER: 'Outro documento' }
export const OPCOES_TIPO_DOCUMENTO = opcoes(ROTULO_TIPO_DOCUMENTO)

export const UFS = ['AC', 'AL', 'AP', 'AM', 'BA', 'CE', 'DF', 'ES', 'GO', 'MA', 'MT', 'MS', 'MG', 'PA', 'PB', 'PR', 'PE', 'PI', 'RJ', 'RN', 'RS', 'RO', 'RR', 'SC', 'SP', 'SE', 'TO'] as const
export const OPCOES_UF: OpcaoUi[] = UFS.map((uf) => ({ valor: uf, rotulo: uf }))

export const ROTULO_PERFIL: Record<Perfil, string> = { ADMIN: 'Administrador', VET: 'Veterinário', OBSERVER: 'Observador', TUTOR: 'Tutor' }
export const OPCOES_PERFIL = opcoes(ROTULO_PERFIL)

export const ROTULO_QUANTIDADE: Record<Quantity, string> = {
  TEMPERATURE: 'Temperatura',
  HEART_RATE: 'Frequência cardíaca',
  RESPIRATORY_RATE: 'Frequência respiratória',
  RESPIRATORY_PATTERN: 'Padrão respiratório',
  SYSTOLIC_BP: 'Pressão sistólica',
  DIASTOLIC_BP: 'Pressão diastólica',
  MEAN_BP: 'Pressão média',
  CRT: 'Tempo de enchimento capilar',
  WEIGHT: 'Peso',
  BCS: 'Condição corporal',
  HYDRATION_PERCENT: 'Hidratação (%)',
  BODY_MEASUREMENT: 'Medida corporal',
  AMBIENT_TEMPERATURE: 'Temperatura ambiente',
  ENVIRONMENT_INDEX: 'Índice ambiental',
  ENVIRONMENT_ITEM: 'Item do ambiente',
}
export const OPCOES_QUANTIDADE = opcoes(ROTULO_QUANTIDADE)

/** Unidade SI sugerida por grandeza (modelo-dados §2.6; semente clínica). */
export const UNIDADE_DA_QUANTIDADE: Partial<Record<Quantity, string>> = {
  TEMPERATURE: '°C',
  HEART_RATE: 'bpm',
  RESPIRATORY_RATE: 'mpm',
  SYSTOLIC_BP: 'mmHg',
  DIASTOLIC_BP: 'mmHg',
  MEAN_BP: 'mmHg',
  CRT: 's',
  WEIGHT: 'kg',
  BODY_MEASUREMENT: 'cm',
  HYDRATION_PERCENT: '%',
  AMBIENT_TEMPERATURE: '°C',
}

export const ROTULO_GRUPO_ETARIO: Record<AgeGroup, string> = { NEONATE: 'Neonato', YOUNG: 'Jovem', ADULT: 'Adulto' }
export const OPCOES_GRUPO_ETARIO = opcoes(ROTULO_GRUPO_ETARIO)

export const ROTULO_PORTE: Record<string, string> = { SMALL: 'Pequeno', MEDIUM: 'Médio', LARGE: 'Grande' }
export const OPCOES_PORTE: OpcaoUi[] = Object.entries(ROTULO_PORTE).map(([valor, rotulo]) => ({ valor, rotulo }))

export const ROTULO_VIA_TEMPERATURA: Record<string, string> = { RECTAL: 'Retal', CLOACAL: 'Cloacal' }
export const OPCOES_VIA_TEMPERATURA: OpcaoUi[] = Object.entries(ROTULO_VIA_TEMPERATURA).map(([valor, rotulo]) => ({ valor, rotulo }))

export const ROTULO_TIPO_REGRA: Record<TipoRegra, string> = { RANGE: 'Faixa', TREND: 'Tendência', SCHEDULE: 'Agenda' }
export const OPCOES_TIPO_REGRA = opcoes(ROTULO_TIPO_REGRA)

export const ROTULO_SEVERIDADE: Record<Severity, string> = { CRITICAL: 'Crítico', WARNING: 'Atenção', INFO: 'Informativo' }
export const OPCOES_SEVERIDADE = opcoes(ROTULO_SEVERIDADE)

export const OPCOES_UNIDADE_ALIMENTO: OpcaoUi[] = [
  { valor: 'g', rotulo: 'g' },
  { valor: 'kg', rotulo: 'kg' },
  { valor: 'mL', rotulo: 'mL' },
]

export const ROTULO_STATUS_SUGESTAO: Record<StatusSugestao, string> = { PENDING: 'Pendente', ACCEPTED: 'Aceita', REJECTED: 'Rejeitada' }

export const ROTULO_NOTA_AMBIENTE: Record<NotaAmbiente, string> = {
  ADEQUATE: 'Adequado',
  PARTIAL: 'Parcialmente adequado',
  INADEQUATE: 'Inadequado',
  NOT_APPLICABLE: 'Não se aplica',
}

export const ROTULO_ORIGEM: Record<string, string> = {
  APP_ANDROID: 'Aplicativo Android',
  APP_IOS: 'Aplicativo iOS',
  WEB_PORTAL: 'Portal web',
  TUTOR_PORTAL: 'Portal do tutor',
  SYSTEM: 'Sistema',
}

export const ROTULO_TIPO_EXPORTACAO: Record<string, string> = {
  MEASUREMENTS: 'Aferições',
  VACCINATIONS: 'Vacinações',
  REPRODUCTIVE_EVENTS: 'Eventos reprodutivos',
  FEEDING_EXECUTIONS: 'Execuções do plano alimentar',
  ALERTS: 'Alertas',
}
export const OPCOES_TIPO_EXPORTACAO: OpcaoUi[] = Object.entries(ROTULO_TIPO_EXPORTACAO).map(([valor, rotulo]) => ({ valor, rotulo }))

export const ROTULO_TIPO_MEDIDA: Record<string, string> = {
  TEMPERATURE: 'Temperatura',
  HEART_RATE: 'Frequência cardíaca',
  RESPIRATORY_RATE: 'Frequência respiratória',
  BLOOD_PRESSURE: 'Pressão arterial',
  CRT: 'Enchimento capilar',
  WEIGHT: 'Peso',
  BCS: 'Condição corporal',
  HYDRATION: 'Hidratação',
  BODY_MEASUREMENT: 'Medida corporal',
}

/** Sexo do animal. */
export const ROTULO_SEXO: Record<string, string> = { MALE: 'Macho', FEMALE: 'Fêmea', UNKNOWN: 'Não informado' }

/** Ações do log de auditoria (modelo-dados §3.12). */
export const ROTULO_ACAO_AUDITORIA: Record<string, string> = {
  CREATE: 'Criação',
  UPDATE: 'Alteração',
  DELETE: 'Inativação',
  CORRECT: 'Correção',
  STATE_CHANGE: 'Mudança de estado',
  LOGIN: 'Entrada',
  LOGIN_FAILED: 'Tentativa de entrada recusada',
  LOGOUT: 'Saída',
  PASSWORD_RESET: 'Redefinição de senha',
  CONFLICT_RESOLVE: 'Resolução de conflito',
  EXPORT: 'Exportação',
  ANONYMIZE: 'Anonimização',
  VALIDATE: 'Validação',
}
export const OPCOES_ACAO_AUDITORIA: OpcaoUi[] = Object.entries(ROTULO_ACAO_AUDITORIA).map(([valor, rotulo]) => ({ valor, rotulo }))

/** Entidades (nomes de tabela) mais consultadas na auditoria. */
export const ROTULO_ENTIDADE_AUDITORIA: Record<string, string> = {
  app_user: 'Usuário',
  company: 'Empresa',
  address: 'Endereço',
  tutor: 'Tutor',
  animal: 'Animal',
  encounter: 'Atendimento',
  measurement: 'Aferição',
  anamnesis: 'Anamnese',
  vaccination: 'Vacinação',
  reproductive_event: 'Evento reprodutivo',
  feeding_plan: 'Plano alimentar',
  feeding_execution: 'Execução alimentar',
  environment_assessment: 'Avaliação ambiental',
  alert: 'Alerta',
  alert_rule: 'Regra de alerta',
  reference_range: 'Faixa de referência',
  hard_limit: 'Limite rígido',
  vaccine: 'Vacina',
  species: 'Espécie',
  breed: 'Raça',
  food: 'Alimento',
  catalog_suggestion: 'Sugestão de catálogo',
  sync_conflict: 'Conflito de sincronização',
  data_export_run: 'Exportação para dados',
}
export const OPCOES_ENTIDADE_AUDITORIA: OpcaoUi[] = Object.entries(ROTULO_ENTIDADE_AUDITORIA).map(([valor, rotulo]) => ({ valor, rotulo }))
