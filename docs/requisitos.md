

# PetLives
 · 
Documentação oficial de produto, arquitetura e domínio veterinário do sistema de monitoramento de saúde animal em campo: app mobile offline-first, portal web, backend Spring Boot, pipeline Databricks e parceria com a Unisul, com MVP previsto para julho de 2027.
|
Campo |
Valor |
|
Versão do documento |
0.1 |
|
Status |
Rascunho para validação |
|
Nome do produto |
PetLives |
|
Engenharia e arquitetura |
Carlos Amaral, engenheiro de software |
|
Validação veterinária e relação institucional |
Maria Eduarda (Duda), Medicina Veterinária, Unisul |

## 1. Visão geral e diretrizes estratégicas

### 1.1 Propósito
Dar aos veterinários uma ferramenta para registrar, direto no campo e mesmo sem sinal de internet, os dados clínicos, nutricionais, reprodutivos e sanitários dos animais sob seus cuidados, e transformar esses registros em histórico confiável, alertas e relatórios de apoio à decisão.
Hoje o registro de saúde animal em propriedades e em campo costuma ser fragmentado: parte em papel, parte em planilha, parte no celular de quem fez o manejo. O resultado é que ninguém enxerga o histórico completo do animal nem consegue cruzar dados entre etapas (nutrição, reprodução, sanidade). O sistema resolve isso centralizando a coleta em campo e o consumo analítico em um só lugar.

### 1.2 Problema que resolvemos
|
Dor atual |
Como o sistema responde |
|
Dados espalhados em papel, planilhas e mensagens |
Registro único, estruturado e rastreável por animal |
|
Falta de sinal em campo impede sistemas online |
Aplicativo offline-first com sincronização posterior |
|
Histórico do animal difícil de reconstruir |
Linha do tempo clínica imutável e auditável |
|
Plano alimentar prescrito sem controle de execução |
Registro de quem executou, o quê e quando |
|
Vacinas e eventos reprodutivos esquecidos |
Agenda de reforços, previsão de parto e alertas |
|
Pouca análise sobre os dados coletados |
Pipeline para Databricks com relatórios e IA |

### 1.3 Objetivos estratégicos
- 
Formação e bagagem prática: permitir que Carlos adquira vivência real na área veterinária antes do ingresso em ciência da produção animal na Itália (2027), unindo sua experiência em engenharia de software e dados a um domínio novo.
- 
Portfólio em agrotech: construir um produto real, validado em campo, que sirva como portfólio para atuação futura no setor agrotech.
- 
Reconhecimento acadêmico e profissional da Duda: gerar experiência de currículo e reconhecimento na Medicina Veterinária, incluindo a publicação de um artigo após o MVP.
- 
Contribuição para a Unisul: entregar à instituição uma ferramenta sem custo, dados organizados para ensino e pesquisa e uma iniciativa de inovação conduzida por aluna.
- 
Potencial de escala: se o piloto receber o selo de sucesso, o projeto segue para a oficialização e o cadastro da empresa.

### 1.4 Escopo do MVP (julho de 2027)
Dentro do escopo:
- 
Aplicativo mobile (Flutter) offline-first para registro em campo.
- 
Portal web (Angular) para gestão dos dados cadastrados e monitoramento.
- 
Backend único em Kotlin com Spring Boot, com rotas separadas para mobile e web.
- 
CRUD de empresas e endereços, animais, tutores e catálogos (espécie, raça, vacina, alimento).
- 
Registro de sinais vitais, medidas, hidratação, escore corporal, pelagem e identificação.
- 
Vacinação com agenda de reforços.
- 
Eventos reprodutivos e genealogia (descendência).
- 
Plano alimentar com rastreio de execução.
- 
Anamnese estruturada e avaliação do ambiente (saneamento e manejo).
- 
Perfis de acesso: Administrador, Veterinário, Observador e Tutor, com vínculo a empresas e endereços.
- 
Alertas baseados em regras clínicas (faixas de referência e variações).
- 
Pipeline de dados para o Databricks e relatórios iniciais.
Fora do escopo do MVP (versão 2 ou posterior):
- 
Anexos e fotos. Ficam no backlog para uma versão futura. Decisão tomada para não ocupar espaço no Blob Storage e manter o custo de infraestrutura mínimo.
- 
Integração com hardware (balança eletrônica, sensores, colares, brincos RFID). Decisão tomada: o MVP usa apenas entrada manual para minimizar custo; hardware fica estimado para a V2.
- 
Publicação pública nas lojas (Google Play e App Store).
- 
Modelos preditivos de doença treinados com dados próprios (depende de volume de dados que o piloto não terá).
- 
Certificação oficial de rastreabilidade (SISBOV).
- 
Monetização.

### 1.5 Estratégia de validação com a Unisul
- 
Modelo de parceria: informal, sem contrapartida financeira. A contrapartida buscada é acesso ao campo e aos laboratórios, acesso aos veterinários e mentoria de professores.
- 
Piloto: 5 veterinários da Unisul e os animais do laboratório da instituição.
- 
Especialista convidado: Diego, veterinário de equinos em Vargem Grande, atua como consultor e cadastra os dados dos animais que já acompanha.
- 
Professores a contatar para validação técnica: Francis, Alexandre, Jaqueline, Sérgio e Laura [Não definido / pendente: quais aceitaram e em qual papel].
- 
Espécies do laboratório: escopo inicial do piloto com animais de pequeno porte (cães, gatos e possivelmente silvestres), mais os animais domésticos de Maria Eduarda (coelho e pássaros). Risco em aberto: não há confirmação de que a Unisul tenha estrutura própria de grandes animais; a estrutura hospitalar visível da instituição é voltada a pequenos animais e silvestres. Cobertura de grandes animais no piloto depende do Diego, fora da estrutura da Unisul. [Não definido / pendente: confirmar diretamente com os professores se existe acesso institucional a grandes animais].
- 
Critério de sucesso do piloto: ao menos 100 animais cadastrados, satisfação média igual ou superior a 8,0 e piloto entregue no prazo.

### 1.6 Premissas
- 
A coleta em campo acontece com frequência em locais sem cobertura de rede.
- 
Os veterinários do piloto usarão seus próprios celulares.
- 
O custo de infraestrutura deve ser o menor possível, arcado pessoalmente por Carlos.
- 
A Duda dedica cerca de 5 horas por semana ao projeto.
- 
A equipe veterinária validará todas as regras clínicas deste documento antes da implementação.

### 1.7 Planos e pacotes (referência comercial)
A cobrança efetiva fica fora do escopo do MVP (ver 1.4), mas a estrutura de planos abaixo é a referência de precificação para o roadmap comercial pós-piloto.
|
Plano |
Preço (Brasil) |
Preço (Europa) |
Limites / base de cobrança |
|
Campus (Institucional) |
R$ 0 (subsidiado por acordo) |
€ 0 (subsidiado por acordo) |
Uso vinculado a instituição parceira (ex. Unisul); professores e residentes com perfil Veterinário, estudantes com perfil Observador, leitura anonimizada |
|
Gratuito (Piloto / Degustação) |
R$ 0 |
€ 0 |
1 veterinário, até 15 animais cadastrados, sem exportação de relatórios |
|
Campo (Autônomo) |
R$ 97 a R$ 149 / mês |
€ 25 a € 39 / mês |
1 veterinário, offline-first total, até 150 animais ativos, relatórios clínicos |
|
Manejo (Clínicas e Haras) |
R$ 349 a R$ 499 / mês |
€ 89 a € 120 / mês |
Até 5 veterinários, animais ilimitados, central de conflitos e gestão alimentar |
|
Estância (Enterprise / Agro) |
A partir de R$ 1.200 / mês |
A partir de € 290 / mês |
Usuários ilimitados, pipeline analítico no Databricks, relatórios de IA e SLA dedicado |
|
Tutor |
Incluso no plano; R$ 19,90 / mês por tutor excedente |
Incluso no plano; € 4,90 / mês por tutor excedente |
Quantidade inclusa por plano: Campo 1, Manejo 5, Estância ilimitado. Cada tutor além da quantidade inclusa é cobrado à parte. Acesso: histórico de vacinação, alertas nutricionais e curva de crescimento dos próprios animais. |

## 2. Stakeholders, papéis e governança do projeto

### 2.1 Stakeholders
|
Stakeholder |
Papel |
Interesse principal |
|
Carlos Amaral |
Engenharia, arquitetura, produto |
Portfólio agrotech, vivência veterinária |
|
Duda (Maria Eduarda) |
Validação veterinária, ponte institucional |
Experiência, reconhecimento, artigo |
|
Unisul (coordenação do curso) |
Instituição parceira |
Inovação, ensino, pesquisa |
|
Veterinários do piloto (5) |
Usuários principais |
Registro rápido e confiável em campo |
|
Diego (equinos) |
Especialista convidado |
Testar a tecnologia |
|
Professores orientadores |
Mentoria e validação técnica |
Acompanhar o desenvolvimento e instruir para melhores resultados |
|
Tutores |
Responsáveis pelos animais |
Acompanhar a saúde dos seus animais |

### 2.2 Responsabilidades da Duda
Decididas: ponte com a instituição, coleta dos dados, validação técnica, testes de campo, coleta de requisitos, divulgação do projeto e escrita do artigo final pós-MVP. A Duda atua exclusivamente na frente veterinária, sem envolvimento em tecnologia. A representação perante a Unisul é dividida entre Carlos e Duda.

### 2.3 Matriz RACI resumida
A matriz RACI distribui, para cada atividade do projeto, quatro papéis distintos: quem executa o trabalho (responsável), quem aprova o resultado e responde por ele (aprovador), quem precisa ser ouvido antes da decisão (consultado) e quem só precisa saber do desfecho (informado). O objetivo é evitar dois problemas comuns em equipes pequenas: atividade sem dono claro e decisão tomada sem ouvir quem domina o assunto. Cada atividade tem apenas um aprovador, mas pode ter mais de um responsável.
|
Atividade |
Carlos |
Duda |
Veterinários piloto |
Professores |
|
Definição de regras clínicas |
C |
R |
C |
A [pendente] |
|
Arquitetura e desenvolvimento |
R/A |
I |
I |
I |
|
Validação de telas e campos |
C |
R |
C |
I |
|
Testes de campo |
C |
R |
R |
I |
|
Relação com a Unisul |
R |
R |
I |
C |
|
Artigo pós-MVP |
C |
R/A |
C |
C |
R = responsável, A = aprovador, C = consultado, I = informado.

