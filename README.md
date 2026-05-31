# T5 — Gerador de Código da Linguagem LA

Disciplina: Construção de Compiladores — DC/UFSCar
Professor: Daniel Lucrédio

**Membros do grupo:**
- Anna Carolina Brito Santos Farias (RA: 811448)
- Yasmin Victoria Oliveira (RA: 812308)
- Vitor Yuki Inumaru Ferreira (RA: 794041)

---

## Descrição

Implementação de um **gerador de código** para a linguagem LA (_Linguagem Algorítmica_), desenvolvida pelo Prof. Jander no DC/UFSCar.

O programa lê um arquivo de código-fonte LA e, se não houver erros, gera um arquivo com **código C equivalente**, compilável com GCC. Caso haja erros léxicos ou sintáticos, reporta o primeiro erro encontrado e encerra. Ao final de cada execução com erro, sempre escreve `Fim da compilacao`.

---

## Formato da saída

| Situação | Saída gerada |
|---|---|
| Programa válido | Código C compilável |
| Símbolo não reconhecido | `Linha N: X - simbolo nao identificado` + `Fim da compilacao` |
| Comentário não fechado | `Linha N: comentario nao fechado` + `Fim da compilacao` |
| Cadeia não fechada | `Linha N: cadeia literal nao fechada` + `Fim da compilacao` |
| Erro sintático | `Linha N: erro sintatico proximo a TOKEN` + `Fim da compilacao` |

---

## Pré-requisitos

| Ferramenta | Versão mínima | Como instalar |
|---|---|---|
| Java (JDK) | 11 | [adoptium.net](https://adoptium.net) ou `brew install --cask temurin` (macOS) |
| Apache Maven | 3.6 | [maven.apache.org](https://maven.apache.org/download.cgi) ou `brew install maven` (macOS) |
| GCC | qualquer | `brew install gcc` (macOS) / `apt install gcc` (Linux) |

Verifique se estão instalados:

```bash
java -version
mvn -version
gcc --version
```

---

## Como compilar

```bash
cd t5-compiladores
mvn package
```

O comando acima:
1. Executa o **ANTLR4** para gerar o lexer, o parser e o visitor a partir de `LAGrammar.g4`
2. Compila o código Java gerado junto com o código do projeto
3. Empacota tudo (incluindo o runtime do ANTLR4) em um único JAR executável

O JAR será gerado em:

```
t5-compiladores/target/compilador.jar
```

---

## Como executar

```bash
java -jar t5-compiladores/target/compilador.jar <arquivo_entrada> <arquivo_saida>
```

- `<arquivo_entrada>` — caminho completo para o arquivo com código-fonte LA (`.alg`)
- `<arquivo_saida>` — caminho completo para o arquivo onde a saída será gravada

> A saída é **sempre** gravada no arquivo. Nada é impresso no terminal.

### Exemplos

**Programa válido** — declaração, leitura e impressão de inteiro:

```
algoritmo
  declare
    x: inteiro
  leia(x)
  escreva(x)
fim_algoritmo
```

```c
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

int main() {
    int x;
    scanf("%d",&x);
    printf("%d",x);
    return 0;
}
```

**Erro sintático** — `algoritmo` ausente:

```
declare
  nome: literal
leia(nome)
fim_algoritmo
```

```
Linha 3: erro sintatico proximo a leia
Fim da compilacao
```

**Erro léxico** — símbolo inválido:

```
algoritmo
declare
  nome@ literal
fim_algoritmo
```

```
Linha 3: @ - simbolo nao identificado
Fim da compilacao
```

---

## Estrutura do projeto

```
t5-compiladores/
├── src/
│   └── main/
│       ├── antlr4/
│       │   └── br/ufscar/dc/compiladores/la/gerador/
│       │       └── LAGrammar.g4          # Gramática ANTLR4 (lexer + parser + visitor da linguagem LA)
│       └── java/
│           └── br/ufscar/dc/compiladores/la/gerador/
│               ├── Main.java             # Ponto de entrada; orquestra léxico, sintático e geração
│               ├── MyErrorListener.java  # Listener de erros léxicos e sintáticos
│               ├── TabelaDeSimbolos.java # Tabela de tipos usada para inferir formatos de printf/scanf
│               └── GeradorDeCodigo.java  # Visitor que percorre a AST e gera o código C
├── pom.xml                               # Configuração Maven com plugin ANTLR4 (visitor=true) e shade
└── target/
    └── compilador.jar                    # Gerado após `mvn package`
```

---

## Tecnologias utilizadas

- **Java 11+**
- **ANTLR 4.13.1** — gerador de lexer/parser/visitor a partir da gramática `.g4`
- **Maven 3.6+** — gerenciamento de dependências e build
