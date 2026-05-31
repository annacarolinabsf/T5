grammar LAGrammar;

// =============================================================================
// Gramática da Linguagem LA (Linguagem Algorítmica) para o Analisador Sintático
// Disciplina: Construção de Compiladores – DC/UFSCar
// Gerador de parsers: ANTLR4
//
// Estrutura do arquivo:
//   1. Regras do Parser  – definem a estrutura sintática (como tokens se combinam)
//   2. Regras do Lexer   – definem os tokens (unidades mínimas da linguagem)
// =============================================================================


// =============================================================================
// SEÇÃO DO PARSER
// =============================================================================

// Regra inicial: um programa LA é composto por declarações globais,
// seguidas do bloco principal delimitado por 'algoritmo' e 'fim_algoritmo'.
programa
    : declaracoes 'algoritmo' corpo 'fim_algoritmo' EOF
    ;

// Lista (possivelmente vazia) de declarações globais ou locais antes do algoritmo.
declaracoes
    : decl_local_global*
    ;

// Uma declaração pode ser local (variável, constante, tipo) ou global
// (procedimento, função).
decl_local_global
    : declaracao_local
    | declaracao_global
    ;

// Declarações locais: variáveis, constantes e tipos.
declaracao_local
    : 'declare' variavel
    | 'constante' IDENT ':' tipo_basico '=' valor_constante
    | 'tipo' IDENT ':' tipo
    ;

// Uma variável é uma lista de identificadores seguida de ':' e seu tipo.
variavel
    : identificador (',' identificador)* ':' tipo
    ;

// Identificador com suporte a acesso de campo de registro (ponto) e índice de vetor.
identificador
    : IDENT ('.' IDENT)* dimensao
    ;

// Dimensão de um vetor: zero ou mais pares de colchetes com expressão aritmética.
dimensao
    : ('[' exp_aritmetica ']')*
    ;

// Tipos possíveis: registro (tipo composto) ou tipo estendido (com ponteiro opcional).
tipo
    : registro
    | tipo_estendido
    ;

// Tipos básicos primitivos da linguagem.
tipo_basico
    : 'literal'
    | 'inteiro'
    | 'real'
    | 'logico'
    ;

// Tipo básico ou identificador de tipo definido pelo usuário.
tipo_basico_ident
    : tipo_basico
    | IDENT
    ;

// Tipo estendido: permite ponteiro ('^') opcional antes do tipo.
tipo_estendido
    : '^'? tipo_basico_ident
    ;

// Valores literais permitidos para declaração de constantes.
valor_constante
    : CADEIA
    | NUM_INT
    | NUM_REAL
    | 'verdadeiro'
    | 'falso'
    ;

// Tipo registro: bloco de variáveis entre 'registro' e 'fim_registro'.
registro
    : 'registro' variavel* 'fim_registro'
    ;

// Declarações globais: procedimentos e funções.
declaracao_global
    : 'procedimento' IDENT '(' parametros? ')' declaracao_local* cmd* 'fim_procedimento'
    | 'funcao' IDENT '(' parametros? ')' ':' tipo_estendido declaracao_local* cmd* 'fim_funcao'
    ;

// Um parâmetro pode ser passado por valor (padrão) ou por referência ('var').
parametro
    : 'var'? identificador (',' identificador)* ':' tipo_estendido
    ;

// Lista de parâmetros separados por vírgula.
parametros
    : parametro (',' parametro)*
    ;

// Corpo de um algoritmo ou sub-rotina: declarações locais seguidas de comandos.
corpo
    : declaracao_local* cmd*
    ;

// Comandos executáveis disponíveis na linguagem.
cmd
    : cmdLeia
    | cmdEscreva
    | cmdSe
    | cmdCaso
    | cmdPara
    | cmdEnquanto
    | cmdFaca
    | cmdRetorne
    | cmdAtribuicao
    | cmdChamada
    ;

// Leitura de variáveis do teclado; suporta ponteiros com '^'.
cmdLeia
    : 'leia' '(' '^'? identificador (',' '^'? identificador)* ')'
    ;

// Escrita na tela. 'escreval' é variante que adiciona quebra de linha.
cmdEscreva
    : ('escreva' | 'escreval') '(' expressao (',' expressao)* ')'
    ;

// Condicional com ramo 'senao' opcional.
cmdSe
    : 'se' expressao 'entao' cmd* ('senao' cmd*)? 'fim_se'
    ;