### 2.4 Metodologia e ferramentas
|
Item |
Decisão |
|
Metodologia |
Scrum |
|
Ritos |
Weekly, planning e retrospectiva |
|
Duração da sprint |
2 semanas |
|
Gestão de tarefas |
ClickUp (estrutura por versão: Desenvolvimento e Veterinária) |
|
Design |
Figma |
|
Repositório |
GitHub |
|
Documentação |
Google Drive + repositório |
|
Comunicação |
WhatsApp |
|
Qualidade de código |
SonarQube |
|
Observabilidade |
Arquitetura ELK |

## 3. Glossário
|
Termo |
Definição |
|
Aferição |
Qualquer medição clínica registrada (temperatura, peso, frequência etc.) |
|
Atendimento |
Sessão de avaliação de um animal por um veterinário, que agrupa aferições, anamnese e condutas |
|
Anamnese |
Entrevista e histórico clínico do animal |
|
ECC |
Escore de condição corporal |
|
FC |
Frequência cardíaca, em batimentos por minuto (bpm) |
|
FR |
Frequência respiratória, em movimentos por minuto (mpm) |
|
TPC |
Tempo de preenchimento capilar, em segundos |
|
CMT |
California Mastitis Test, teste de campo para mastite |
|
Resenha |
Descrição padronizada de pelagem e marcas de identificação, usual em equinos |
|
Carência |
Período após medicamento ou vacina em que leite ou carne não podem ser comercializados |
|
Tutor |
Pessoa ou instituição responsável pelo animal |
|
Local |
Propriedade, fazenda, laboratório ou instalação onde o animal está |
|
Offline-first |
Aplicativo que funciona integralmente sem internet e sincroniza depois |
|
Outbox |
Fila local de alterações pendentes de envio ao servidor |
|
Tombstone |
Marcador de exclusão lógica usado na sincronização |
|
Medallion |
Arquitetura de dados em camadas Bronze, Silver e Gold |
|
SCD2 |
Slowly Changing Dimension tipo 2, preserva histórico de vigência |
|
SISBOV |
Sistema Brasileiro de Identificação Individual de Bovinos e Búfalos (MAPA) |
|
CEUA |
Comissão de Ética no Uso de Animais |
|
RPO / RTO |
Perda máxima de dados tolerada / tempo máximo de recuperação |

## 4. Regras de negócio e domínio veterinário
Escopo do piloto (ver 1.5): a base de validação inicial é pequeno porte, mais coelho e pássaros de Maria Eduarda. Grandes animais (bovinos, equinos, suínos) dependem só do Diego como fonte de dado, fora da estrutura da Unisul. Regras específicas de grande porte (estimativa de peso por fita torácica bovina, limiar de cólica equina, carência de leite e carne, protocolos de mastite) ficam candidatas a entrar pós-piloto, por falta de volume de dado para validação no MVP. Escopo final por espécie ainda depende da confirmação com os professores.
Aviso clínico: todos os valores de referência, faixas e limiares desta seção são propostas baseadas em literatura veterinária geral. Nenhum deles entra em produção sem validação formal da equipe veterinária [Não definido / pendente: validação clínica pela Duda e professores da Unisul]. O sistema apoia a decisão clínica, nunca a substitui: alertas são sinalizações, e a conduta é sempre do veterinário.

### 4.1 Hierarquia de perfis
|
Perfil |
Descrição |
|
Administrador |
Gerencia usuários, locais, catálogos (espécies, raças, vacinas) e configurações. Resolve conflitos de sincronização. |
|
Veterinário |
Registra e gerencia dados clínicos, prescreve planos alimentares, registra vacinas e eventos reprodutivos. |
|
Observador |
Perfil de acompanhamento (por exemplo, aluno). Somente leitura dos dados clínicos, sem acesso a dados pessoais de tutores. |
|
Tutor |
Responsável pelo animal. Visualiza apenas os próprios animais. |
Matriz de permissões (proposta):
|
Ação |
Admin |
Veterinário |
Observador |
Tutor |
|
Gerenciar usuários e perfis |
✅ |
❌ |
❌ |
❌ |
|
Gerenciar catálogos |
✅ |
Sugere |
❌ |
❌ |
|
Cadastrar animal |
✅ |
✅ |
❌ |
✅ |
|
Cadastrar tutor |
✅ |
✅ |
❌ |
❌ |
|
Registrar atendimento e aferições |
✅ |
✅ |
❌ |
❌ |
|
Corrigir registro clínico (nova versão) |
✅ |
✅ (autor ou [pendente]) |
❌ |
❌ |
|
Prescrever plano alimentar |
✅ |
✅ |
❌ |
❌ |
|
Marcar execução do plano alimentar |
✅ |
✅ |
❌ |
[pendente] |
|
Ver dados clínicos |
✅ |
✅ |
✅ (anonimizados) |
✅ (só os seus) |
|
Ver dados pessoais do tutor |
✅ |
✅ |
❌ |
✅ (os próprios) |
|
Ver relatórios e indicadores |
✅ |
✅ |
✅ |
Parcial [pendente] |
|
Resolver conflitos de sincronização |
✅ |
Os próprios |
❌ |
❌ |
|
Exportar dados |
✅ |
Os próprios |
❌ |
Os próprios (LGPD) |
Regras gerais de perfis:
- 
Um usuário não pode ter mais de um perfil.
- 
O Administrador não registra dados clínicos para preservar a autoria veterinária do prontuário.
- 
Todo registro clínico carrega autor, data/hora do evento, data/hora do registro e dispositivo de origem.
- 
Tutor: cadastra o animal, mas não preenche dados clínicos. O veterinário pode validar tudo o que o tutor inseriu, porque há chance de erro.
- 
Correção de registro clínico: somente outro veterinário ou o administrador.
- 
Relatório do tutor: relatório de saúde restrito ao grupo de animais sob sua tutela na fazenda, não à fazenda inteira. Um tutor responsável pelos suínos exporta apenas os suínos; quem cuida dos equinos exporta apenas os equinos.
- 
Exportação pelo veterinário: apenas os registros que ele mesmo preencheu.
- 
Administrador: acesso total à plataforma.
não 
Vínculo de usuários a empresas e endereços:
|
Perfil |
Vínculo a empresa |
Vínculo a endereço |
|
Administrador |
Nenhum (acesso global) |
Nenhum |
|
Veterinário |
Uma ou mais |
Um ou mais |
|
Observador |
Exatamente uma |
Um ou mais |
|
Tutor |
Exatamente uma |
Um ou mais |
- 
O Administrador não precisa de vínculo: enxerga todas as empresas e endereços.
- 
O Veterinário pode atender várias empresas, o que cobre o profissional autônomo que presta serviço a mais de uma propriedade.
- 
Observador e Tutor pertencem a uma única empresa e nunca enxergam nada fora dela.
- 
Dentro da empresa, o escopo é limitado pelos endereços vinculados: o usuário só vê os animais dos endereços aos quais está vinculado.
- 
O escopo efetivo de dados é a interseção entre as empresas e os endereços do vínculo, e é aplicado no backend em toda consulta, nunca apenas na interface.

### 4.2 Entidades centrais do domínio
- 
Empresa (ou Fazenda): organização responsável pelos animais. Campos: razão social, nome fantasia, documento de identificação, contato e status. Uma empresa possui um ou mais endereços.
- 
Endereço: unidade física de uma empresa (fazenda, unidade de produção, laboratório, clínica, haras). Campos: nome ou identificação interna, logradouro, número, complemento, bairro, cidade, estado, país, CEP, coordenadas (latitude e longitude) e tipo. Toda operação de campo acontece em um endereço, e é ao endereço que o animal fica vinculado, nunca à empresa diretamente.
- 
Tutor: pessoa física ou jurídica responsável pelo animal. Campos decididos: nome, telefone e e-mail.
- 
Animal: identificado unicamente no sistema por UUID, com espécie, raça, sexo, data de nascimento (real ou estimada), pelagem, identificações externas, genealogia e vínculo a tutor e endereço.
- 
Atendimento: agrupador de uma avaliação (data, endereço, veterinário, motivo). Contém aferições, anamnese e condutas.
- 
Aferição: medição individual e imutável (sinal vital, peso, medida, hidratação, escore).
- 
Plano alimentar: prescrição com itens, quantidades, frequência e vigência; possui registros de execução.
- 
Vacinação: aplicação de vacina com lote e agenda de reforço.
- 
Evento reprodutivo: cio, cobertura, inseminação, diagnóstico de gestação, parto, aborto.
- 
Avaliação ambiental: avaliação de saneamento e manejo, registrada por endereço.
- 
Alerta: sinalização gerada por regra clínica, com estado (aberto, reconhecido, descartado, resolvido).
A hierarquia do domínio é: Empresa → Endereço → Animal → Atendimento → Aferição.

