/**
 * Conjunto de dados fictício da demonstração (Unisul). Tudo é relativo a "hoje" para a demonstração parecer sempre atual.
 * Pessoas, contatos e anilhas são inventados (domínio @demo.petlives, telefones 90000-xxxx, sem CPF).
 * Valores clínicos de referência vêm da semente do projeto (provisórios, a validar com a equipe veterinária).
 */
import type { AlertDto } from '@/types/alertaDto'
import type { AnimalCreateRequest } from '@/types/animal'
import type { AddressDto, CompanyDto, TutorDto } from '@/types/admin'
import type { MeasurementContext, MeasurementType } from '@/types/clinico'
import type { FeedingGoal } from '@/types/planoAlimentar'
import { registrarAvaliacao } from './ambienteDemo'
import { criarAnimalRec } from './animais'
import { auditar } from './auditoriaDemo'
import type { AnimalRec, Banco, UsuarioRec } from './banco'
import { criarCatalogoEditavel, criarCatalogoLeitura, NOME_RACA_RING_NECK } from './catalogo'
import { abrirAtendimentoRec, gravarAfericao } from './clinico'
import { faixaDeReferencia, grupoEtario } from './regras'
import { animalRef, autoria, autorRef, enderecoRef, especieLinha } from './refs'
import { marcarExecucaoAlimentar, montarVersaoPlano, registrarEventoReprodutivo, registrarVacinacao } from './registros'
import { SENHA_DEMO, USUARIOS_DEMO } from './usuariosDemo'
import { arredondar, dataLocal, idDet, iso, prng, somarDias } from './util'

export const VERSAO_BANCO = 3

type Chave = string

interface EspAnimal {
  nome: string
  esp: 'BIRD' | 'DOG' | 'CAT' | 'EQUINE'
  raca: string | null
  sexo: 'MALE' | 'FEMALE'
  /** Idade aproximada em meses. */
  meses: number
  tutor: 'wagner' | 'dayana' | 'marcos' | 'luciana' | 'roberto' | 'patricia' | 'fernanda'
  end: 'campus' | 'hvu' | 'pedra' | 'viveiro'
  cor: string
  peso: number
  mae?: string
  pai?: string
  /** Dias desde o último atendimento. */
  ultimo: number
  vets: Chave[]
}

const ANILHAS_ANO = (meses: number): string => String(new Date().getFullYear() - Math.floor(meses / 12)).slice(2)

const RN = 'Periquito-de-colar (Psittacula krameri)'
const ESPECIES_NOME: Record<string, string> = { BIRD: 'BIRD', DOG: 'DOG', CAT: 'CAT', EQUINE: 'EQUINE' }

const ANIMAIS: EspAnimal[] = [
  // ----- Ring Necks de Wagner
  { nome: 'Luck', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 50, tutor: 'wagner', end: 'viveiro', cor: 'Verde (selvagem)', peso: 0.128, ultimo: 0, vets: ['maria', 'jaqueline'] },
  { nome: 'Nico', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 38, tutor: 'wagner', end: 'viveiro', cor: 'Azul', peso: 0.121, ultimo: 12, vets: ['maria', 'francis'] },
  { nome: 'Spike', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 26, tutor: 'wagner', end: 'viveiro', cor: 'Lutino', peso: 0.133, ultimo: 1, vets: ['jaqueline', 'maria'] },
  { nome: 'Rei', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 61, tutor: 'wagner', end: 'viveiro', cor: 'Turquesa', peso: 0.136, ultimo: 18, vets: ['maria', 'ana'] },
  { nome: 'Francisco', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 27, tutor: 'wagner', end: 'viveiro', cor: 'Cinza', peso: 0.118, ultimo: 25, vets: ['francis', 'maria'] },
  { nome: 'Lua', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 40, tutor: 'wagner', end: 'viveiro', cor: 'Verde (selvagem)', peso: 0.112, ultimo: 3, vets: ['maria', 'jaqueline'] },
  { nome: 'Chico', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 14, tutor: 'wagner', end: 'viveiro', cor: 'Verde (selvagem)', peso: 0.119, ultimo: 33, vets: ['ana', 'maria'] },
  { nome: 'Kiwi', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 8, tutor: 'wagner', end: 'viveiro', cor: 'Lutino', peso: 0.106, ultimo: 9, vets: ['maria', 'jaqueline'], mae: 'Lua', pai: 'Luck' },
  { nome: 'Pipoca', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 8, tutor: 'wagner', end: 'viveiro', cor: 'Azul', peso: 0.104, ultimo: 1, vets: ['maria', 'jaqueline'], mae: 'Lua', pai: 'Luck' },
  { nome: 'Sol', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 13, tutor: 'wagner', end: 'viveiro', cor: 'Lutino', peso: 0.114, ultimo: 21, vets: ['francis', 'maria'], mae: 'Jade', pai: 'Spike' },
  { nome: 'Jade', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 37, tutor: 'wagner', end: 'viveiro', cor: 'Azul', peso: 0.109, ultimo: 7, vets: ['maria', 'ana'] },
  { nome: 'Bento', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 16, tutor: 'wagner', end: 'viveiro', cor: 'Verde (selvagem)', peso: 0.125, ultimo: 29, vets: ['jaqueline', 'maria'] },
  { nome: 'Mel', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 24, tutor: 'wagner', end: 'viveiro', cor: 'Turquesa', peso: 0.108, ultimo: 4, vets: ['maria', 'francis'] },
  // ----- Ring Necks de Dayana
  { nome: 'Zeca', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 29, tutor: 'dayana', end: 'viveiro', cor: 'Verde (selvagem)', peso: 0.131, ultimo: 2, vets: ['maria', 'ana'] },
  { nome: 'Pérola', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 52, tutor: 'dayana', end: 'viveiro', cor: 'Albino', peso: 0.115, ultimo: 15, vets: ['jaqueline', 'maria'] },
  { nome: 'Tico', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 15, tutor: 'dayana', end: 'viveiro', cor: 'Azul', peso: 0.123, ultimo: 11, vets: ['maria', 'francis'], mae: 'Mimi', pai: 'Dudu' },
  { nome: 'Teco', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 15, tutor: 'dayana', end: 'viveiro', cor: 'Azul', peso: 0.122, ultimo: 11, vets: ['maria', 'francis'], mae: 'Mimi', pai: 'Dudu' },
  { nome: 'Amora', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 27, tutor: 'dayana', end: 'viveiro', cor: 'Violeta', peso: 0.110, ultimo: 6, vets: ['ana', 'maria'] },
  { nome: 'Fred', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 41, tutor: 'dayana', end: 'viveiro', cor: 'Cinza', peso: 0.134, ultimo: 40, vets: ['maria', 'jaqueline'] },
  { nome: 'Nina', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 12, tutor: 'dayana', end: 'viveiro', cor: 'Verde (selvagem)', peso: 0.107, ultimo: 14, vets: ['maria', 'jaqueline'], mae: 'Amora', pai: 'Zeca' },
  { nome: 'Pingo', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 6, tutor: 'dayana', end: 'viveiro', cor: 'Turquesa', peso: 0.121, ultimo: 2, vets: ['maria', 'jaqueline'], mae: 'Pérola', pai: 'Fred' },
  { nome: 'Safira', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 25, tutor: 'dayana', end: 'viveiro', cor: 'Azul', peso: 0.113, ultimo: 22, vets: ['francis', 'maria'] },
  { nome: 'Mimi', esp: 'BIRD', raca: RN, sexo: 'FEMALE', meses: 63, tutor: 'dayana', end: 'viveiro', cor: 'Lutino', peso: 0.111, ultimo: 17, vets: ['maria', 'ana'] },
  { nome: 'Dudu', esp: 'BIRD', raca: RN, sexo: 'MALE', meses: 49, tutor: 'dayana', end: 'viveiro', cor: 'Verde (selvagem)', peso: 0.129, ultimo: 17, vets: ['maria', 'ana'] },
  // ----- Cães
  { nome: 'Thor', esp: 'DOG', raca: 'Labrador retriever', sexo: 'MALE', meses: 62, tutor: 'marcos', end: 'hvu', cor: 'Chocolate', peso: 32.9, ultimo: 5, vets: ['maria', 'ana'] },
  { nome: 'Bella', esp: 'DOG', raca: 'Shih tzu', sexo: 'FEMALE', meses: 50, tutor: 'luciana', end: 'pedra', cor: 'Tricolor', peso: 6.4, ultimo: 16, vets: ['ana', 'maria'] },
  { nome: 'Bob', esp: 'DOG', raca: null, sexo: 'MALE', meses: 110, tutor: 'roberto', end: 'hvu', cor: 'Caramelo', peso: 22.4, ultimo: 2, vets: ['maria', 'ana'] },
  { nome: 'Frida', esp: 'DOG', raca: 'Pug', sexo: 'FEMALE', meses: 74, tutor: 'patricia', end: 'hvu', cor: 'Caramelo', peso: 9.6, ultimo: 0, vets: ['maria', 'ana'] },
  { nome: 'Luna', esp: 'DOG', raca: 'Golden retriever', sexo: 'FEMALE', meses: 27, tutor: 'fernanda', end: 'pedra', cor: 'Caramelo', peso: 27.3, ultimo: 8, vets: ['ana', 'maria'] },
  { nome: 'Rex', esp: 'DOG', raca: 'Pastor alemão', sexo: 'MALE', meses: 86, tutor: 'fernanda', end: 'hvu', cor: 'Preto', peso: 36.5, ultimo: 31, vets: ['maria', 'ana'] },
  // ----- Gatos
  { nome: 'Mingau', esp: 'CAT', raca: 'Persa', sexo: 'MALE', meses: 38, tutor: 'marcos', end: 'hvu', cor: 'Branco', peso: 4.9, ultimo: 13, vets: ['maria', 'ana'] },
  { nome: 'Cleo', esp: 'CAT', raca: 'Siamês', sexo: 'FEMALE', meses: 30, tutor: 'luciana', end: 'pedra', cor: 'Cinza', peso: 3.4, ultimo: 3, vets: ['ana', 'maria'] },
  { nome: 'Simba', esp: 'CAT', raca: null, sexo: 'MALE', meses: 13, tutor: 'patricia', end: 'hvu', cor: 'Laranja', peso: 3.9, ultimo: 6, vets: ['maria', 'ana'] },
  { nome: 'Tom', esp: 'CAT', raca: null, sexo: 'MALE', meses: 146, tutor: 'fernanda', end: 'hvu', cor: 'Cinza', peso: 4.1, ultimo: 1, vets: ['maria', 'ana'] },
  // ----- Equinos
  { nome: 'Trovão', esp: 'EQUINE', raca: 'Crioulo', sexo: 'MALE', meses: 98, tutor: 'roberto', end: 'campus', cor: 'Baio', peso: 438, ultimo: 4, vets: ['francis', 'jaqueline'] },
  { nome: 'Estrela', esp: 'EQUINE', raca: 'Mangalarga Marchador', sexo: 'FEMALE', meses: 84, tutor: 'roberto', end: 'campus', cor: 'Alazão', peso: 421, ultimo: 0, vets: ['jaqueline', 'francis'] },
  { nome: 'Zeus', esp: 'EQUINE', raca: 'Árabe', sexo: 'MALE', meses: 132, tutor: 'patricia', end: 'campus', cor: 'Tordilho', peso: 452, ultimo: 7, vets: ['francis', 'jaqueline'] },
  { nome: 'Pampa', esp: 'EQUINE', raca: 'Quarto de milha', sexo: 'FEMALE', meses: 60, tutor: 'fernanda', end: 'campus', cor: 'Pampa', peso: 465, ultimo: 10, vets: ['jaqueline', 'francis'] },
]