// Seleção múltipla por intervalos de inteiros.
cmdCaso
    : 'caso' exp_aritmetica 'seja' selecao ('senao' cmd*)? 'fim_caso'
    ;

// Laço 'para': iteração por incremento unitário.
cmdPara
    : 'para' IDENT '<-' exp_aritmetica 'ate' exp_aritmetica 'faca' cmd* 'fim_para'
    ;

// Laço 'enquanto': teste da condição antes de cada iteração.
cmdEnquanto
    : 'enquanto' expressao 'faca' cmd* 'fim_enquanto'
    ;

// Laço 'faca...ate': test da condição após cada iteração (do-while).
cmdFaca
    : 'faca' cmd* 'ate' expressao
    ;

// Atribuição de valor a variável ou ponteiro.
cmdAtribuicao
    : '^'? identificador '<-' expressao
    ;

// Chamada de procedimento ou função como comando.
cmdChamada
    : IDENT '(' expressao (',' expressao)* ')'
    ;

// Retorno de valor em função.
cmdRetorne
    : 'retorne' expressao
    ;

// Lista de itens da estrutura 'caso'.
selecao
    : item_selecao*
    ;

// Cada item mapeia um conjunto de números/intervalos para uma lista de comandos.
item_selecao
    : constantes ':' cmd*
    ;

// Lista de números ou intervalos separados por vírgula.
constantes
    : numero_intervalo (',' numero_intervalo)*
    ;

// Um número inteiro ou um intervalo "n..m" (com sinal unário opcional).
numero_intervalo
    : op_unario? NUM_INT ('..' op_unario? NUM_INT)?
    ;

// Operador unário de negação.
op_unario
    : '-'
    ;

// --- Expressões aritméticas (precedência: soma/subtração < mult/div < módulo) ---

// Nível mais baixo: adição e subtração.
exp_aritmetica
    : termo (op1 termo)*
    ;

// Nível intermediário: multiplicação e divisão.
termo
    : fator (op2 fator)*
    ;

// Nível mais alto: módulo.
fator
    : parcela (op3 parcela)*
    ;

op1 : '+' | '-' ;
op2 : '*' | '/' ;
op3 : '%' ;

// Uma parcela pode começar com operador unário ou ser não-unária (endereço/cadeia).
parcela
    : op_unario? parcela_unario
    | parcela_nao_unario
    ;

// Parcelas unárias: identificador, chamada de função, número ou expressão parentética.
parcela_unario
    : '^'? identificador
    | IDENT '(' expressao (',' expressao)* ')'
    | NUM_INT
    | NUM_REAL
    | '(' expressao ')'
    ;

// Parcelas não-unárias: endereço de variável ('&') ou cadeia literal.
parcela_nao_unario
    : '&' identificador
    | CADEIA
    ;

// --- Expressões relacionais ---
exp_relacional
    : exp_aritmetica (op_relacional exp_aritmetica)?
    ;

op_relacional
    : '='
    | '<>'
    | '>='
    | '<='
    | '>'
    | '<'
    ;

// --- Expressões lógicas (precedência: 'ou' < 'e' < 'nao') ---

// Nível mais baixo: disjunção ('ou').
expressao
    : termo_logico (op_logico_1 termo_logico)*
    ;

// Nível intermediário: conjunção ('e').
termo_logico
    : fator_logico (op_logico_2 fator_logico)*
    ;

// Nível mais alto: negação ('nao') opcional.
fator_logico
    : 'nao'? parcela_logica
    ;

// Uma parcela lógica é um literal booleano ou uma expressão relacional.
parcela_logica
    : ('verdadeiro' | 'falso')
    | exp_relacional
    ;

op_logico_1 : 'ou' ;
op_logico_2 : 'e'  ;


// =============================================================================
// SEÇÃO DO LEXER
// =============================================================================

// --- Tokens ignorados ---

// Comentários bem formados entre chaves na mesma linha → descartados.
COMENTARIO
    : '{' ~[}\n]* '}' -> skip
    ;

// Espaços, tabulações e quebras de linha → descartados.
WS
    : [ \t\r\n]+ -> skip
    ;

// --- Tokens válidos ---