### 4.3 Regras transversais para registros clínicos
- 
Imutabilidade: registros clínicos nunca são apagados nem sobrescritos. Correções geram uma nova versão que referencia a anterior, com motivo obrigatório.
- 
Dois tempos: todo registro guarda momento_evento (quando a aferição ocorreu no animal) e momento_registro (quando foi digitado), porque em campo o registro pode ser feito depois.
- 
Unidades padronizadas (SI): peso em kg, temperatura em °C, FC em bpm, FR em mpm, pressão em mmHg, medidas em cm, TPC em segundos. A interface pode aceitar outras unidades e converter, mas o armazenamento é sempre em SI.
- 
Validação em dois níveis: limite rígido (bloqueia valores fisicamente impossíveis, típicos de erro de digitação) e faixa de referência (valor possível, mas fora do esperado para a espécie, gera alerta sem bloquear).
- 
Campos opcionais: nem toda aferição é possível em todo animal ou contexto. Nenhum sinal vital é obrigatório isoladamente, mas o atendimento exige ao menos uma aferição, anamnese ou observação.
- 
Observação livre: toda aferição aceita campo de observação textual.
- 
Sem anexos no MVP: fotos e arquivos não entram nesta versão, para não ocupar espaço no Blob Storage e manter o custo mínimo. O recurso fica no backlog para uma versão futura, associável a atendimento, aferição ou animal.
Limites rígidos propostos (bloqueio por erro de digitação):
|
Grandeza |
Mínimo |
Máximo |
|
Temperatura corporal |
30,0 °C |
45,0 °C |
|
Frequência cardíaca |
10 bpm |
400 bpm |
|
Frequência respiratória |
2 mpm |
200 mpm |
|
Pressão arterial sistólica |
30 mmHg |
350 mmHg |
|
TPC |
0 s |
15 s |
|
Peso |
> 0 kg |
por espécie [Não definido / pendente] |
[Não definido / pendente: validação dos limites rígidos]

### 4.4 Faixas de referência por espécie (sinais vitais, animais adultos em repouso)
|
Espécie |
Temperatura (°C) |
FC (bpm) |
FR (mpm) |
|
Cão |
37,5 a 39,2 |
60 a 160 (varia com porte) |
10 a 30 |
|
Gato |
38,0 a 39,2 |
140 a 220 |
20 a 30 |
|
Equino |
37,2 a 38,3 |
28 a 44 |
8 a 16 |
|
Bovino |
38,0 a 39,3 |
40 a 80 |
10 a 30 |
|
Ovino |
38,5 a 40,0 |
70 a 90 |
12 a 25 |
|
Caprino |
38,5 a 40,0 |
70 a 90 |
15 a 30 |
|
Suíno |
38,0 a 39,5 |
70 a 120 |
10 a 20 |
Regras associadas:
- 
As faixas ficam em tabela configurável por espécie, faixa etária e, quando necessário, porte ou raça. Não ficam fixas no código.
- 
Filhotes, neonatos e animais em exercício, estresse de contenção ou calor ambiente têm faixas diferentes [Não definido / pendente: faixas por idade e condição].
- 
A Duda informou que, a princípio, não há diferença relevante nos tipos de dados coletados entre grande e pequeno porte. As faixas, porém, variam por espécie, por isso o modelo é parametrizado.
- 
[Não definido / pendente: validação de todas as faixas pela equipe veterinária]

### 4.5 Regras por módulo clínico

#### 4.5.1 Peso
- 
Campos: valor (kg), método de obtenção, data/hora, observação.
- 
Métodos: balança, fita de pesagem (estimativa por perímetro torácico), estimativa visual.
- 
O método é obrigatório, porque peso por fita ou visual tem precisão muito menor e não pode ser comparado sem essa informação.
- 
Estimativa por medidas (apoio, não substitui balança): para equinos, fórmula de uso comum peso (kg) = perímetro torácico (cm)² × comprimento corporal (cm) ÷ 11.900. Para bovinos, tabelas de fita por raça. [Não definido / pendente: fórmulas aprovadas pela equipe veterinária]
- 
Curva de peso: o sistema exibe a evolução por animal.
- 
Alerta de variação: perda acima de X% em Y dias gera alerta [Não definido / pendente: valores de X e Y por espécie; proposta inicial 10% em 30 dias].
- 
Em animais de crescimento, o sistema pode comparar com curva esperada [Não definido / pendente: curvas de referência; pós-MVP].

#### 4.5.2 Pressão arterial
- 
Campos: sistólica, diastólica (opcional), média (opcional), método (Doppler, oscilométrico), local de aferição (membro, cauda), tamanho do manguito, posição do animal, número de leituras.
- 
Registro de leituras individuais: a prática recomendada é várias leituras seguidas, descartando a primeira e usando a média. O sistema armazena cada leitura e calcula a média.
- 
Classificação de referência para cães e gatos (sistólica, literatura ACVIM):
|
Sistólica (mmHg) |
Classificação |
|
menor que 140 |
Normotenso |
|
140 a 159 |
Pré-hipertenso |
|
160 a 179 |
Hipertenso |
|
180 ou mais |
Severamente hipertenso |
- 
Em grandes animais a aferição em campo é pouco comum; o campo é opcional para essas espécies.
- 
[Não definido / pendente: referências de pressão para grandes animais e se entra no MVP para todas as espécies]

#### 4.5.3 Temperatura
- 
Campos: valor (°C), via (retal, auricular, outra), data/hora.
- 
A via é registrada porque altera a leitura.
- 
Alertas: acima da faixa (hipertermia/febre) e abaixo da faixa (hipotermia), com severidade graduada [Não definido / pendente: limiares de severidade].
- 
Temperatura ambiente no momento da aferição é campo opcional recomendado, útil para interpretar hipertermia em campo.

#### 4.5.4 Frequência cardíaca e respiratória
- 
Campos FC: valor (bpm), método (auscultação, palpação de pulso, monitor), ritmo (regular, irregular), observação.
- 
Campos FR: valor (mpm), padrão respiratório (normal, dispneia, taquipneia, respiração abdominal), ruídos (opcional).
- 
Apoio de contagem: o app oferece cronômetro de 15 ou 30 segundos com multiplicação automática para bpm/mpm, reduzindo erro de cálculo em campo.
- 
Regra clínica de destaque (equinos): FC elevada em equino é marcador importante de gravidade em quadros de cólica [Não definido / pendente: limiar de alerta, proposta inicial acima de 60 bpm].
- 
Regra clínica de destaque (raças braquicefálicas, ex. pug): padrão respiratório alterado recebe alerta com maior prioridade [Não definido / pendente: regra exata].

#### 4.5.5 Hidratação
- 
Campos: turgor cutâneo (normal, diminuído, muito diminuído), umidade das mucosas (úmidas, pegajosas, secas), TPC em segundos, enoftalmia (sim/não), percentual de desidratação estimado.
- 
Sugestão automática de percentual a partir dos sinais, que o veterinário confirma ou ajusta:
|
Desidratação estimada |
Sinais típicos |
|
menor que 5% |
Sem sinais clínicos detectáveis |
|
5 a 6% |
Mucosas levemente secas |
|
6 a 8% |
Turgor diminuído, TPC levemente aumentado |
|
8 a 10% |
Turgor bem diminuído, olhos afundados, mucosas secas |
|
10 a 12% |
Sinais anteriores + TPC maior que 3 s, extremidades frias |
|
maior que 12% |
Sinais de choque |
- 
Cálculo de apoio: déficit estimado (mL) = peso (kg) × % desidratação × 10. Exibido como informação, nunca como prescrição.

#### 4.5.5.1 Sono, repouso e comportamento
Dado listado pela Duda. Proposta: registrar horas de repouso observadas no período, qualidade do repouso e comportamento geral (normal, apático, agitado, agressivo), por observação do veterinário ou do tratador. [Não definido / pendente: como medir sono em campo e se entra no MVP]

#### 4.5.6 Escore de condição corporal (ECC)
- 
Escala por espécie (configurável): cães e gatos 1 a 9; equinos 1 a 9 (Henneke); bovinos de leite 1 a 5; demais [Não definido / pendente].
- 
Registrado junto ao peso sempre que possível, porque o peso isolado não indica se o animal está magro ou obeso.
- 
Alerta para escores nos extremos da escala [Não definido / pendente].

#### 4.5.7 Medidas corporais
- 
Campos: altura na cernelha, perímetro torácico, comprimento corporal, circunferência de canela (equinos), outras configuráveis.
- 
Unidade: cm.
- 
Usadas para acompanhamento de crescimento e estimativa de peso (ver 4.5.1).
- 
[Não definido / pendente: lista final de medidas por espécie]

#### 4.5.8 Identificação, raça, pelagem e resenha
- 
Identificações externas (múltiplas por animal): microchip (padrão ISO 11784/11785), brinco, tatuagem, número de registro genealógico, número SISBOV (bovinos e búfalos), nome.
- 
Cada identificação tem tipo, valor, data de aplicação e status (ativa, perdida, substituída).
- 
Unicidade: microchip e SISBOV devem ser únicos no sistema.
- 
Raça: catálogo por espécie, com opção "sem raça definida" e "cruzamento" (permitindo informar raças de origem).
- 
Pelagem: cor predominante (catálogo por espécie), padrão, tipo de pelo e resenha (marcas particulares como estrelas, listras, calçamentos, cicatrizes), com texto e, opcionalmente, foto.
- 
Alterações de pelagem ao longo da vida (ex.: equinos tordilhos) são registradas com data, preservando o histórico.

#### 4.5.9 Descendência e genealogia
- 
Cada animal pode ter mãe e pai referenciados: como animal cadastrado no sistema, ou como referência externa (nome e número de registro), quando o genitor não está no sistema.
- 
A árvore genealógica é navegável no portal (proposta: 3 gerações no MVP) [Não definido / pendente].
- 
Regras de consistência: um animal não pode ser ancestral de si mesmo; a mãe deve ser fêmea e o pai macho; os genitores devem ser da mesma espécie; a data de nascimento do filho deve ser posterior à dos pais.
- 
Registro de parto cria automaticamente o vínculo mãe e filho.
- 
Cálculo de coeficiente de consanguinidade: pós-MVP.
- 
Raças de predisposição a doenças (ex.: problemas de coluna em golden retriever, cardíacos em pinscher, respiratórios em pug) podem alimentar regras de alerta específicas [Não definido / pendente: catálogo de predisposições validado].