interface MedidaSpec {
  t: MeasurementType
  v: number | 'auto'
  ctx?: MeasurementContext
  metodo?: string
  nota?: string
}

export function criarBancoInicial(agora: Date): Banco {
  const rnd = prng(20261207)
  let seq = 0
  const nid = (): string => idDet(`seed:${++seq}`)
  /** Data/hora relativa a hoje (hora local). */
  const quando = (diasAtras: number, hora = 9, minuto = 0): Date => {
    const d = new Date(agora)
    d.setDate(d.getDate() - diasAtras)
    d.setHours(hora, minuto, 0, 0)
    return d
  }

  const empresaId = idDet('company:unisul')
  const ends = {
    campus: idDet('address:campus-tubarao'),
    hvu: idDet('address:hvu-tubarao'),
    pedra: idDet('address:campus-pedra-branca'),
    viveiro: idDet('address:viveiro-ring-neck'),
  }
  const empresa: CompanyDto = {
    id: empresaId,
    legalName: 'Universidade do Sul de Santa Catarina',
    tradeName: 'Unisul',
    documentType: null,
    documentNumber: null,
    contactEmail: 'veterinaria@demo.petlives',
    contactPhone: null,
    status: 'ACTIVE',
    version: 1,
  }
  const endereco = (id: string, name: string, type: AddressDto['type'], rua: string | null, num: string | null, compl: string | null, bairro: string | null, cidade: string, cep: string | null): AddressDto => ({
    id, companyId: empresaId, name, type, street: rua, number: num, complement: compl, district: bairro, city: cidade, state: 'SC', country: 'BR', postalCode: cep, latitude: null, longitude: null, status: 'ACTIVE', version: 1,
  })
  const addresses: AddressDto[] = [
    endereco(ends.campus, 'Campus Tubarão', 'OTHER', 'Avenida José Acácio Moreira', '787', null, 'Dehon', 'Tubarão', '88704-000'),
    endereco(ends.hvu, 'Hospital Veterinário Unisul (HVU)', 'CLINIC', 'Avenida José Acácio Moreira', '787', 'Hospital Veterinário, Campus Tubarão', 'Dehon', 'Tubarão', '88704-000'),
    endereco(ends.pedra, 'Campus Pedra Branca', 'OTHER', 'Avenida Pedra Branca', '25', null, 'Cidade Universitária Pedra Branca', 'Palhoça', '88137-270'),
    endereco(ends.viveiro, 'Viveiro Ring Neck (Wagner e Dayana)', 'OTHER', null, null, 'Endereço do tutor omitido na demonstração', null, 'Tubarão', null),
  ]

  const tutorBase = (chave: string, nome: string, tel: string, email: string): TutorDto => ({
    id: idDet(`tutor:${chave}`), companyId: empresaId, name: nome, phone: tel, email, animalCount: 0, anonymized: false, version: 1,
  })
  const tutors: TutorDto[] = [
    tutorBase('wagner', 'Wagner', '(48) 90000-0101', 'wagner@demo.petlives'),
    tutorBase('dayana', 'Dayana', '(48) 90000-0102', 'dayana@demo.petlives'),
    tutorBase('marcos', 'Marcos Antônio Pereira', '(48) 90000-0103', 'marcos.pereira@demo.petlives'),
    tutorBase('luciana', 'Luciana Flores Machado', '(48) 90000-0104', 'luciana.machado@demo.petlives'),
    tutorBase('roberto', 'Roberto Schmitz', '(48) 90000-0105', 'roberto.schmitz@demo.petlives'),
    tutorBase('patricia', 'Patrícia Vieira Gomes', '(48) 90000-0106', 'patricia.gomes@demo.petlives'),
    tutorBase('fernanda', 'Fernanda Colombo', '(48) 90000-0107', 'fernanda.colombo@demo.petlives'),
  ]

  const todosEnd = Object.values(ends)
  const idUsuario = (email: string): string => idDet(`user:${email}`)
  const users: UsuarioRec[] = USUARIOS_DEMO.map((u, i) => {
    const vinculos: Record<string, string[]> = {
      'maria.bernardo@demo.petlives': todosEnd,
      'francis.pazini@demo.petlives': [ends.campus, ends.hvu, ends.viveiro],
      'jaqueline.seugling@demo.petlives': [ends.campus, ends.hvu, ends.viveiro],
      'ana.daniela@demo.petlives': [ends.hvu, ends.pedra, ends.viveiro],
      'observador@demo.petlives': [ends.hvu, ends.pedra],
      'wagner@demo.petlives': [ends.viveiro],
      'dayana@demo.petlives': [ends.viveiro],
    }
    return {
      id: idUsuario(u.email),
      name: u.nome,
      email: u.email,
      profile: u.perfil,
      status: 'ACTIVE' as const,
      tutorId: u.perfil === 'TUTOR' ? idDet(`tutor:${u.email.split('@')[0]}`) : null,
      companyIds: u.perfil === 'ADMIN' ? [] : [empresaId],
      addressIds: u.perfil === 'ADMIN' ? [] : (vinculos[u.email] ?? []),
      lastLoginAt: iso(quando(i % 4, 8 + (i % 5), 10 + i)),
      version: 1,
    }
  })
  const vet = (chave: string): UsuarioRec => users.find((u) => u.email.startsWith(chave)) as UsuarioRec

  const b: Banco = {
    versao: VERSAO_BANCO,
    geradoEm: dataLocal(agora),
    companies: [empresa],
    addresses,
    users,
    tutors,
    animals: [],
    encounters: [],
    measurements: [],
    anamneses: [],
    alerts: [],
    vaccinations: [],
    reproEvents: [],
    plans: [],
    executions: [],
    assessments: [],
    conflicts: [],
    audit: [],
    suggestions: [],
    exportRuns: [],
    catalogo: criarCatalogoEditavel(),
    versaoCatalogo: 1,
    proximoAudit: 1,
  }
  const leitura = criarCatalogoLeitura()

  // ------------------------------------------------------------------ animais
  const porNome = new Map<string, AnimalRec>()
  const idCor = (esp: string, nome: string): string => idDet(`coat:${esp}:${nome}`)
  const animaisOrdenados = [...ANIMAIS].sort((x, y) => (x.mae ? 1 : 0) - (y.mae ? 1 : 0)) // pais antes dos filhos
  let numeroAnilha = 100
  let numeroChip = 0
  for (const e of animaisOrdenados) {
    const nascimento = somarDias(agora, -Math.round(e.meses * 30.4))
    const req: AnimalCreateRequest = {
      id: idDet(`animal:${e.nome}:${e.esp}`),
      name: e.nome,
      speciesId: idDet(`species:${ESPECIES_NOME[e.esp]}`),
      breedKind: e.raca ? 'DEFINED' : 'UNDEFINED',
      ...(e.raca ? { breedId: idDet(`breed:${e.esp}:${e.raca}`) } : {}),
      sex: e.sexo,
      birthDate: dataLocal(nascimento),
      birthDateEstimated: e.esp === 'BIRD' && e.meses > 20,
      coatColorId: idCor(e.esp, e.cor),
      tutorId: idDet(`tutor:${e.tutor}`),
      addressId: ends[e.end],
      ...(e.mae ? { motherId: porNome.get(e.mae)?.id } : {}),
      ...(e.pai ? { fatherId: porNome.get(e.pai)?.id } : {}),
      identifiers:
        e.esp === 'BIRD'
          ? [{ type: 'OTHER', value: `Anilha ${String(++numeroAnilha).padStart(4, '0')}/${ANILHAS_ANO(e.meses)}`, appliedAt: dataLocal(somarDias(nascimento, 10)) }]
          : [{ type: 'MICROCHIP', value: `98100${String(7_000_000 + ++numeroChip * 137).padStart(10, '0')}` }],
    }
    const rec = criarAnimalRec(b, req, { userId: vet(e.vets[0]).id, agora: somarDias(agora, -e.meses * 30 + 5), novoId: nid, validado: true })
    rec.createdAt = iso(somarDias(agora, -Math.min(e.meses * 30, 240)))
    rec.updatedAt = rec.createdAt
    if (e.esp === 'BIRD' && e.nome === 'Luck') rec.markingsDescription = 'Colar preto bem definido, marca clara na cauda.'
    if (e.esp === 'DOG' && e.nome === 'Bob') rec.markingsDescription = 'Cicatriz na orelha esquerda.'
    porNome.set(e.nome, rec)
  }
  // Animal cadastrado pelo tutor, ainda sem validação do veterinário (mostra o selo "pendente").
  const novoPelaTutora = criarAnimalRec(
    b,
    {
      id: idDet('animal:Amendoim:BIRD'),
      name: 'Amendoim',
      speciesId: idDet('species:BIRD'),
      breedKind: 'DEFINED',
      breedId: idDet(`breed:BIRD:${NOME_RACA_RING_NECK}`),
      sex: 'UNKNOWN',
      birthDate: dataLocal(somarDias(agora, -75)),
      birthDateEstimated: true,
      coatColorId: idCor('BIRD', 'Verde (selvagem)'),
      tutorId: idDet('tutor:dayana'),
      addressId: ends.viveiro,
    },
    { userId: idUsuario('dayana@demo.petlives'), agora: somarDias(agora, -2), novoId: nid, validado: false },
  )
  novoPelaTutora.createdAt = iso(quando(2, 16, 20))

  const A = (nome: string): AnimalRec => porNome.get(nome) as AnimalRec

  // ------------------------------------------------------------------ atendimentos
  const ANAMNESES: Record<string, Record<string, Record<string, unknown>>> = {
    rotina: {
      COMPLAINT: { REASON: 'Consulta de rotina / check-up', COMPLAINT_EVOLUTION: 'Estável' },
      FEEDING: { APPETITE: 'Normal', WATER_INTAKE: 'Normal' },
      BEHAVIOR_EXCRETA: { BEHAVIOR: 'Normal', FECES: 'Normais' },
    },
    ave: {
      COMPLAINT: { REASON: 'Acompanhamento nutricional', COMPLAINT_EVOLUTION: 'Estável' },
      FEEDING: { DIET_TYPE: ['Ração seca', 'Sementes/mistura'], APPETITE: 'Normal', WATER_INTAKE: 'Normal' },
      PREVENTIVE: { DEWORMED: 'Sim', LAST_DEWORMING: '3 a 6 meses' },
      ENVIRONMENT: { HOUSING: 'Gaiola/viveiro', OTHER_ANIMALS: ['Mesma espécie'], CONTACTS_SICK: 'Não' },
      BEHAVIOR_EXCRETA: { BEHAVIOR: 'Normal', FECES: 'Normais' },
    },
    queixa: {
      COMPLAINT: { REASON: 'Queixa clínica', COMPLAINT_DURATION: '1 a 3 dias', COMPLAINT_EVOLUTION: 'Piorando', COMPLAINT_SIGNS: ['Apatia'] },
      FEEDING: { APPETITE: 'Diminuído', WATER_INTAKE: 'Normal' },
      BEHAVIOR_EXCRETA: { BEHAVIOR: 'Apático', FECES: 'Pastosas' },
    },
  }

  const centro = (a: AnimalRec, t: MeasurementType, via: string | null, dataRef: Date): number => {
    const q = t === 'TEMPERATURE' ? 'TEMPERATURE' : t === 'HEART_RATE' ? 'HEART_RATE' : 'RESPIRATORY_RATE'
    const ref = faixaDeReferencia(b, a, q, via, grupoEtario(b, a, dataRef))
    if (!ref || ref.min === null || ref.max === null) return t === 'TEMPERATURE' ? 38.5 : 60
    const v = ref.min + (ref.max - ref.min) * (0.32 + 0.36 * rnd())
    return t === 'TEMPERATURE' ? arredondar(v, 1) : Math.round(v)
  }

  const medidasPadrao = (a: AnimalRec, peso: number): MedidaSpec[] => {
    const ave = especieLinha(b, a.speciesId)?.code === 'BIRD'
    return [
      { t: 'TEMPERATURE', v: 'auto', metodo: ave ? 'CLOACAL' : 'RECTAL' },
      { t: 'HEART_RATE', v: 'auto', metodo: 'AUSCULTATION' },
      { t: 'RESPIRATORY_RATE', v: 'auto', metodo: 'OBSERVATION' },
      { t: 'WEIGHT', v: peso, metodo: 'SCALE' },
      { t: 'BCS', v: ave ? 3 : 5 },
    ]
  }

  const casasPeso = (kg: number): number => (kg < 1 ? 3 : kg < 50 ? 1 : 0)
  const jitterPeso = (base: number, fator = 0.025): number => arredondar(base * (1 + (rnd() - 0.5) * 2 * fator), casasPeso(base))

  const atender = (a: AnimalRec, diasAtras: number, vetChave: Chave, motivo: string, medidas: MedidaSpec[], opc: { hora?: number; notas?: string; anam?: keyof typeof ANAMNESES; livre?: string } = {}) => {
    const v = vet(vetChave)
    const ini = quando(diasAtras, opc.hora ?? 8 + Math.floor(rnd() * 8), Math.floor(rnd() * 5) * 10)
    const enc = abrirAtendimentoRec(b, { id: idDet(`enc:${a.id}:${diasAtras}:${motivo}`), animal: a, vetId: v.id, reason: motivo, startedAt: iso(ini) })
    const resultados = medidas.map((m, i) => {
      const via = m.metodo ?? null
      const valor = m.v === 'auto' ? centro(a, m.t, via, ini) : m.v
      const evento = new Date(ini.getTime() + (3 + i * 2) * 60_000)
      return gravarAfericao(b, {
        animal: a,
        encounterId: enc.id,
        userId: v.id,
        agora: evento,
        novoId: nid,
        corpo: { id: idDet(`m:${enc.id}:${m.t}`), type: m.t, numericValue: valor, unit: m.t === 'TEMPERATURE' ? 'degC' : m.t === 'HEART_RATE' ? 'bpm' : m.t === 'RESPIRATORY_RATE' ? 'mpm' : m.t === 'WEIGHT' ? 'kg' : m.t === 'BCS' ? 'score' : 's', ...(via ? { method: via } : {}), context: m.ctx ?? 'REST', ...(m.nota ? { note: m.nota } : {}), eventAt: iso(evento) },
      })
    })
    if (opc.anam) {
      b.anamneses.push({
        id: idDet(`an:${enc.id}`),
        encounterId: enc.id,
        template: { id: idDet('anamnesis:GENERAL'), code: 'ANAMNESIS-GENERAL', ruleVersion: 1 },
        answers: ANAMNESES[opc.anam],
        freeText: opc.livre ?? null,
        authorship: autoria(b, v.id, new Date(ini.getTime() + 8 * 60_000)),
        previousVersionId: null,
        correctionReason: null,
        divergentCorrection: false,
        corrected: false,
      })
    }
    enc.status = 'FINISHED'
    enc.finishedAt = iso(new Date(ini.getTime() + 24 * 60_000))
    enc.notes = opc.notas ?? null
    return { enc, resultados }
  }

  // Rotina de cada animal: dois a três atendimentos normais, o último "ultimo" dias atrás.
  for (const e of ANIMAIS) {
    const a = A(e.nome)
    const ultimo = e.ultimo
    const motivoRotina = e.esp === 'BIRD' ? 'Check-up do viveiro' : 'Consulta de rotina'
    const mais: number[] = e.esp === 'BIRD' ? [ultimo + 46 + Math.floor(rnd() * 20), ultimo + 105 + Math.floor(rnd() * 25)] : [ultimo + 52 + Math.floor(rnd() * 20), ultimo + 118 + Math.floor(rnd() * 30)]
    for (const [i, d] of mais.entries()) {
      if (quando(d).getTime() < new Date(a.birthDate ?? 0).getTime() + 5 * 86_400_000) continue
      atender(a, d, e.vets[i % 2], motivoRotina, medidasPadrao(a, jitterPeso(e.peso, 0.02)), { anam: e.esp === 'BIRD' ? 'ave' : 'rotina' })
    }
    // Atendimento mais recente: pode ter ocorrências específicas (abaixo); aqui só o caso normal.
    const especial = ['Pipoca', 'Pingo', 'Lua', 'Zeca', 'Mel', 'Frida', 'Bob', 'Thor', 'Tom', 'Zeus', 'Estrela', 'Spike'].includes(e.nome)
    if (!especial) atender(a, ultimo, e.vets[0], e.esp === 'BIRD' ? 'Revisão de rotina' : 'Retorno', medidasPadrao(a, jitterPeso(e.peso, 0.015)), { anam: ultimo % 2 === 0 ? 'rotina' : undefined, notas: ultimo === 0 ? 'Sem alterações. Retorno em 60 dias.' : undefined })
  }

  // ------------------------------------------------------------------ ocorrências marcantes
  const base = (n: string) => A(n)
  // Pipoca: perda de peso de 12% em 11 dias (alerta crítico de tendência).
  atender(base('Pipoca'), 11, 'maria', 'Acompanhamento nutricional', medidasPadrao(base('Pipoca'), 0.098), { anam: 'ave' })
  atender(base('Pipoca'), 1, 'jaqueline', 'Retorno: perda de peso', [{ t: 'WEIGHT', v: 0.086, metodo: 'SCALE' }, { t: 'TEMPERATURE', v: 40.9, metodo: 'CLOACAL' }, { t: 'BCS', v: 2 }], { anam: 'queixa', livre: 'Penas eriçadas e redução do consumo de sementes nos últimos 4 dias. Orientado reforço de dieta, fonte de calor e novo peso em 48 h.', notas: 'Ave jovem, em observação. Reavaliar peso em 48 horas.' })
  // Pingo: perda de peso de 7,5% (atenção).
  atender(base('Pingo'), 9, 'maria', 'Acompanhamento nutricional', medidasPadrao(base('Pingo'), 0.12), { anam: 'ave' })
  atender(base('Pingo'), 2, 'maria', 'Retorno', [{ t: 'WEIGHT', v: 0.111, metodo: 'SCALE' }, { t: 'TEMPERATURE', v: 'auto', metodo: 'CLOACAL' }, { t: 'HEART_RATE', v: 'auto', metodo: 'AUSCULTATION' }], { notas: 'Filhote em desmame; reforçar papinha.' })
  // Lua: FC acima da faixa em repouso (atenção).
  atender(base('Lua'), 3, 'maria', 'Check-up do viveiro', [{ t: 'TEMPERATURE', v: 41.2, metodo: 'CLOACAL' }, { t: 'HEART_RATE', v: 520, metodo: 'AUSCULTATION' }, { t: 'RESPIRATORY_RATE', v: 'auto', metodo: 'OBSERVATION' }, { t: 'WEIGHT', v: 0.112, metodo: 'SCALE' }], { anam: 'ave' })
  // Zeca: FC alta sob contenção (rebaixada para informativo).
  atender(base('Zeca'), 2, 'maria', 'Revisão de rotina', [{ t: 'TEMPERATURE', v: 41.0, metodo: 'CLOACAL' }, { t: 'HEART_RATE', v: 488, metodo: 'AUSCULTATION', ctx: 'RESTRAINT_STRESS' }, { t: 'WEIGHT', v: 0.131, metodo: 'SCALE' }])
  // Mel: ECC baixo (atenção).
  atender(base('Mel'), 4, 'maria', 'Acompanhamento nutricional', [...medidasPadrao(base('Mel'), 0.099).filter((m) => m.t !== 'BCS'), { t: 'BCS', v: 2 }], { anam: 'ave', livre: 'Quilha proeminente. Ajustar dieta (mais frutas e sementes oleaginosas moderadas).' })
  // Spike: normal e recente (sem alerta).
  atender(base('Spike'), 1, 'jaqueline', 'Revisão de rotina', medidasPadrao(base('Spike'), 0.133))
  atender(base('Spike'), 52, 'maria', 'Check-up do viveiro', medidasPadrao(base('Spike'), 0.131), { anam: 'ave' })
  // Nico: hipertermia antiga (crítico, depois resolvido).
  atender(base('Nico'), 62, 'maria', 'Queixa clínica', [{ t: 'TEMPERATURE', v: 43.7, metodo: 'CLOACAL' }, { t: 'HEART_RATE', v: 'auto', metodo: 'AUSCULTATION' }, { t: 'WEIGHT', v: 0.12, metodo: 'SCALE' }], { anam: 'queixa', notas: 'Tarde muito quente no viveiro; reaferição após 30 minutos de sombra: 41,0 °C.' })
  // Cães e gatos.
  atender(base('Frida'), 0, 'maria', 'Retorno respiratório', [{ t: 'TEMPERATURE', v: 39.7, metodo: 'RECTAL' }, { t: 'HEART_RATE', v: 118, metodo: 'AUSCULTATION' }, { t: 'RESPIRATORY_RATE', v: 54, metodo: 'OBSERVATION' }, { t: 'WEIGHT', v: 10.4, metodo: 'SCALE' }, { t: 'BCS', v: 7 }], { anam: 'queixa', livre: 'Ronco e respiração ruidosa após passeio. Orientado controle de peso e evitar calor.' })
  atender(base('Frida'), 70, 'ana', 'Consulta de rotina', medidasPadrao(base('Frida'), 9.9), { anam: 'rotina' })
  atender(base('Bob'), 21, 'maria', 'Consulta de rotina', medidasPadrao(base('Bob'), 24.0), { anam: 'rotina' })
  atender(base('Bob'), 2, 'maria', 'Acompanhamento de peso', [{ t: 'WEIGHT', v: 22.4, metodo: 'SCALE' }, { t: 'TEMPERATURE', v: 'auto', metodo: 'RECTAL' }, { t: 'HEART_RATE', v: 'auto', metodo: 'AUSCULTATION' }, { t: 'BCS', v: 4 }], { anam: 'queixa', notas: 'Cão sênior com perda de peso gradual. Solicitados exames de sangue.' })
  atender(base('Thor'), 40, 'maria', 'Consulta de rotina', medidasPadrao(base('Thor'), 32.4), { anam: 'rotina' })
  const t5 = atender(base('Thor'), 5, 'maria', 'Retorno após corrida', [{ t: 'TEMPERATURE', v: 39.4, metodo: 'RECTAL', ctx: 'POST_EXERCISE' }, { t: 'HEART_RATE', v: 'auto', metodo: 'AUSCULTATION' }, { t: 'RESPIRATORY_RATE', v: 'auto', metodo: 'OBSERVATION' }, { t: 'WEIGHT', v: 33.9, metodo: 'SCALE' }], { anam: 'rotina' })
  // Correção de peso (erro de digitação na balança): versão original preservada.
  const pesoOriginal = t5.resultados.find((r) => r.medicao.type === 'WEIGHT')?.medicao
  if (pesoOriginal) {
    gravarAfericao(b, { animal: base('Thor'), encounterId: t5.enc.id, userId: vet('maria').id, agora: quando(4, 10, 15), novoId: nid, anterior: pesoOriginal, motivo: 'Erro de leitura na balança; pesagem repetida.', corpo: { id: idDet('m:corr:thor-peso'), type: 'WEIGHT', numericValue: 32.9, unit: 'kg', method: 'SCALE', context: 'REST', eventAt: pesoOriginal.authorship.eventAt } })
  }
  atender(base('Tom'), 1, 'maria', 'Queixa clínica: apatia', [{ t: 'TEMPERATURE', v: 39.0, metodo: 'RECTAL' }, { t: 'HEART_RATE', v: 'auto', metodo: 'AUSCULTATION' }, { t: 'RESPIRATORY_RATE', v: 'auto', metodo: 'OBSERVATION' }, { t: 'WEIGHT', v: 4.0, metodo: 'SCALE' }, { t: 'HYDRATION', v: 7 }], { anam: 'queixa', livre: 'Gato idoso, menos ativo, bebendo mais água. Solicitado painel renal.' })
  atender(base('Tom'), 75, 'ana', 'Consulta de rotina', medidasPadrao(base('Tom'), 4.2), { anam: 'rotina' })
  atender(base('Bella'), 78, 'ana', 'Queixa clínica', [{ t: 'TEMPERATURE', v: 39.8, metodo: 'RECTAL' }, { t: 'HEART_RATE', v: 'auto', metodo: 'AUSCULTATION' }, { t: 'WEIGHT', v: 6.5, metodo: 'SCALE' }], { anam: 'queixa' })
  atender(base('Rex'), 84, 'maria', 'Retorno pós-exercício', [{ t: 'TEMPERATURE', v: 'auto', metodo: 'RECTAL' }, { t: 'HEART_RATE', v: 168, metodo: 'AUSCULTATION' }, { t: 'WEIGHT', v: 36.8, metodo: 'SCALE' }], { anam: 'rotina' })
  // Equinos.
  atender(base('Zeus'), 7, 'francis', 'Avaliação de cólica', [{ t: 'TEMPERATURE', v: 38.0, metodo: 'RECTAL' }, { t: 'HEART_RATE', v: 64, metodo: 'AUSCULTATION' }, { t: 'RESPIRATORY_RATE', v: 'auto', metodo: 'OBSERVATION' }, { t: 'CRT', v: 3.1 }], { anam: 'queixa', livre: 'Cólica espasmódica; tratada com analgesia e dieta controlada. Boa resposta, em acompanhamento.', notas: 'Reavaliar em 24 h.' })
  atender(base('Zeus'), 70, 'jaqueline', 'Consulta de rotina', [...medidasPadrao(base('Zeus'), 452)], { anam: 'rotina' })
  // Estrela e Trovão com atendimento de hoje/rotina.
  atender(base('Estrela'), 0, 'jaqueline', 'Acompanhamento gestacional', [{ t: 'TEMPERATURE', v: 'auto', metodo: 'RECTAL' }, { t: 'HEART_RATE', v: 'auto', metodo: 'AUSCULTATION' }, { t: 'RESPIRATORY_RATE', v: 'auto', metodo: 'OBSERVATION' }, { t: 'WEIGHT', v: 498, metodo: 'SCALE' }, { t: 'BCS', v: 6 }], { anam: 'rotina', livre: 'Égua com 300 dias de gestação, sem alterações. Úbere em desenvolvimento.', notas: 'Preparar maternidade para as próximas semanas.' })
  atender(base('Estrela'), 60, 'francis', 'Ultrassonografia', medidasPadrao(base('Estrela'), 480), { anam: 'rotina' })
  atender(base('Trovão'), 4, 'francis', 'Revisão de rotina', medidasPadrao(base('Trovão'), 438), { anam: 'rotina' })
  atender(base('Trovão'), 110, 'jaqueline', 'Consulta de rotina', medidasPadrao(base('Trovão'), 441))
  atender(base('Trovão'), 25, 'francis', 'Retorno', medidasPadrao(base('Trovão'), 436))
  atender(base('Trovão'), 12, 'francis', 'Pesagem de acompanhamento', [{ t: 'WEIGHT', v: 440, metodo: 'SCALE' }])

  // Conflito de correção divergente: duas correções diferentes do mesmo peso do Zeus.
  const encZeus = b.encounters.find((x) => x.animalId === A('Zeus').id && x.status === 'FINISHED' && x.reason === 'Consulta de rotina') as NonNullable<Banco['encounters'][number]>
  const pesoZeus = b.measurements.find((m) => m.encounterId === encZeus.id && m.type === 'WEIGHT' && !m.corrected)
  if (pesoZeus) {
    const c1 = gravarAfericao(b, { animal: A('Zeus'), encounterId: encZeus.id, userId: vet('francis').id, agora: quando(60, 11), novoId: nid, anterior: pesoZeus, motivo: 'Pesagem repetida com fita de pesagem.', corpo: { id: idDet('m:corr:zeus-1'), type: 'WEIGHT', numericValue: 442, unit: 'kg', method: 'SCALE', context: 'REST', eventAt: pesoZeus.authorship.eventAt } }).medicao
    const c2 = gravarAfericao(b, { animal: A('Zeus'), encounterId: encZeus.id, userId: vet('jaqueline').id, agora: quando(60, 12), novoId: nid, anterior: pesoZeus, motivo: 'Erro de digitação do peso original.', corpo: { id: idDet('m:corr:zeus-2'), type: 'WEIGHT', numericValue: 462, unit: 'kg', method: 'SCALE', context: 'REST', eventAt: pesoZeus.authorship.eventAt } }).medicao
    pesoZeus.corrected = true
    c1.divergentCorrection = true
    c2.divergentCorrection = true
    b.conflicts.push({
      id: idDet('conflito:zeus-peso'),
      kind: 'DIVERGENT_CORRECTION',
      entity: 'measurement',
      entityId: pesoZeus.id,
      entityLabel: 'Peso de Zeus (aferição)',
      field: null,
      fieldLabel: null,
      serverValue: null,
      clientValue: null,
      currentValue: null,
      competingVersions: [c1, c2].map((c) => ({ id: c.id, data: { numericValue: c.numericValue, unit: c.unit, method: c.method }, author: c.authorship.author, recordedAt: c.authorship.recordedAt, correctionReason: c.correctionReason })),
      clientAuthor: autorRef(b, vet('jaqueline').id),
      serverAuthor: autorRef(b, vet('francis').id),
      detectedAt: iso(quando(2, 15, 40)),
      sourceDevice: 'APP_ANDROID',
      state: 'OPEN',
      resolution: null,
      resolvedValue: null,
      resolvedBy: null,
      resolvedAt: null,
    })
  }
  // Conflito de campo: data de nascimento divergente (cadastro editado no aplicativo e no portal).
  const chico = A('Chico')
  b.conflicts.push({
    id: idDet('conflito:chico-nasc'),
    kind: 'FIELD',
    entity: 'animal',
    entityId: chico.id,
    entityLabel: 'Chico (animal)',
    field: 'birthDate',
    fieldLabel: 'Data de nascimento',
    serverValue: chico.birthDate,
    clientValue: dataLocal(somarDias(new Date(`${chico.birthDate}T12:00:00`), -9)),
    currentValue: chico.birthDate,
    competingVersions: null,
    clientAuthor: autorRef(b, vet('ana').id),
    serverAuthor: autorRef(b, vet('maria').id),
    detectedAt: iso(quando(1, 17, 5)),
    sourceDevice: 'APP_ANDROID',
    state: 'OPEN',
    resolution: null,
    resolvedValue: null,
    resolvedBy: null,
    resolvedAt: null,
  })
  // Um conflito já resolvido, para a aba "Resolvidos".
  b.conflicts.push({
    id: idDet('conflito:bob-cor'),
    kind: 'FIELD',
    entity: 'animal',
    entityId: A('Bob').id,
    entityLabel: 'Bob (animal)',
    field: 'markingsDescription',
    fieldLabel: 'Marcas e sinais',
    serverValue: 'Cicatriz na orelha esquerda.',
    clientValue: 'Cicatriz na orelha direita.',
    currentValue: 'Cicatriz na orelha esquerda.',
    competingVersions: null,
    clientAuthor: autorRef(b, vet('ana').id),
    serverAuthor: autorRef(b, vet('maria').id),
    detectedAt: iso(quando(20, 10)),
    sourceDevice: 'APP_ANDROID',
    state: 'RESOLVED',
    resolution: 'KEEP_SERVER',
    resolvedValue: 'Cicatriz na orelha esquerda.',
    resolvedBy: autorRef(b, vet('maria').id),
    resolvedAt: iso(quando(19, 9, 30)),
  })

  // ------------------------------------------------------------------ vacinas
  const vacId = (codigo: string): string => idDet(`vaccine:${codigo}`)
  const aplicar = (nome: string, codigo: string, diasAtras: number, vetChave: Chave, lote: string, fab: string): void => {
    const a = A(nome)
    const vac = b.catalogo.vaccines.find((v) => v.id === vacId(codigo))
    if (!vac) return
    registrarVacinacao(b, {
      id: idDet(`vac:${nome}:${codigo}:${diasAtras}`),
      animal: a,
      animalId: a.id,
      vaccineId: vacId(codigo),
      doseKind: 'BOOSTER',
      manufacturer: fab,
      lotNumber: lote,
      lotExpiryDate: dataLocal(somarDias(quando(diasAtras), 540)),
      route: 'SC',
      eventAt: iso(quando(diasAtras, 10, 20)),
      userId: vet(vetChave).id,
      agora: quando(diasAtras, 10, 20),
      novoId: nid,
    })
  }
  aplicar('Thor', 'V8_V10', 365 - 12, 'maria', 'VC2601', 'Laboratório Demo')
  aplicar('Thor', 'RAIVA_CAO', 365 - 8, 'maria', 'RB4410', 'Laboratório Demo')
  aplicar('Thor', 'RAIVA_CAO', 365 * 2 - 8, 'maria', 'RB3320', 'Laboratório Demo')
  aplicar('Bella', 'V8_V10', 365 - 11, 'ana', 'VC2599', 'Laboratório Demo')
  aplicar('Bella', 'RAIVA_CAO', 150, 'ana', 'RB4402', 'Laboratório Demo')
  aplicar('Bob', 'RAIVA_CAO', 365 + 22, 'maria', 'RB3101', 'Laboratório Demo')
  aplicar('Bob', 'V8_V10', 200, 'maria', 'VC2480', 'Laboratório Demo')
  aplicar('Frida', 'V8_V10', 120, 'ana', 'VC2577', 'Laboratório Demo')
  aplicar('Frida', 'RAIVA_CAO', 120, 'ana', 'RB4395', 'Laboratório Demo')
  aplicar('Luna', 'V8_V10', 90, 'ana', 'VC2590', 'Laboratório Demo')
  aplicar('Luna', 'RAIVA_CAO', 90, 'ana', 'RB4399', 'Laboratório Demo')
  aplicar('Rex', 'V8_V10', 365 + 9, 'maria', 'VC2301', 'Laboratório Demo')
  aplicar('Rex', 'RAIVA_CAO', 300, 'maria', 'RB4101', 'Laboratório Demo')
  aplicar('Mingau', 'V4', 365 - 20, 'maria', 'FV1188', 'Laboratório Demo')
  aplicar('Mingau', 'RAIVA_GATO', 365 - 20, 'maria', 'RG0721', 'Laboratório Demo')
  aplicar('Cleo', 'V4', 200, 'ana', 'FV1201', 'Laboratório Demo')
  aplicar('Cleo', 'RAIVA_GATO', 200, 'ana', 'RG0733', 'Laboratório Demo')
  aplicar('Simba', 'V4', 365 + 4, 'maria', 'FV1010', 'Laboratório Demo')
  aplicar('Tom', 'RAIVA_GATO', 330, 'ana', 'RG0690', 'Laboratório Demo')
  aplicar('Trovão', 'INFLUENZA_EQU', 180 - 21, 'francis', 'EQ7721', 'Laboratório Demo')
  aplicar('Trovão', 'TETANO_EQU', 330, 'francis', 'EQ6610', 'Laboratório Demo')
  aplicar('Estrela', 'INFLUENZA_EQU', 150, 'jaqueline', 'EQ7702', 'Laboratório Demo')
  aplicar('Estrela', 'RAIVA_EQU', 365 - 25, 'jaqueline', 'EQ6803', 'Laboratório Demo')
  aplicar('Zeus', 'INFLUENZA_EQU', 180 + 33, 'francis', 'EQ7501', 'Laboratório Demo')
  aplicar('Pampa', 'RAIVA_EQU', 365 + 31, 'jaqueline', 'EQ6701', 'Laboratório Demo')
  aplicar('Pampa', 'TETANO_EQU', 200, 'jaqueline', 'EQ6620', 'Laboratório Demo')
  // Correção de lote (versão anterior preservada).
  const vacThorAnterior = b.vaccinations.find((v) => v.animal.id === A('Bella').id && v.vaccine.code === 'V8_V10')
  if (vacThorAnterior) {
    registrarVacinacao(b, {
      id: idDet('vac:corr:bella-v8'), animal: A('Bella'), animalId: A('Bella').id, vaccineId: vacId('V8_V10'), doseKind: 'BOOSTER', manufacturer: 'Laboratório Demo', lotNumber: 'VC2595',
      lotExpiryDate: vacThorAnterior.lotExpiryDate ?? undefined, route: 'SC', eventAt: vacThorAnterior.authorship.eventAt, userId: vet('maria').id, agora: quando(10, 14), novoId: nid, anterior: vacThorAnterior, motivo: 'Número do lote digitado errado (conferido no frasco).',
    })
  }

  // ------------------------------------------------------------------ reprodução
  const repro = (nome: string, vetChave: Chave, diasAtras: number, extra: Partial<Parameters<typeof registrarEventoReprodutivo>[1]> & { type: Parameters<typeof registrarEventoReprodutivo>[1]['type'] }): void => {
    const a = A(nome)
    registrarEventoReprodutivo(b, { id: idDet(`rep:${nome}:${extra.type}:${diasAtras}`), animalId: a.id, animal: a, eventAt: iso(quando(diasAtras, 11)), userId: vet(vetChave).id, agora: quando(diasAtras, 11), novoId: nid, ...extra }, () => a)
  }
  repro('Estrela', 'jaqueline', 300, { type: 'NATURAL_MATING', sireExternal: { name: 'Garanhão Pé de Serra', registry: 'ABCCMM 00123' } })
  repro('Estrela', 'jaqueline', 270, { type: 'PREGNANCY_DIAGNOSIS', diagnosisMethod: 'ULTRASOUND', diagnosisResult: 'POSITIVE', gestationalAgeDays: 30 })
  repro('Luna', 'ana', 45, { type: 'ARTIFICIAL_INSEMINATION', sireExternal: { name: 'Apolo (banco de sêmen)' }, semenCode: 'GR-2201', technicianName: 'Equipe de reprodução' })
  repro('Luna', 'ana', 27, { type: 'PREGNANCY_DIAGNOSIS', diagnosisMethod: 'ULTRASOUND', diagnosisResult: 'POSITIVE', gestationalAgeDays: 18 })
  repro('Frida', 'ana', 20, { type: 'HEAT', note: 'Cio observado pela tutora; sem cobertura.' })
  repro('Cleo', 'ana', 40, { type: 'BIRTH', birthType: 'EUTOCIC', offspringTotal: 4, offspringAlive: 4, offspringStillborn: 0, note: 'Parto sem intercorrências.' })

  // ------------------------------------------------------------------ plano alimentar
  const alimento = (nome: string): string => idDet(`food:${nome}`)
  const plano = (nome: string, vetChave: Chave, inicioDias: number, meta: FeedingGoal, instr: string, itens: { alimento: string; qtd: number; un: 'g' | 'kg' | 'mL'; horas: string[]; notas?: string }[], motivoNovaVersao?: string): void => {
    const a = A(nome)
    const planoId = idDet(`plano:${nome}`)
    const reg = { id: planoId, animalId: a.id, status: 'ACTIVE' as const, versions: [] as ReturnType<typeof montarVersaoPlano>[] }
    const v = montarVersaoPlano(b, null, {
      input: { id: idDet(`planov:${nome}:1`), validFrom: dataLocal(quando(inicioDias)), goal: meta, instructions: instr, prescribedAt: iso(quando(inicioDias, 10)), items: itens.map((i, n) => ({ id: idDet(`planoi:${nome}:${n}`), foodId: alimento(i.alimento), quantity: i.qtd, unit: i.un, scheduleTimes: i.horas, notes: i.notas })) },
      userId: vet(vetChave).id, agora: quando(inicioDias, 10), novoId: nid,
    })
    reg.versions.push(v)
    b.plans.push(reg)
    void motivoNovaVersao
  }
  plano('Pingo', 'maria', 8, 'WEIGHT_GAIN', 'Reforçar a oferta de alimento úmido e pesar a cada 48 horas.', [
    { alimento: 'Ração extrusada para aves', qtd: 12, un: 'g', horas: ['07:30', '17:00'] },
    { alimento: 'Frutas', qtd: 8, un: 'g', horas: ['12:00'], notas: 'Maçã e mamão, sem sementes.' },
  ])
  plano('Pipoca', 'jaqueline', 1, 'RECOVERY', 'Dieta de recuperação com fonte de calor; pesar a cada 48 horas.', [
    { alimento: 'Ração extrusada para aves', qtd: 10, un: 'g', horas: ['07:30', '12:30', '17:30'] },
    { alimento: 'Mistura de sementes', qtd: 5, un: 'g', horas: ['17:30'], notas: 'Oleaginosas em pequena quantidade.' },
  ])
  plano('Luck', 'maria', 40, 'MAINTENANCE', 'Manutenção; variar frutas e verduras ao longo da semana.', [
    { alimento: 'Ração extrusada para aves', qtd: 14, un: 'g', horas: ['07:30', '17:00'] },
    { alimento: 'Verduras folhosas', qtd: 10, un: 'g', horas: ['12:00'] },
  ])
  plano('Bob', 'maria', 2, 'WEIGHT_GAIN', 'Dieta de alta digestibilidade; reavaliar peso em 14 dias.', [
    { alimento: 'Ração terapêutica (dieta coadjuvante)', qtd: 260, un: 'g', horas: ['07:00', '19:00'] },
  ])
  plano('Frida', 'maria', 70, 'WEIGHT_LOSS', 'Redução calórica, sem petiscos fora do plano.', [
    { alimento: 'Ração seca adulto', qtd: 110, un: 'g', horas: ['07:30', '18:30'] },
  ])
  plano('Trovão', 'francis', 100, 'MAINTENANCE', 'Feno à vontade e concentrado em duas refeições.', [
    { alimento: 'Feno (grandes animais)', qtd: 6, un: 'kg', horas: ['06:30', '17:30'] },
    { alimento: 'Concentrado / ração balanceada', qtd: 2, un: 'kg', horas: ['06:30', '17:30'] },
  ])
  // Execuções dos últimos dias (tutor ou veterinário); hoje fica uma refeição pendente/atrasada.
  const hoje0 = new Date(agora)
  for (const pl of b.plans) {
    const a = b.animals.find((x) => x.id === pl.animalId) as AnimalRec
    const tutorUser = users.find((u) => u.tutorId && u.tutorId === a.tutorId)
    const executor = tutorUser ?? vet(ANIMAIS.find((x) => x.nome === a.name)?.vets[0] ?? 'maria')
    for (const v of pl.versions) {
      for (const it of v.items) {
        for (let dia = 6; dia >= 0; dia--) {
          for (const hora of it.scheduleTimes) {
            const [h, m] = hora.split(':').map(Number)
            const prog = quando(dia, h, m)
            if (prog.getTime() > hoje0.getTime() - 45 * 60_000) continue
            if (prog < new Date(`${v.validFrom}T00:00:00`)) continue
            const r = rnd()
            const status = r < 0.82 ? 'DONE' : r < 0.93 ? 'PARTIAL' : 'NOT_DONE'
            marcarExecucaoAlimentar(b, {
              id: idDet(`exec:${it.id}:${dia}:${hora}`), planItemId: it.id, scheduledAt: iso(prog), status,
              ...(status === 'PARTIAL' ? { actualQuantity: Math.round(it.quantity * 0.6) } : {}),
              ...(status === 'NOT_DONE' ? { notDoneReason: 'Animal recusou o alimento' } : {}),
              eventAt: iso(new Date(prog.getTime() + 8 * 60_000)), userId: executor.id, agora: new Date(prog.getTime() + 8 * 60_000), novoId: nid,
              origem: tutorUser ? 'TUTOR_PORTAL' : 'WEB_PORTAL',
            })
          }
        }
      }
    }
  }

  // ------------------------------------------------------------------ avaliações ambientais
  const itensAmb = leitura.environmentChecklistItems
  const avaliar = (addressId: string, diasAtras: number, vetChave: Chave, nota: string, sobrescritas: Record<string, 'ADEQUATE' | 'PARTIAL' | 'INADEQUATE' | 'NOT_APPLICABLE'>, padrao: 'ADEQUATE' | 'PARTIAL' = 'ADEQUATE'): void => {
    registrarAvaliacao(b, {
      id: idDet(`aval:${addressId}:${diasAtras}`),
      addressId,
      userId: vet(vetChave).id,
      eventAt: iso(quando(diasAtras, 14)),
      agora: quando(diasAtras, 14, 30),
      overallNote: nota,
      items: itensAmb.map((i) => ({ checklistItemId: i.id, rating: sobrescritas[i.code] ?? padrao, ...(sobrescritas[i.code] === 'INADEQUATE' ? { note: 'Ação corretiva combinada com os tutores.' } : {}) })),
      novoId: nid,
    })
  }
  avaliar(ends.viveiro, 58, 'maria', 'Primeira avaliação do viveiro. Bebedouros com limo e água sem renovação diária.', { WATER_QUALITY: 'INADEQUATE', WATER_TROUGH_CLEANING: 'INADEQUATE', INSECT_CONTROL: 'PARTIAL', VENTILATION: 'PARTIAL', STOCKING_DENSITY: 'PARTIAL', SICK_ISOLATION: 'PARTIAL', QUARANTINE: 'NOT_APPLICABLE', TRANSPORT: 'NOT_APPLICABLE', CARCASS_DISPOSAL: 'NOT_APPLICABLE' })
  avaliar(ends.viveiro, 9, 'jaqueline', 'Reavaliação: bebedouros trocados, água renovada duas vezes ao dia. Melhorar ventilação cruzada.', { VENTILATION: 'PARTIAL', STOCKING_DENSITY: 'PARTIAL', THERMAL_COMFORT: 'PARTIAL', TRANSPORT: 'NOT_APPLICABLE', CARCASS_DISPOSAL: 'NOT_APPLICABLE', QUARANTINE: 'NOT_APPLICABLE' })
  avaliar(ends.hvu, 24, 'ana', 'Setor de internamento em boas condições.', { SICK_ISOLATION: 'PARTIAL', TRANSPORT: 'NOT_APPLICABLE', CARCASS_DISPOSAL: 'PARTIAL' })
  avaliar(ends.campus, 31, 'francis', 'Baias e piquete em boas condições; reforçar controle de moscas.', { INSECT_CONTROL: 'PARTIAL', DRAINAGE: 'PARTIAL', SHADE_SHELTER: 'PARTIAL' })

  // ------------------------------------------------------------------ alertas de agenda (vacina, parto, plano)
  const alertaAgenda = (codigo: string, nome: string, resumo: string, diasAtras: number, estado: AlertDto['state'] = 'OPEN'): void => {
    const regra = b.catalogo.alertRules.find((r) => r.code === codigo)
    const a = A(nome)
    if (!regra) return
    b.alerts.push({
      id: idDet(`alerta:agenda:${codigo}:${nome}`), ruleCode: codigo, ruleVersion: Number(regra.ruleVersion ?? 1), ruleDescription: String(regra.description ?? regra.name), ruleValidated: false, type: 'SCHEDULE',
      severity: regra.severity as AlertDto['severity'], state: estado, animal: animalRef(b, a), address: enderecoRef(b, a.addressId), environmentAssessmentId: null, encounterId: null, downgraded: false, summary: resumo,
      measurementId: null, measurementType: null, observedValue: null, unit: null, context: {}, triggeredAt: iso(quando(diasAtras, 6, 0)), acknowledged: null, resolved: null, dismissed: null, version: 1,
    })
  }
  alertaAgenda('VAC-AGENDA-02', 'Bob', 'vacina antirrábica canina atrasada há 22 dias', 21)
  alertaAgenda('VAC-AGENDA-02', 'Pampa', 'vacina antirrábica equina atrasada há 31 dias', 30)
  alertaAgenda('VAC-AGENDA-01', 'Thor', 'vacina antirrábica canina vence em 8 dias', 1)
  alertaAgenda('PARTO-AGENDA-01', 'Estrela', 'parto previsto em cerca de 40 dias (dia 300 de 340)', 1)

  // ------------------------------------------------------------------ estados dos alertas (histórico plausível)
  const motivos = leitura.dismissReasons
  const resolvidoPor = [vet('maria'), vet('ana'), vet('francis'), vet('jaqueline')]
  b.alerts.forEach((al, i) => {
    const dias = (agora.getTime() - new Date(al.triggeredAt).getTime()) / 86_400_000
    if (dias < 14) return
    const quemEncerra = resolvidoPor[i % resolvidoPor.length]
    const quando2 = iso(new Date(new Date(al.triggeredAt).getTime() + (2 + (i % 3)) * 3_600_000))
    if (i % 2 === 0) {
      al.state = 'RESOLVED'
      al.resolved = { by: autorRef(b, quemEncerra.id), at: quando2, note: i % 4 === 0 ? 'Leitura repetida dentro da faixa.' : null }
    } else {
      const motivo = motivos[i % 4]
      al.state = 'DISMISSED'
      al.dismissed = { by: autorRef(b, quemEncerra.id), at: quando2, reason: { code: String(motivo.code), label: String(motivo.label) }, note: null }
    }
    al.version = 2
  })
  // Um alerta aberto já reconhecido (fica na aba "Em andamento", com carimbo de quem reconheceu).
  const alertaFrida = b.alerts.find((al) => al.animal?.id === A('Frida').id && al.state === 'OPEN')
  if (alertaFrida) {
    alertaFrida.state = 'ACKNOWLEDGED'
    alertaFrida.acknowledged = { by: autorRef(b, vet('maria').id), at: iso(quando(0, 11, 5)) }
    alertaFrida.version = 2
  }
  // Alertas de atendimento do próprio "dia de hoje" ficam sempre em andamento.
  for (const al of b.alerts) if (new Date(al.triggeredAt).getTime() > agora.getTime() - 14 * 86_400_000 && al.state !== 'ACKNOWLEDGED') al.state = 'OPEN'

  // ------------------------------------------------------------------ sugestões, exportações, auditoria
  const faixaAve = b.catalogo.referenceRanges.find((r) => r.speciesId === idDet('species:BIRD') && r.quantity === 'HEART_RATE' && r.sizeClass === 'MEDIUM')
  b.suggestions.push(
    {
      id: idDet('sugestao:1'), catalog: 'reference-ranges', targetId: faixaAve?.id ?? null,
      payload: { minValue: 220, maxValue: 420 }, justification: 'Em psitacídeos de porte médio do viveiro, a FC em repouso fica de 220 a 420 bpm. Sugiro estreitar a faixa (valores de demonstração).',
      status: 'PENDING', suggestedBy: autorRef(b, vet('maria').id), createdAt: iso(quando(6, 15)), reviewedBy: null, reviewedAt: null, reviewNote: null,
    },
    {
      id: idDet('sugestao:2'), catalog: 'foods', targetId: null,
      payload: { name: 'Ração extrusada para psitacídeos', defaultUnit: 'g' }, justification: 'Incluir ração específica para psitacídeos de médio porte no catálogo de alimentos.',
      status: 'ACCEPTED', suggestedBy: autorRef(b, vet('jaqueline').id), createdAt: iso(quando(30, 10)), reviewedBy: autorRef(b, users[4].id), reviewedAt: iso(quando(28, 9)), reviewNote: 'Aceita.',
    },
  )
  b.exportRuns.push(
    { id: idDet('export:1'), trigger: 'SCHEDULED', triggeredBy: null, status: 'SUCCEEDED', fromServerSeq: 0, toServerSeq: 1820, startedAt: iso(quando(7, 2, 0)), finishedAt: iso(quando(7, 2, 3)), rowCounts: { animal: 38, measurement: b.measurements.length, encounter: b.encounters.length }, files: [{ entity: 'animal', path: 'animal/2026/animal.parquet', rows: 38, sha256: idDet('sha:animal').replace(/-/g, '').padEnd(64, '0') }], errorMessage: null },
    { id: idDet('export:2'), trigger: 'MANUAL', triggeredBy: autorRef(b, users[4].id), status: 'SUCCEEDED', fromServerSeq: 1820, toServerSeq: 2105, startedAt: iso(quando(1, 9, 30)), finishedAt: iso(quando(1, 9, 32)), rowCounts: { animal: 2, measurement: 41 }, files: null, errorMessage: null },
  )
  // Auditoria: eventos de login e de cadastro nos últimos dias.
  const usuariosAud = [vet('maria'), vet('francis'), vet('jaqueline'), vet('ana'), users[4]]
  for (let i = 0; i < 24; i++) {
    const u = usuariosAud[i % usuariosAud.length]
    auditar(b, u, 'LOGIN', 'app_user', u.id, null, null, quando(Math.floor(i / 3), 8 + (i % 6), 5 + i))
  }
  for (const e of b.encounters.slice(0, 40)) {
    const u = users.find((x) => x.id === e.vetId) as UsuarioRec
    auditar(b, u, 'CREATE', 'encounter', e.id, e.addressId, null, new Date(e.startedAt))
  }
  for (const a of b.animals.slice(0, 20)) auditar(b, vet(ANIMAIS.find((x) => x.nome === a.name)?.vets[0] ?? 'maria'), 'CREATE', 'animal', a.id, a.addressId, { name: a.name }, new Date(a.createdAt))
  b.audit.sort((x, y) => y.occurredAt.localeCompare(x.occurredAt))
  b.audit.forEach((e, i) => (e.id = b.audit.length - i))
  b.proximoAudit = b.audit.length + 1

  for (const t of b.tutors) t.animalCount = b.animals.filter((a) => a.tutorId === t.id && a.status !== 'DECEASED').length
  void SENHA_DEMO
  return b
}