// Cadeia de caracteres entre aspas duplas (sem quebra de linha interna).
CADEIA
    : '"' ~["\n]* '"'
    ;

// Número real: parte inteira, ponto decimal obrigatório e parte fracionária.
NUM_REAL
    : [0-9]+ '.' [0-9]+
    ;

// Número inteiro: sequência de dígitos.
NUM_INT
    : [0-9]+
    ;

// --- Palavras reservadas (devem vir ANTES da regra IDENT) ---
// ANTLR4 dá prioridade à regra que aparece primeiro; colocar keywords antes
// de IDENT garante que 'se' não seja reconhecido como identificador.

VAR             : 'var'             ;
VERDADEIRO      : 'verdadeiro'      ;
FALSO           : 'falso'           ;
CONSTANTE       : 'constante'       ;
TIPO_KW         : 'tipo'            ;
REGISTRO        : 'registro'        ;
FIM_REGISTRO    : 'fim_registro'    ;
PROCEDIMENTO    : 'procedimento'    ;
FIM_PROCEDIMENTO: 'fim_procedimento';
FUNCAO          : 'funcao'          ;
FIM_FUNCAO      : 'fim_funcao'      ;
RETORNE         : 'retorne'         ;
FIM_ALGORITMO   : 'fim_algoritmo'   ;
ALGORITMO       : 'algoritmo'       ;
DECLARE         : 'declare'         ;
LEIA            : 'leia'            ;
ESCREVAL        : 'escreval'        ;
ESCREVA         : 'escreva'         ;
SE              : 'se'              ;
SENAO           : 'senao'           ;
ENTAO           : 'entao'           ;
FIM_SE          : 'fim_se'          ;
CASO            : 'caso'            ;
FIM_CASO        : 'fim_caso'        ;
SEJA            : 'seja'            ;
PARA            : 'para'            ;
ATE             : 'ate'             ;
FACA            : 'faca'            ;
FIM_PARA        : 'fim_para'        ;
FIM_ENQUANTO    : 'fim_enquanto'    ;
ENQUANTO        : 'enquanto'        ;
INTEIRO         : 'inteiro'         ;
LITERAL         : 'literal'         ;
REAL            : 'real'            ;
LOGICO          : 'logico'          ;
NAO             : 'nao'             ;
E_KW            : 'e'               ;
OU              : 'ou'              ;
MOD_KW          : 'mod'             ;
DIV_KW          : 'div'             ;

// Identificador: letra ou '_' seguido de letras, dígitos ou '_'.
IDENT
    : [a-zA-Z_][a-zA-Z0-9_]*
    ;

// --- Operadores e pontuação (multi-caractere antes do single-char equivalente) ---

ATRIB           : '<-'  ;
MENOR_IGUAL     : '<='  ;
MAIOR_IGUAL     : '>='  ;
DIFERENTE       : '<>'  ;
PONTO_PONTO     : '..'  ;
MENOR           : '<'   ;
MAIOR           : '>'   ;
IGUAL           : '='   ;
ABRE_PAR        : '('   ;
FECHA_PAR       : ')'   ;
ABRE_COL        : '['   ;
FECHA_COL       : ']'   ;
VIRGULA         : ','   ;
DOIS_PONTOS     : ':'   ;
PONTO           : '.'   ;
MAIS            : '+'   ;
MENOS           : '-'   ;
VEZES           : '*'   ;
BARRA           : '/'   ;
PORCENTAGEM     : '%'   ;
CIRCUNFLEXO     : '^'   ;
AMPERSAND       : '&'   ;

// --- Tokens de erro léxico ---
// Estas regras capturam padrões inválidos para permitir mensagens de erro precisas.
// Devem ficar APÓS todas as regras válidas para não interceptar tokens legítimos.

// Comentário não fechado: '{' com conteúdo até o fim da linha sem '}'.
// Detectado e reportado como "comentario nao fechado".
COMENTARIO_NAO_FECHADO
    : '{' ~[}\n]* '\n'
    ;

// Cadeia não fechada: '"' com conteúdo até o fim da linha sem '"' de fechamento.
// Detectado e reportado como "cadeia literal nao fechada".
// Deve vir ANTES de SIMBOLO_NAO_IDENTIFICADO para ter prioridade pelo match mais longo.
CADEIA_NAO_FECHADA
    : '"' ~["\n]* '\n'
    ;

// Qualquer outro caractere não reconhecido pelas regras acima.
// Detectado e reportado como "simbolo nao identificado".
SIMBOLO_NAO_IDENTIFICADO
    : .
    ;