#### 4.5.10 Vacinação
- 
Campos: vacina (catálogo), fabricante, lote, validade do lote, data de aplicação, dose (1ª, 2ª, reforço), via, local de aplicação no corpo, veterinário responsável, próxima dose prevista.
- 
Agenda de reforços: a próxima dose é calculada pelo protocolo da vacina e pode ser ajustada pelo veterinário.
- 
Alertas: vacina próxima do vencimento (X dias antes) e vacina atrasada [Não definido / pendente: valor de X].
- 
Carência: vacinas e medicamentos em animais de produção podem ter carência para leite e carne. O sistema registra a carência e sinaliza o período [Não definido / pendente: se entra no MVP].
- 
Protocolos vacinais por espécie: [Não definido / pendente: catálogo de vacinas e calendários validados pela equipe].
- 
Rastreabilidade: por lote, é possível listar todos os animais que receberam aquele lote.

#### 4.5.11 Reprodução
- 
Eventos: cio observado, cobertura natural, inseminação artificial, diagnóstico de gestação (positivo/negativo, método), parto, aborto, desmame.
- 
Cobertura/inseminação: data, reprodutor (animal do sistema ou referência externa, ou identificação do sêmen), técnico responsável.
- 
Diagnóstico de gestação: método (palpação, ultrassom, outro), resultado, idade gestacional estimada.
- 
Previsão de parto calculada a partir da data de cobertura, com gestação média de literatura:
|
Espécie |
Gestação média aproximada |
|
Bovino |
283 dias |
|
Equino |
340 dias |
|
Ovino |
147 dias |
|
Caprino |
150 dias |
|
Suíno |
114 dias |
|
Cão |
63 dias |
|
Gato |
65 dias |
[Não definido / pendente: validação das médias e janela de alerta pré-parto]
- 
Parto: data, tipo (eutócico, distócico, cesárea), número de crias, crias vivas e natimortas. Cada cria viva pode ser cadastrada a partir do parto, herdando mãe, pai, espécie e local.
- 
Estado reprodutivo do animal é derivado dos eventos (vazia, coberta, gestante, parida, em lactação) e nunca editado diretamente.

#### 4.5.12 Plano alimentar e rastreio de execução
Requisito definido pela Duda: aba de plano alimentar em que o veterinário marca o que foi feito e quando, para rastreabilidade.
- 
Prescrição (veterinário): animal ou lote, vigência (início e fim), itens (alimento, quantidade, unidade, frequência, horários), orientações e objetivo (manutenção, ganho de peso, recuperação etc.).
- 
Execução: cada ocorrência prevista vira um item de checklist. Quem executa marca: feito, parcialmente feito (com quantidade real) ou não feito (com motivo), com data/hora e autor.
- 
Registro offline: a execução deve funcionar sem sinal, como todo o app.
- 
Aderência: percentual de execuções realizadas sobre previstas, por animal e período.
- 
Alerta: execuções não registradas após X horas do horário previsto [Não definido / pendente].
- 
Versionamento: alterar o plano gera nova versão; o histórico de planos anteriores e suas execuções é preservado.
- 
Marcam execução do plano alimentar: administrador, veterinário e tutor. Não existe perfil de tratador no sistema.

#### 4.5.13 Anamnese estruturada
A Duda apontou anamnese como indicador essencial. Estrutura proposta:
- 
Queixa principal e duração.
- 
Histórico clínico e doenças anteriores.
- 
Alimentação atual (quando não há plano prescrito).
- 
Vacinação e vermifugação declaradas.
- 
Histórico reprodutivo.
- 
Ambiente e contato com outros animais.
- 
Comportamento, apetite, ingestão de água, fezes e urina.
- 
Medicações em uso.
Campos estruturados sempre que possível (listas), com texto livre complementar. [Não definido / pendente: roteiro final validado]

#### 4.5.14 Avaliação do ambiente: saneamento e manejo
A Duda indicou saneamento do local, nutrição, manejo e anamnese como os indicadores que mais importam no dia a dia de campo. A avaliação ambiental é registrada por local, com data, e não por animal:
- 
Qualidade e disponibilidade de água.
- 
Limpeza das instalações e destino de dejetos.
- 
Densidade animal, ventilação e sombreamento.
- 
Controle de pragas e vetores.
- 
Manejo: contenção, transporte, isolamento de doentes, quarentena de recém-chegados.
Cada item recebe escala simples (adequado, parcialmente adequado, inadequado) e observação [Não definido / pendente: checklist final e se gera um índice consolidado].

#### 4.5.15 Tratamentos e medicamentos (proposto)
Não listado originalmente, mas fundamental em produção animal: registro de medicamento, princípio ativo, dose, via, duração e carência de leite e carne. [Não definido / pendente: inclusão no MVP]

#### 4.5.16 Protocolos específicos de alto valor clínico (pós-MVP ou MVP opcional)
Condições citadas pela Duda como críticas para detecção precoce:
- 
Cólica equina: FC, TPC, motilidade intestinal por quadrante, escore de dor, refluxo. Alerta combinado quando múltiplos sinais se agravam.
- 
Mastite bovina: resultado do CMT por teto (negativo, traços, +, ++, +++), aspecto do leite, sinais do úbere.
- 
Predisposições raciais: respiração em braquicefálicos (pug), coluna (golden retriever), cardíaco (pinscher).
[Não definido / pendente: quais protocolos entram no MVP]

### 4.6 Fluxos clínicos principais
Fluxo 1: atendimento em campo (offline)
- 
Veterinário abre o app (sessão válida em cache, sem necessidade de rede).
- 
Seleciona o local e localiza o animal (busca por nome, identificação ou leitura de QR/brinco [pendente]), ou cadastra um novo.
- 
Inicia um atendimento.
- 
Registra anamnese, aferições, hidratação, ECC e observações.
- 
O app valida limites rígidos na hora e mostra alertas de faixa.
- 
Finaliza o atendimento. Tudo fica salvo localmente e entra na fila de sincronização.
- 
Ao recuperar sinal, a sincronização ocorre em segundo plano.
Fluxo 2: correção de registro
- 
Veterinário abre o registro original.
- 
Informa o valor corrigido e o motivo (obrigatório).
- 
O sistema cria nova versão; a original permanece visível no histórico como "corrigida".
Fluxo 3: plano alimentar
- 
Veterinário prescreve o plano (online ou offline).
- 
As ocorrências previstas aparecem como checklist.
- 
O responsável marca a execução em campo.
- 
O portal mostra aderência e pendências.
Fluxo 4: ciclo reprodutivo
Cio, cobertura ou inseminação, diagnóstico de gestação, previsão de parto com alerta prévio, registro de parto, cadastro das crias com genealogia automática.
Fluxo 5: alerta clínico
- 
Regra dispara no dispositivo (regras de faixa) ou no servidor (regras de tendência, como perda de peso).
- 
Alerta aparece para o veterinário responsável.
- 
Veterinário reconhece, descarta (com motivo) ou resolve.
- 
O desfecho do alerta alimenta a métrica de precisão das regras.

## 5. Sincronização offline/online e resolução de conflitos
O funcionamento sem sinal é o requisito que justifica o app nativo. Esta seção é a mais crítica da engenharia.

### 5.1 Princípios
- 
O dispositivo é fonte primária durante a coleta. Toda escrita vai primeiro para o banco local; a rede nunca bloqueia o registro.
- 
Identificadores gerados no cliente: UUID v7 (ordenável no tempo), eliminando dependência do servidor para criar registros.
- 
Outbox local: cada alteração vira uma operação na fila, com chave de idempotência, tipo, entidade, payload e número de tentativas.
- 
Idempotência no servidor: a mesma operação enviada duas vezes (queda de rede no meio do envio) produz um único efeito.
- 
Sincronização em duas direções: push (envia a outbox) e pull (recebe alterações desde o último cursor).
- 
Cursor por sequência do servidor, não por relógio do dispositivo, porque relógios de celulares podem estar errados.

### 5.2 Estratégia por tipo de dado
|
Tipo de dado |
Estratégia |
Existe conflito? |
|
Registros clínicos (aferições, vacinas, eventos reprodutivos, execuções de plano) |
Append-only; correção gera nova versão |
Não. Dois registros simultâneos são ambos válidos |
|
Correção concorrente do mesmo registro clínico |
Ambas as versões são aceitas e o registro é marcado "correção divergente" |
Sim, vai para revisão |
|
Dados cadastrais (animal, tutor, local) |
Last-write-wins por campo, com detecção de edição concorrente |
Sim, quando o mesmo campo foi alterado em dois lugares desde a última sincronização |
|
Catálogos (espécies, raças, vacinas) |
Somente servidor para cliente |
Não |
|
Exclusões |
Exclusão lógica (tombstone) propagada no pull |
Edição de registro excluído vira conflito |
|
Anexos (fotos) |
Upload separado, retomável, após o registro principal |
Não |

### 5.3 Resolução de conflitos cadastrais
- 
Cada campo cadastral guarda versão e momento da última alteração no servidor.
- 
O cliente envia a alteração com a versão que conhecia.
- 
Se a versão no servidor mudou nesse campo, o servidor não sobrescreve: grava o conflito com os dois valores.
- 
Conflitos aparecem no portal para o autor e para o Administrador, que escolhem o valor final.
- 
Enquanto não resolvido, prevalece o valor do servidor, com indicação visual de conflito.
Estratégia adotada: LWW por campo, não por registro. Edições em campos diferentes do mesmo animal offline coexistem sem perda.

### 5.4 Regras operacionais
- 
Sincronização automática ao detectar rede, em segundo plano, e botão manual "sincronizar agora".
- 
Indicador visível no app: quantidade de registros pendentes e horário da última sincronização bem-sucedida.
- 
Retentativa com backoff exponencial.
- 
Envio em lotes: sem tamanho fixo no MVP; volume esperado do piloto é baixo, então o app envia de uma vez tudo que estiver pendente na fila de sincronização.
- 
Escopo de dados no dispositivo: o app baixa apenas os animais dos endereços aos quais o usuário está vinculado, respeitando também o limite de empresa do perfil, para reduzir armazenamento e exposição de dados.
- 
Tempo máximo offline: após 7 dias sem sincronizar, o app exige reautenticação online antes de novos registros.
- 
Logout com pendências: o app bloqueia logout enquanto houver registros não sincronizados, avisando o risco de perda.
- 
Migração de schema local: atualizações do app devem migrar o banco local sem perder a outbox.

### 5.5 Tecnologia local
- 
Banco local: SQLite, na configuração mais simples possível, sem camada de abstração pesada.
- 
Criptografia do banco local (ex.: SQLCipher) obrigatória, porque há dados pessoais de tutores no dispositivo.
- 
Execução em segundo plano: WorkManager (Android) e Background Fetch (iOS), sabendo que o iOS limita execução em segundo plano; a sincronização ao abrir o app é a garantia principal.

## 6. Privacidade, LGPD, ética e conformidade regulatória

### 6.1 Dados pessoais tratados
|
Dado |
Titular |
Classificação |
|
Nome, telefone, e-mail do tutor |
Tutor |
Dado pessoal |
|
Nome, e-mail, perfil dos usuários |
Veterinários, observadores |
Dado pessoal |
|
Localização de propriedades |
Tutor/instituição |
Dado pessoal quando vinculado a pessoa física |
|
Dados clínicos dos animais |
Não são dados pessoais em si, mas vinculados ao tutor |
Tratar com o mesmo cuidado |

### 6.2 Medidas (privacy by design)
- 
Minimização: coletar do tutor apenas nome, telefone e e-mail (decidido).
- 
Base legal e consentimento: termo de consentimento do tutor e política de privacidade [Não definido / pendente: redação e base legal].
- 
Observador: não vê dados pessoais do tutor.
- 
Criptografia: TLS em trânsito; banco local do app criptografado; backups criptografados; disco da VM com criptografia padrão do Azure.
- 
Logs sem dados pessoais: nenhuma informação de tutor em logs do ELK.
- 
Pseudonimização no pipeline: dados pessoais não vão para Bronze, Silver ou Gold. Identificadores de tutor e usuário chegam ao Databricks apenas como hash com salt guardado em cofre de segredos.
- 
IA externa: nenhum dado pessoal do tutor é enviado à API de IA. Somente dados clínicos pseudonimizados, com identificadores substituídos por chaves internas. O acesso é pela Claude API sob os Termos Comerciais da Anthropic, em que o conteúdo enviado não é usado para treinamento de modelo sem autorização expressa e o conteúdo da conversa não é retido por padrão. Modelos designados Covered Models exigem retenção de 30 dias, então o MVP usa um modelo fora dessa lista. A região de processamento é definida pelo parâmetro de residência de dados da própria API, não pela região da VM na Azure. Payloads clínicos trafegam inline na Messages API; Files API, processamento em lote e execução de código não são usados para dados clínicos, porque retêm arquivos e estado de container. Conteúdo sinalizado pelos sistemas de confiança e segurança pode ser retido por até 2 anos, registrado aqui como risco residual aceito. Referência: retenção de dados da Claude API.
- 
Direitos do titular: exportação e exclusão dos dados do tutor. A exclusão remove dados pessoais, mas preserva dados clínicos anonimizados quando houver base para retenção [Não definido / pendente: política de retenção].
- 
Encarregado (DPO) e canal de contato: contato pelo e-mail carlosabdoamaral@gmail.com.

### 6.3 Ética no uso de animais
A coleta de dados em animais de laboratório de universidade, com intenção de publicar artigo, pode caracterizar atividade de pesquisa sujeita à CEUA da instituição (Lei 11.794/2008). Mesmo que o projeto apenas registre procedimentos clínicos de rotina, isso deve ser confirmado com a coordenação antes do início da coleta.
[Não definido / pendente: consulta à CEUA da Unisul sobre necessidade de protocolo]

### 6.4 Prontuário veterinário
As normas do Conselho Federal de Medicina Veterinária tratam de documentos e prontuário na clínica veterinária, incluindo conteúdo mínimo e guarda. O sistema foi desenhado com registros imutáveis e autoria identificada para facilitar essa aderência.
[Não definido / pendente: verificar aderência às resoluções do CFMV e prazo mínimo de guarda do prontuário]

### 6.5 Rastreabilidade oficial (SISBOV)
O modelo de dados já prevê os campos que o SISBOV usa como referência (identificação individual, data de nascimento, espécie, raça, sexo, propriedade de origem, movimentações e dados sanitários). A certificação oficial não faz parte do MVP.

### 6.6 Europa e Itália (futuro)
Com a ida para a Itália em 2027, uso do sistema em território europeu implica GDPR e regras europeias de identificação animal. [Não definido / pendente: avaliação pós-MVP]

## 7. Requisitos funcionais
Prioridade: M (obrigatório no MVP), S (desejável no MVP), C (pós-MVP).

### 7.1 Aplicativo mobile (Flutter)
|
ID |
Requisito |
Prioridade |
|
RF-M01 |
Login com e-mail e senha; sessão mantida em cache para uso offline |
M |
|
RF-M02 |
Seleção do endereço de trabalho e lista de animais daquele endereço |
M |
|
RF-M03 |
Busca de animal por nome, identificação ou tutor |
M |
|
RF-M04 |
Leitura de QR code ou código de brinco para localizar animal |
C [pendente] |
|
RF-M05 |
Cadastro de animal (espécie, raça, sexo, nascimento, pelagem, identificações, genitores) |
M |
|
RF-M06 |
Cadastro de tutor (nome, telefone, e-mail) |
M |
|
RF-M07 |
Abertura e finalização de atendimento |
M |
|
RF-M08 |
Registro de sinais vitais (temperatura, FC, FR, pressão) com validação e alertas |
M |
|
RF-M09 |
Cronômetro de contagem para FC e FR |
S |
|
RF-M10 |
Registro de peso com método e de medidas corporais |
M |
|
RF-M11 |
Registro de hidratação com sugestão de percentual |
M |
|
RF-M12 |
Registro de ECC com escala por espécie |
M |
|
RF-M13 |
Registro de anamnese estruturada |
M |
|
RF-M14 |
Registro de vacinação com agenda de reforço |
M |
|
RF-M15 |
Registro de eventos reprodutivos e parto com cadastro de crias |
M |
|
RF-M16 |
Visualização do plano alimentar e marcação de execução |
M |
|
RF-M17 |
Prescrição de plano alimentar no app |
S |
|
RF-M18 |
Avaliação ambiental do endereço (saneamento e manejo) |
S |
|
RF-M19 |
Linha do tempo do animal (histórico completo) disponível offline |
M |
|
RF-M20 |
Correção de registro com motivo e versionamento |
M |
|
RF-M21 |
Fotos anexadas a animal, atendimento ou aferição |
C (backlog, fora do MVP) |
|
RF-M22 |
Funcionamento integral offline e sincronização automática |
M |
|
RF-M23 |
Indicador de pendências e última sincronização |
M |
|
RF-M24 |
Notificações locais de alertas (vacina, parto, execução de plano) |
S |
|
RF-M25 |
Registro de sono, repouso e comportamento |
C [pendente] |
|
RF-M26 |
Protocolos específicos (cólica, mastite) |
C [pendente] |
|
RF-M27 |
Registro de tratamentos e carência |
C [pendente] |

### 7.2 Portal web
O portal não é apenas um painel: é um ambiente de trabalho onde se gerencia o que foi cadastrado no aplicativo e se monitora o conjunto de animais e locais.
|
ID |
Requisito |
Prioridade |
|
RF-W01 |
Login e controle de visibilidade por perfil |
M |
|
RF-W02 |
CRUD de usuários, perfis e vínculos a empresas e endereços (Admin) |
M |
|
RF-W03 |
CRUD de empresas e seus endereços, com CEP e coordenadas |
M |
|
RF-W04 |
CRUD de catálogos: espécie, raça, vacina, alimento e faixas de referência (Admin) |
M |
|
RF-W05 |
CRUD de animais e tutores, com correção de registros |
M |
|
RF-W06 |
Linha do tempo completa do animal com gráficos (peso, temperatura, ECC) |
M |
|
RF-W07 |
Árvore genealógica |
S |
|
RF-W08 |
Gestão de planos alimentares e visão de aderência |
M |
|
RF-W09 |
Agenda sanitária: vacinas a vencer e atrasadas |
M |
|
RF-W10 |
Agenda reprodutiva: gestações e partos previstos |
M |
|
RF-W11 |
Central de alertas com reconhecimento, descarte e resolução |
M |
|
RF-W12 |
Central de conflitos de sincronização |
M |
|
RF-W13 |
Relatórios por animal, endereço, empresa e período |
M |
|
RF-W14 |
Relatórios em linguagem natural gerados por IA |
S |
|
RF-W15 |
Exportação de dados (CSV/PDF) |
S |
|
RF-W16 |
Visão do tutor restrita aos próprios animais |
S |
|
RF-W17 |
Visão do observador sem dados pessoais |
M |
|
RF-W18 |
Auditoria: quem alterou o quê e quando |
M |
Padrão dos CRUDs: todas as entidades de cadastro seguem o mesmo padrão de tela e de API (listagem com busca e paginação, criação, edição, exclusão lógica e histórico de alterações), o que reduz o trabalho de implementação e mantém a experiência previsível. As entidades com CRUD no MVP são: empresa, endereço, usuário, vínculo, tutor, animal, espécie, raça, vacina, alimento e faixa de referência.

### 7.3 Backend
|
ID |
Requisito |
Prioridade |
|
RF-B01 |
API REST com rotas separadas para mobile e web |
M |
|
RF-B02 |
Autenticação com tokens de acesso e refresh e autorização por perfil e local |
M |
|
RF-B03 |
Endpoints de sincronização (push idempotente e pull por cursor) |
M |
|
RF-B04 |
Detecção e registro de conflitos |
M |
|
RF-B05 |
Motor de regras de alerta (faixas e tendências) configurável |
M |
|
RF-B06 |
Cálculos derivados (estado reprodutivo, previsão de parto, próxima vacina, aderência) |
M |
|
RF-B07 |
Trilha de auditoria de todas as escritas |
M |
|
RF-B08 |
Upload de anexos para armazenamento de objetos |
S |
|
RF-B09 |
Exportação incremental para o pipeline de dados |
M |
|
RF-B10 |
Integração com API de IA para relatórios |
S |
|
RF-B11 |
Documentação OpenAPI (Swagger) e coleção Postman |
M |
|
RF-B12 |
Rotinas de exportação e exclusão de dados do titular (LGPD) |
M |

## 8. Requisitos não funcionais
|
ID |
Categoria |
Requisito |
Meta |
|
RNF-01 |
Offline |
Todas as funções de registro operam sem rede |
100% das telas de coleta |
|
RNF-02 |
Offline |
Nenhum registro perdido entre coleta e sincronização |
Zero perdas |
|
RNF-03 |
Performance mobile |
Abertura de ficha do animal offline |
[pendente, proposta: < 1 s] |
|
RNF-04 |
Performance mobile |
Registro completo de sinais vitais |
[pendente, proposta: < 60 s de uso] |
|
RNF-05 |
Performance API |
Latência p95 das rotas de leitura |
[pendente, proposta: < 500 ms] |
|
RNF-06 |
Sincronização |
Tempo para sincronizar 100 registros em 4G |
[pendente] |
|
RNF-07 |
Disponibilidade |
Disponibilidade mensal do backend |
[pendente, proposta: 99% no piloto] |
|
RNF-08 |
Durabilidade |
RPO (perda máxima de dados no servidor) |
24 h (backup diário) [pendente: aprovação] |
|
RNF-09 |
Recuperação |
RTO (tempo para restaurar) |
[pendente, proposta: 4 h] |
|
RNF-10 |
Segurança |
Somente HTTPS; banco sem exposição pública |
Obrigatório |
|
RNF-11 |
Segurança |
Senhas com hash forte (bcrypt ou Argon2) |
Obrigatório |
|
RNF-12 |
Segurança |
Segredos fora do código (variáveis de ambiente ou cofre) |
Obrigatório |
|
RNF-13 |
Privacidade |
Sem dados pessoais em logs e no Databricks |
Obrigatório |
|
RNF-14 |
Usabilidade |
Operável com uma mão, botões grandes, alto contraste para sol |
Obrigatório |
|
RNF-15 |
Usabilidade |
Idioma português; preparado para italiano e inglês |
PT no MVP; i18n estruturado |
|
RNF-16 |
Compatibilidade |
Versões mínimas de Android e iOS |
[pendente] |
|
RNF-17 |
Armazenamento |
Espaço máximo do app no dispositivo |
[pendente] |
|
RNF-18 |
Custo |
Infraestrutura mensal recorrente |
Mínimo possível; faixa na seção de custos |
|
RNF-19 |
Manutenibilidade |
Cobertura de testes do backend |
85% no backend na primeira versão |
|
RNF-20 |
Manutenibilidade |
Quality gate do SonarQube aprovado para merge |
Obrigatório |
|
RNF-21 |
Auditabilidade |
Toda escrita rastreável a usuário, dispositivo e momento |
Obrigatório |

## 9. Arquitetura de software

### 9.1 Visão de contexto<App Flutter] -->|HTTPS /api/mobile| T
    U[Admin, Observador, Tutor]]><Portal web] -->|HTTPS| T
    T[Traefik]]><TLS Let's Encrypt] --> B[Backend]]><Spring Boot]
    T --> F[Frontend]]><SPA]
    B --> P[(PostgreSQL)]
    B --> BL[(Azure Blob]]><anexos, exportações, backups)]
    BL --> D[Databricks]]><Medallion + IA]
    B --> IA[API de IA]]><Claude]
    B -.logs.-> E[ELK]]]>

### 9.2 Stack decidida
|
Camada |
Tecnologia |
Status |
|
Mobile |
Flutter |
Decidido |
|
Banco local mobile |
SQLite |
Decidido |
|
Frontend web |
Angular |
Decidido |
|
Backend |
Kotlin com Spring Boot |
Decidido |
|
Identidade |
Spring Security |
Decidido |
|
Banco transacional |
PostgreSQL |
Decidido |
|
Big data |
Databricks (edição gratuita) |
Decidido |
|
IA para análise |
Claude (API) |
Decidido |
|
Análises auxiliares |
Python |
Decidido |
|
Proxy reverso e TLS |
Traefik + Let's Encrypt |
Decidido |
|
Containers |
Docker Compose |
Decidido |
|
Logs |
ELK |
Decidido |
|
Qualidade |
SonarQube |
Decidido |
|
Repositório |
GitHub |
Decidido |

### 9.3 Estilo arquitetural do backend
Monólito modular, com um único deploy e módulos de domínio isolados. Para o porte do piloto, microsserviços trariam custo operacional sem benefício; a separação por módulos permite extrair serviços no futuro se o produto escalar.
Módulos propostos:
|
Módulo |
Responsabilidade |
|
identidade |
Usuários, perfis, autenticação e vínculos a empresas e endereços |
|
organizacao |
Empresas e seus endereços, com CEP e coordenadas |
|
cadastro |
Animais, tutores, identificações, genealogia e catálogos |
|
clinico |
Atendimentos, aferições, anamnese, hidratação, ECC |
|
sanidade |
Vacinação, tratamentos, carências |
|
reproducao |
Eventos reprodutivos, gestação, parto |
|
nutricao |
Planos alimentares e execuções |
|
ambiente |
Avaliação de saneamento e manejo por endereço |
|
alertas |
Motor de regras e ciclo de vida de alertas |
|
sincronizacao |
Push, pull, idempotência, conflitos |
|
relatorios |
Consultas agregadas e integração com IA |
|
integracao_dados |
Exportação incremental para o Databricks |
|
auditoria |
Trilha de alterações |
Dentro de cada módulo, arquitetura hexagonal (domínio sem dependência de framework, adaptadores para web e persistência), TDD obrigatório e código seguindo Clean Code.
Idioma do código: inglês, consistente em todo o repositório.

### 9.4 Comunicação e contratos de API
- 
REST com JSON, versionado na URL.
- 
Prefixos: /api/mobile/v1, /api/web/v1, /api/admin/v1.
- 
Contrato documentado em OpenAPI, publicado via Swagger UI (restrito) e coleção Postman.
- 
Respostas de erro padronizadas (RFC 7807, Problem Details).
- 
Paginação por cursor nas listagens grandes.
- 
Cabeçalho de correlação (X-Correlation-Id) em todas as requisições, propagado para os logs.
Endpoints de sincronização (esboço):
|
Método |
Rota |
Função |
|
POST |
/api/mobile/v1/sync/push |
Recebe lote de operações da outbox; responde status por operação |
|
GET |
/api/mobile/v1/sync/pull?cursor={n} |
Retorna alterações após o cursor e o novo cursor |
|
POST |
/api/mobile/v1/anexos |
Upload retomável de anexos |
|
GET |
/api/mobile/v1/catalogos?versao={v} |
Catálogos e faixas de referência atualizados |

### 9.5 Autenticação e autorização
- 
Implementação com Spring Security, sem provedor de identidade externo.
- 
Token de acesso de curta duração e refresh token com rotação: token de acesso com 24 h e refresh token com 8 dias, cobrindo os 7 dias de operação offline.
- 
Refresh token armazenado em armazenamento seguro do sistema (Keychain e Keystore).
- 
Autorização em três camadas: perfil (o que pode fazer), empresa (de quais organizações) e endereço (sobre quais animais).
- 
Bloqueio após tentativas de login falhas e recuperação de senha por e-mail, enviada via Gmail por SMTP.

### 9.6 Modelo relacional (visão lógica)
Decisões de modelagem:
- 
Chaves primárias UUID v7 geradas no cliente.
- 
Colunas padrão em todas as tabelas: id, criado_em, criado_por, atualizado_em, atualizado_por, dispositivo_origem, versao, excluido_em (exclusão lógica), seq_servidor (sequência global para o pull).
- 
Aferição com tabela única e tipo, ou uma tabela por tipo: modelo aprovado é tabela afericao com tipo, valor_numerico, unidade, metodo e detalhes (JSONB para campos específicos, como leituras de pressão), mais visões por tipo. Mantém o modelo flexível para novas aferições sem migração a cada nova grandeza.
- 
Versões de correção: afericao.versao_anterior_id e motivo_correcao.
- 
Faixas de referência em faixa_referencia (espécie, faixa etária, grandeza, mínimo, máximo, severidade), versionadas.
- 
Genealogia: animal.mae_id e animal.pai_id (FK opcional) mais genitor_externo para genitores fora do sistema.
- 
Dados pessoais do tutor em tabela própria, com acesso restrito, facilitando pseudonimização e exclusão.
- 
Migrações versionadas com Liquibase, com changelogs em SQL.

### 9.7 Motor de alertas
- 
Regras de faixa (valor fora da referência): executam no app, para alerta imediato em campo, e são revalidadas no servidor.
- 
Regras de tendência (perda de peso, febre persistente, aderência baixa ao plano): executam no servidor após a sincronização.
- 
Regras de agenda (vacina a vencer, parto previsto, execução pendente): job agendado no servidor e notificação local no app.
- 
Regras parametrizadas em banco, com severidade (informativo, atenção, crítico) e versão.
- 
Cada alerta registra a regra e a versão que o gerou, para medir precisão e ajustar limiares.

## 10. Arquitetura de dados, pipeline Databricks e IA

### 10.1 Objetivo
Levar os dados operacionais do PostgreSQL para o Databricks, organizá-los na arquitetura Medallion e produzir: relatórios da fazenda ou do local, indicadores de campo, detecção de anomalias e, no futuro, modelos preditivos.

### 10.2 Ingestão
Proposta: o PostgreSQL não é exposto à internet. O backend exporta alterações incrementais (por seq_servidor ou atualizado_em) em arquivos Parquet para o Azure Blob Storage, e o Databricks lê esses arquivos com Auto Loader.
|
Alternativa |
Prós |
Contras |
|
Exportação para Blob + Auto Loader (proposta) |
Banco isolado, simples, barato, desacoplado |
Latência de horas, não tempo real |
|
Leitura JDBC direta do Postgres |
Menos componentes |
Exige expor o banco ou rede privada |
|
CDC (ex.: Debezium) |
Quase tempo real |
Complexidade e memória incompatíveis com a VM atual |
- 
Frequência: semanal, para poupar recursos.
- 
Dados pessoais do tutor e dos usuários são removidos ou pseudonimizados antes da exportação.

### 10.3 Camadas Medallion
|
Camada |
Escrita |
Conteúdo |
|
Bronze |
APPEND, imutável, campos como STRING |
Espelho bruto dos arquivos exportados, com dh_ingestao_bronze, nome_arquivo_origem, run_id |
|
Silver |
MERGE com SCD2 |
Dados tipados, deduplicados e validados; colunas dh_ingestao_silver, registro_mais_atual, dh_inicio_vigencia_registro, dh_fim_vigencia_registro, dh_ultima_atualizacao |
|
Gold |
OVERWRITE para dimensões, MERGE incremental para fatos |
Star schema para relatórios e IA |
Gold, modelo estrela proposto:
|
Tabela |
Tipo |
Grão |
|
fato_afericao_clinica |
Fato |
Uma aferição (tipo, valor, dentro ou fora da faixa) |
|
fato_vacinacao |
Fato |
Uma aplicação de vacina |
|
fato_execucao_plano_alimentar |
Fato |
Uma execução prevista (realizada ou não) |
|
fato_evento_reprodutivo |
Fato |
Um evento reprodutivo |
|
fato_alerta |
Fato |
Um alerta e seu desfecho |
|
dim_animal |
Dimensão |
Animal (sem dados pessoais do tutor) |
|
dim_especie_raca |
Dimensão |
Espécie e raça |
|
dim_empresa |
Dimensão |
Empresa pseudonimizada |
|
dim_endereco |
Dimensão |
Endereço, com localização generalizada (sem CEP nem coordenadas exatas) |
|
dim_veterinario |
Dimensão |
Veterinário pseudonimizado |
|
dim_tempo |
Dimensão |
Calendário |
- 
Catálogo e schemas no Unity Catalog: catálogo petlives; schemas dev e prd.
- 
Particionamento: volumetria do piloto é pequena; particionar por data do evento só se o volume justificar [Não definido / pendente].
- 
Idempotência: MERGE na Silver por chave de negócio (UUID do registro) e hash das colunas de negócio; reprocessar o mesmo arquivo não gera duplicatas.
- 
Dicionário de dados em Markdown para cada tabela: entregável obrigatório do pipeline [Não definido / pendente: elaboração].

### 10.4 Inteligência artificial
Os quatro usos definidos: detecção de anomalias de saúde, previsão de doenças, otimização de produção e geração automática de relatórios.
Leitura realista do MVP: com 5 veterinários e os animais de um laboratório, o volume de dados não sustenta treino de modelos preditivos confiáveis. Por isso a IA é escalonada:
|
Uso |
MVP |
Pós-MVP |
|
Detecção de anomalias |
Regras clínicas + desvio da linha de base de cada animal (ex.: variação estatística sobre o próprio histórico) |
Modelos de anomalia treinados (MLflow no Databricks) |
|
Previsão de doenças |
Não entra; apenas alertas por regras e predisposições |
Modelos supervisionados quando houver dados rotulados |
|
Otimização de produção |
Indicadores descritivos (ganho de peso, aderência alimentar) |
Recomendações baseadas em dados |
|
Relatórios automáticos |
Claude gera resumo em linguagem natural a partir de dados agregados e pseudonimizados |
Relatórios personalizados por perfil |
Regras para uso de IA generativa:
- 
A IA nunca recebe dados pessoais.
- 
Todo texto gerado é identificado como gerado por IA e revisável pelo veterinário.
- 
A IA não emite diagnóstico nem prescrição; apenas resume e destaca padrões.
- 
Custo por chamada monitorado, com orçamento de R$ 100 por mês.

## 11. Infraestrutura, cloud e DevOps

### 11.1 Topologia Azure
|
Item |
Decisão |
|
Provedor |
Microsoft Azure, conta pessoal |
|
Região |
East US 2 |
|
Computação |
1 VM B2s (2 vCPU, 4 GB RAM), Linux Ubuntu |
|
Disco |
SSD de 32 GB para o MVP; tipo de disco a confirmar. |
|
Rede de entrada |
IP público com NSG (firewall) |
|
DNS |
Zona de DNS no Azure |
|
Domínio |
[Não definido / pendente] |
|
Armazenamento de objetos |
Azure Blob Storage (backups, anexos, exportações) |
|
Big data |
Databricks edição gratuita |
|
Ambientes |
Produção e homologação na mesma VM, isolados por stack e subdomínio; futuramente duas VMs |
Observação sobre região: East US 2 foi escolhida por custo e padronização. Para uso futuro na Itália, uma região europeia reduziria a latência; para o MVP isso não é relevante.

### 11.2 Regras de rede (NSG)
|
Porta |
Origem |
Uso |
|
443 |
Qualquer |
HTTPS (Traefik) |
|
80 |
Qualquer |
Redirecionamento para HTTPS e desafio do Let's Encrypt |
|
22 |
Somente IPs autorizados |
SSH com chave, sem senha, liberado apenas para lista de IPs autorizados no NSG. |
|
5432 e demais |
Bloqueado |
Postgres, Elasticsearch e Kibana nunca expostos diretamente |
Kibana e painéis administrativos acessíveis apenas via Traefik com autenticação e lista de IPs permitidos.

### 11.3 Containers (Docker Compose)
Decidido: backend, frontend, banco e ELK em Docker.
|
Serviço |
Imagem base |
Observação |
|
traefik |
Traefik |
TLS automático com acme.json (Let's Encrypt), roteamento por subdomínio |
|
backend |
JRE |
Spring Boot |
|
frontend |
Nginx |
SPA estática |
|
postgres |
PostgreSQL |
Volume persistente dedicado |
|
elasticsearch |
Elasticsearch |
Nó único |
|
logstash ou filebeat |
Elastic |
Coleta de logs [Não definido / pendente] |
|
kibana |
Kibana |
Acesso restrito |
|
backup |
Imagem com pg_dump e Azure CLI |
Rotina agendada |
Subdomínios (proposta): app.<dominio> (portal), api.<dominio> (backend), homolog.<dominio> e api-homolog.<dominio> (homologação), logs.<dominio> (Kibana restrito).

### 11.4 ⚠️ Orçamento de memória da VM B2s
Rodar backend, frontend, Postgres e ELK completo em 4 GB é o principal risco técnico da infraestrutura atual. Estimativa aproximada por serviço:
|
Serviço |
Memória estimada |
|
Sistema operacional e Docker |
~400 MB |
|
Traefik + Nginx |
~100 MB |
|
Backend Spring Boot |
512 a 768 MB |
|
PostgreSQL |
256 a 512 MB |
|
Elasticsearch |
1 a 2 GB |
|
Logstash |
512 MB a 1 GB |
|
Kibana |
~500 MB |
|
Total |
~3,3 a 5,3 GB |
Com homologação na mesma VM (segundo backend e segundo banco), o total passa de 4 GB com folga. Opções:
- 
Subir para B2ms (2 vCPU, 8 GB), custo aproximadamente dobrado na VM.
- 
Manter B2s e trocar Logstash por Filebeat, com Elasticsearch limitado a 512 MB a 1 GB de heap.
- 
Manter B2s sem ELK no início e usar logs do Docker com rotação, adicionando ELK quando houver segunda VM.
[Não definido / pendente: decisão entre as opções]

### 11.5 Backup e recuperação de desastres
Proposta:
|
Rotina |
Frequência |
Destino |
Retenção |
|
pg_dump comprimido e criptografado |
Diária às 01h |
Azure Blob Storage (camada Cool) |
7 diários + 4 semanais [pendente: incluir mensais?] |
|
Snapshot do disco da VM |
Semanal |
Azure (snapshot) |
[Não definido / pendente] |
|
Backup de acme.json, arquivos .env e compose |
A cada alteração |
Cofre ou Blob privado |
Última versão + histórico |
|
Anexos (fotos) |
Já ficam no Blob |
Blob com redundância padrão |
Conforme política de retenção |
Regras:
- 
Backup fora da VM (se a VM for perdida, o backup sobrevive).
- 
Teste de restauração periódico em ambiente descartável, mensal.
- 
Alerta quando um backup falhar ou não ocorrer.
- 
Runbook de desastre documentado: recriar VM, instalar Docker, restaurar compose e segredos, restaurar último dump, apontar DNS, validar.
- 
RPO proposto: 24 h. RTO proposto: 4 h. [Não definido / pendente: aprovação]
- 
O app offline funciona como proteção adicional: registros ainda não sincronizados continuam nos dispositivos durante uma indisponibilidade do servidor.

### 11.6 CI/CD
- 
GitHub Actions.
- 
Pipeline por pull request: build, testes, análise SonarQube, quality gate.
- 
Pipeline de entrega: build de imagens Docker, publicação no Azure Container Registry, deploy na VM via SSH (docker compose pull e up).
- 
Homologação automática a cada merge na branch de desenvolvimento; produção por tag de versão com aprovação manual.
- 
Versionamento semântico, alinhado à estrutura de versões do ClickUp.
- 
Estratégia de branches: GitFlow.
- 
Rollback: redeploy da tag anterior; migrações de banco sempre compatíveis com a versão anterior do backend.
- 
App mobile: build automatizado e distribuição via Firebase App Distribution (Android) e TestFlight (iOS, se aplicável).

### 11.7 Gestão de segredos
- 
Nenhuma credencial no repositório.
- 
Segredos em arquivos .env fora do controle de versão na VM e em GitHub Secrets para o pipeline; adotado Azure Key Vault.
- 
Rotação de senhas do banco e chaves de API [Não definido / pendente: periodicidade].

## 12. Qualidade, testes e observabilidade

### 12.1 Estratégia de testes
- 
TDD obrigatório no backend.
- 
Pirâmide: unitários (base), integração com Postgres real em container (Testcontainers), contrato de API, testes de widget no Flutter e testes de ponta a ponta nos fluxos críticos.
- 
Testes específicos de sincronização: perda de rede no meio do envio, reenvio duplicado, edição concorrente, relógio do celular errado, atualização do app com outbox pendente.
- 
Testes de aceitação escritos com a Duda para cada regra clínica.
- 
Testes de campo reais com os veterinários antes do MVP.

### 12.2 Definition of Done (proposta)
Código revisado, testes passando, quality gate aprovado, documentação da API atualizada, regra clínica validada pela Duda (quando aplicável), funcionamento offline verificado (quando aplicável) e deploy em homologação.
Definição de Pronto (DoD) aprovada por Carlos Amaral e Maria Eduarda.

### 12.3 Observabilidade
- 
Logs estruturados em JSON com X-Correlation-Id, nível, módulo e usuário pseudonimizado, enviados ao ELK.
- 
Health checks do Spring Boot Actuator.
- 
Métricas de aplicação: apenas ELK rodando na própria VM, com Kibana acessado por túnel SSH.
- 
Monitoramento externo de disponibilidade: painéis de monitoramento da própria Azure.
- 
Monitoramento de erros e travamentos do app mobile: Firebase Crashlytics.
- 
Alertas operacionais (API fora do ar, disco cheio, backup falhou) por e-mail e ClickUp.

## 13. Distribuição do aplicativo mobile
|
Plataforma |
Estratégia no piloto |
Custo |
|
Android |
Firebase App Distribution (grupo fechado de testadores) |
Gratuito |
|
iOS |
TestFlight, que exige Apple Developer Program |
US$ 99 por ano |
|
Lojas públicas |
Somente após o piloto |
Google Play: US$ 25 taxa única; Apple: incluído na assinatura anual |
Decisão: app nativo em Flutter em vez de PWA, porque armazenamento offline e sincronização em segundo plano em PWA são frágeis, especialmente no iOS, e o offline é o requisito central do produto.
Versões mínimas suportadas: Android API 30 (Android 11) e iOS a partir do iPhone 12. O piso foi definido acima do mínimo técnico do Flutter para garantir que os aparelhos ainda recebam atualização do fabricante no lançamento do MVP em 2027.
Conta de desenvolvedor Apple será necessária já no piloto.

## 14. Custos
Valores aproximados em dólar, sem IOF e sem variação cambial. Não existe mensalidade da conta Azure: paga-se apenas pelos recursos ligados.

### 14.1 Custo mensal recorrente (estimativa)
|
Item |
Cenário B2s |
Cenário B2ms |
|
VM |
~US$ 30 |
~US$ 61 |
|
Disco SSD 32 GB |
~US$ 5 |
~US$ 5 |
|
Zona de DNS |
~US$ 0,50 |
~US$ 0,50 |
|
Blob Storage (backups e anexos) |
[pendente, estimativa: poucos dólares] |
[pendente] |
|
Databricks |
[Não definido / pendente] |
[Não definido / pendente] |
|
API de IA (Claude) |
[Não definido / pendente] |
[Não definido / pendente] |
|
Subtotal conhecido |
~US$ 36 |
~US$ 67 |

### 14.2 Custos não mensais
|
Item |
Valor |
|
Registro de domínio |
[Não definido / pendente] por ano |
|
Apple Developer Program |
US$ 99 por ano (condicional) |
|
Google Play Console |
US$ 25 uma única vez (somente na publicação pública) |

### 14.3 Controle de custos
- 
Orçamento e alerta de gastos configurados no Azure: R$ 300 por mês.
- 
Clusters do Databricks com desligamento automático por inatividade.
- 
Possibilidade de créditos educacionais Microsoft após matrícula na universidade italiana [Não definido / pendente].

## 15. Métricas e KPIs
Metas marcadas como propostas precisam de aprovação.

### 15.1 Técnicos
|
KPI |
Definição |
Meta |
> Nota: as seções 15.2 a 18 abaixo foram resumidas do documento original (https://claude.ai/artifact/Mfc5XcwZAsqqmU5XiASBPe).

### 15.2 Negócio e adoção
| KPI | Definição | Meta |
|---|---|---|
| Veterinários ativos | Veterinários com ao menos um registro na semana | pendente, proposta 5 de 5 no piloto |
| Animais acompanhados | Animais com ao menos um atendimento no mês | pendente |
| Registros por semana | Atendimentos e aferições registrados | pendente |
| Retenção | Veterinários ainda ativos após 4 semanas | pendente |
| Satisfação | Avaliação dos veterinários ao fim do piloto | pendente: instrumento de pesquisa |

### 15.3 Campo e clínicos
| KPI | Definição |
|---|---|
| Tempo de registro | Tempo médio para registrar sinais vitais completos (proposta < 60 s) |
| Registros offline | Percentual de registros feitos sem rede |
| Completude | Atendimentos com os campos essenciais preenchidos |
| Aderência ao plano alimentar | Execuções realizadas / previstas |
| Vacinas em dia | Animais com vacinação no prazo / total |
| Precisão dos alertas | Alertas reconhecidos como relevantes / alertas gerados |
| Redução de papel | Registros que deixaram de ser feitos em papel ou planilha |

## 16. Roadmap até o MVP (proposta)
| Fase | Período | Entregas |
|---|---|---|
| 0. Descoberta e validação | Out a dez/2026 | Parceria Unisul, CEUA, entrevistas, validação das regras clínicas, protótipo |
| 1. Fundação | Jan a fev/2027 | Infraestrutura, CI/CD, autenticação, cadastro, modelo de dados, sincronização |
| 2. Núcleo clínico | Mar a abr/2027 | Atendimento, sinais vitais, peso, hidratação, ECC, anamnese, alertas de faixa |
| 3. Acompanhamento | Abr a mai/2027 | Vacinação, reprodução, genealogia, plano alimentar, avaliação ambiental |
| 4. Dados e portal | Mai a jun/2027 | Portal completo, pipeline Databricks, relatórios, IA para resumos |
| 5. Piloto | Jun/2027 | Uso real com os 5 veterinários |
| 6. MVP | Jul/2027 | Versão estável, relatório do piloto |

## 17. Riscos principais
Parceria não formalizada; atraso por CEUA; memória da VM B2s; perda de dados na sincronização (mitigação: outbox, idempotência, testes dedicados, bloqueio de logout com pendências); mudança para a Itália; dedicação limitada; baixa adesão; pouco dado para IA; custos; dependência de uma pessoa; responsabilidade clínica sobre alertas (alertas são apoio, nunca diagnóstico).

## 18. Design e interface
Fonte: canvas "PetLives · 3 telas" (https://claude.ai/artifact/WKXk97QszDGnNuwunFPnmx). Cópias locais: `docs/design/telas/*.png` (imagens) e `docs/design/html/*.dc.html` (HTML com estilos exatos). Nomes e valores clínicos das telas são fictícios.

### 18.1 Princípios
- Calmo e claro: fundo areia, superfícies brancas, uma única cor de ação (pinho). Cor só quando significa algo.
- Offline é o estado normal: indicador de sincronização permanente e informativo (azul-acinzentado), nunca vermelho.
- Nunca só cor: severidade e estado combinam ícone, texto e cor.
- Uso em campo: alvos de 48 a 72 px no mobile e 40 a 52 px no portal; contraste mínimo 4,5:1.
- Apoio, não decisão: alerta é sinalização de apoio; o registro nunca é bloqueado por faixa de referência (só por limite rígido).
- Pronto para idiomas: sem texto em imagem, blocos que crescem em altura.

### 18.2 Logo
Coração em contorno com animal adulto e filhote e colinas. Verde-floresta ~#1A4E42, verde-sálvia ~#809B7C, fundo areia #F5F1E8. Tagline "SAÚDE ANIMAL EM CAMPO".

### 18.3 Sistema visual
| Papel | Cor | Uso |
|---|---|---|
| Ground | #F5F1E8 | Fundo geral |
| Superfície | #FFFFFF | Cartões e painéis |
| Areia | #EFEAE0 | Campos, botões neutros, segmentados |
| Tinta | #1B2A26 | Texto principal |
| Pinho | #1E5D4A | Ação principal e menu lateral |
| Pinho claro | #DDEBE3 | Botões tonais, sincronizado, resolvido |
| Terracota | #B4532A | Contadores de pendências |
| Crítico | #9B1C1C | Alertas críticos e valores impossíveis |
| Atenção | #6E4400 | Alertas de faixa, atrasos, conflitos |
| Informativo | #164E75 | Avisos e agenda futura |
| Offline | #1F4560 | Indicador offline |

Tipografia: Bricolage Grotesque (títulos e valores, 26 a 60 px) e Atkinson Hyperlegible (corpo 16 px, apoio 13 a 14 px). Componentes: selos de severidade e de estado do alerta (aberto, reconhecido, descartado, resolvido), selo "corrigida", botões pílula (primário, tonal, neutro, texto, desabilitado), controle segmentado, contador +/-, indicador de sincronização em 4 estados. Cartões com cantos de 28 px, sem bordas, sombra suave.

### 18.4 a 18.6 Telas
- Tela 1 (mobile, atendimento em campo): 1A sem alertas; 1B alerta de faixa (fundo âmbar, "Acima da referência", ações Reaferir / Manter e anotar, contagem FR por toque); 1C limite rígido bloqueia valor impossível com sugestão "Você quis dizer 39,8 °C?".
- Tela 2 (portal, painel "Hoje"): menu lateral, filtros local/espécie, cartões de resumo, faixa de conflitos, central de alertas com Reconhecer/Resolver/Descartar e abas, agenda sanitária, partos previstos, aderência alimentar. 2B: descartar exige motivo e fica na auditoria.
- Tela 3 (ficha do animal): cabeçalho com identificação, "Novo atendimento", abas Histórico/Vacinas/Reprodução/Plano alimentar/Genealogia, gráfico de peso com faixa da raça, linha do tempo com autoria (autor, evento, registro, dispositivo) e versão original preservada em registros corrigidos; 3B responsiva.
- A tela de resolução de conflitos de sincronização (RF-W12) ainda não foi desenhada.
