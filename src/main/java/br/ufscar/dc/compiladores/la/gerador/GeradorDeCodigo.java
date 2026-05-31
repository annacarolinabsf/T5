package br.ufscar.dc.compiladores.la.gerador;

import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.List;

/**
 * Gerador de código para a linguagem LA.
 *
 * Percorre a AST produzida pelo ANTLR4 e gera código C equivalente.
 * Estende LAGrammarBaseVisitor<String>, onde cada visitXxx retorna
 * o trecho de código C correspondente ao nó visitado.
 *
 * Estratégia geral:
 *   - visitPrograma: emite os #includes e o main()
 *   - visitDeclaracoes: emite #defines, typedefs e protótipos de funções globais
 *   - visitCorpo: emite declarações locais e comandos dentro do main()
 *   - visitCmd*: emite cada comando convertido para C
 *   - Expressões: visitExp*, visitTermo etc. reconstroem a expressão em C
 */
public class GeradorDeCodigo extends LAGrammarBaseVisitor<String> {

    /** Tabela de símbolos para rastrear tipos das variáveis declaradas. */
    private final TabelaDeSimbolos tabela = new TabelaDeSimbolos();

    /**
     * Regra inicial: gera o programa C completo.
     * Estrutura: includes + declarações globais (constantes, tipos, funções) + main()
     */
    @Override
    public String visitPrograma(LAGrammarParser.ProgramaContext ctx) {
        StringBuilder sb = new StringBuilder();

        // Cabeçalhos obrigatórios para I/O em C
        sb.append("#include <stdio.h>\n");
        sb.append("#include <stdlib.h>\n");
        sb.append("#include <string.h>\n");
        sb.append("\n");

        // Emite declarações globais (constantes, tipos, procedimentos, funções)
        sb.append(visitDeclaracoes(ctx.declaracoes()));

        // Emite o corpo principal dentro de main()
        sb.append("int main() {\n");
        sb.append(visitCorpo(ctx.corpo()));
        sb.append("    return 0;\n");
        sb.append("}\n");

        return sb.toString();
    }

    /**
     * Declarações globais: constantes (#define), tipos (typedef) e
     * sub-rotinas (procedimento/função em C).
     */
    @Override
    public String visitDeclaracoes(LAGrammarParser.DeclaracoesContext ctx) {
        StringBuilder sb = new StringBuilder();
        for (LAGrammarParser.Decl_local_globalContext d : ctx.decl_local_global()) {
            sb.append(visitDecl_local_global(d));
        }
        return sb.toString();
    }

    /**
     * Dispatch entre declaração local (variável/constante/tipo) e global
     * (procedimento/função) no nível superior do programa.
     */
    @Override
    public String visitDecl_local_global(LAGrammarParser.Decl_local_globalContext ctx) {
        if (ctx.declaracao_local() != null) {
            return visitDeclaracao_local_global(ctx.declaracao_local());
        } else {
            return visitDeclaracao_global(ctx.declaracao_global());
        }
    }

    /**
     * Declaração local no nível global: constante → #define, tipo → typedef,
     * variável → será tratada dentro de main() separadamente.
     * Aqui emitimos apenas constantes e tipos no escopo global.
     */
    private String visitDeclaracao_local_global(LAGrammarParser.Declaracao_localContext ctx) {
        StringBuilder sb = new StringBuilder();

        if (ctx.getChild(0).getText().equals("constante")) {
            // constante NOME : tipo_basico = valor
            String nome  = ctx.IDENT().getText();
            String valor = ctx.valor_constante().getText();

            // Remove aspas de strings literais para #define
            if (valor.startsWith("\"") && valor.endsWith("\"")) {
                valor = valor.substring(1, valor.length() - 1);
            }

            // Registra na tabela de símbolos como global
            tabela.adicionarGlobal(nome, TabelaDeSimbolos.converterTipo(
                    ctx.tipo_basico().getText()));

            sb.append("#define ").append(nome).append(" ").append(valor).append("\n");

        } else if (ctx.getChild(0).getText().equals("tipo")) {
            // tipo NOME : tipo_composto — typedef antes do main
            String nomeTipo = ctx.IDENT().getText();
            tabela.adicionarGlobal(nomeTipo, TabelaDeSimbolos.TipoLA.TIPO_USUARIO);
            // Registra os campos do typedef para uso em "declare reg: treg"
            if (ctx.tipo().registro() != null) {
                for (LAGrammarParser.VariavelContext campo : ctx.tipo().registro().variavel()) {
                    TabelaDeSimbolos.TipoLA tipoCampo = inferirTipoVariavel(campo);
                    for (LAGrammarParser.IdentificadorContext idCampo : campo.identificador()) {
                        tabela.adicionarCampoStruct(nomeTipo, idCampo.IDENT(0).getText(), tipoCampo);
                    }
                }
            }
            sb.append(gerarTipodef(nomeTipo, ctx.tipo()));

        }
        // declare no nível global → ignorado aqui, será processado no corpo
        return sb.toString();
    }

    /**
     * Gera typedef C para um tipo LA (somente registros são suportados como typedef).
     *
     * @param nomeTipo nome do typedef
     * @param tipoCtx  contexto do tipo LA
     * @return código C do typedef
     */
    private String gerarTipodef(String nomeTipo, LAGrammarParser.TipoContext tipoCtx) {
        if (tipoCtx.registro() != null) {
            StringBuilder sb = new StringBuilder();
            sb.append("typedef struct {\n");
            for (LAGrammarParser.VariavelContext v : tipoCtx.registro().variavel()) {
                sb.append("    ").append(gerarDeclaracaoVariavel(v));
            }
            sb.append("} ").append(nomeTipo).append(";\n\n");
            return sb.toString();
        }
        return "";
    }

    /**
     * Declarações globais: procedimentos e funções.
     * Procedimento → void funcao(params)
     * Função        → tipo funcao(params)
     */
    @Override
    public String visitDeclaracao_global(LAGrammarParser.Declaracao_globalContext ctx) {
        StringBuilder sb = new StringBuilder();

        // Limpa escopo local para a nova sub-rotina
        tabela.limparEscopoLocal();

        String nome = ctx.IDENT().getText();

        if (ctx.getChild(0).getText().equals("procedimento")) {
            // void nome(params)
            sb.append("void ").append(nome).append("(");
            sb.append(gerarParametros(ctx.parametros()));
            sb.append(") {\n");
        } else {
            // funcao: tipo_retorno nome(params)
            String tipoRet = gerarTipoC(ctx.tipo_estendido().getText());
            sb.append(tipoRet).append(" ").append(nome).append("(");
            sb.append(gerarParametros(ctx.parametros()));
            sb.append(") {\n");
        }

        // Declarações locais da sub-rotina
        for (LAGrammarParser.Declaracao_localContext dl : ctx.declaracao_local()) {
            sb.append(gerarDeclaracaoLocal(dl, "    "));
        }

        // Comandos do corpo da sub-rotina
        for (LAGrammarParser.CmdContext cmd : ctx.cmd()) {
            sb.append(visitCmd(cmd));
        }

        if (ctx.getChild(0).getText().equals("procedimento")) {
            sb.append("}\n\n");
        } else {
            sb.append("}\n\n");
        }

        return sb.toString();
    }

    /**
     * Gera a lista de parâmetros formais em C.
     * Parâmetros 'var' são passados por referência (ponteiro em C).
     */
    private String gerarParametros(LAGrammarParser.ParametrosContext ctx) {
        if (ctx == null) return "";

        StringBuilder sb = new StringBuilder();
        boolean primeiro = true;

        for (LAGrammarParser.ParametroContext p : ctx.parametro()) {
            boolean porReferencia = p.getChild(0).getText().equals("var");
            String tipoStr = p.tipo_estendido().getText();

            for (LAGrammarParser.IdentificadorContext id : p.identificador()) {
                if (!primeiro) sb.append(", ");
                primeiro = false;

                String nomeParam = id.IDENT(0).getText();

                // Registra o parâmetro no escopo local
                TabelaDeSimbolos.TipoLA tipoLA = TabelaDeSimbolos.converterTipo(tipoStr);
                tabela.adicionarLocal(nomeParam, tipoLA);

                if (tipoStr.equals("literal")) {
                    // literal é sempre char* quando parâmetro
                    sb.append("char* ").append(nomeParam);
                } else if (porReferencia) {
                    sb.append(gerarTipoC(tipoStr)).append("* ").append(nomeParam);
                } else {
                    sb.append(gerarTipoC(tipoStr)).append(" ").append(nomeParam);
                }
            }
        }
        return sb.toString();
    }

    /**
     * Corpo do algoritmo principal: declarações locais + comandos.
     */
    @Override
    public String visitCorpo(LAGrammarParser.CorpoContext ctx) {
        StringBuilder sb = new StringBuilder();

        // Emite declarações locais (variáveis) indentadas com 4 espaços
        for (LAGrammarParser.Declaracao_localContext dl : ctx.declaracao_local()) {
            sb.append(gerarDeclaracaoLocal(dl, "    "));
        }

        // Emite comandos
        for (LAGrammarParser.CmdContext cmd : ctx.cmd()) {
            sb.append(visitCmd(cmd));
        }

        return sb.toString();
    }

    /**
     * Gera código C para uma declaração local (declare, constante, tipo).
     *
     * @param ctx    contexto da declaração
     * @param indent indentação a usar
     * @return código C da declaração
     */
    private String gerarDeclaracaoLocal(LAGrammarParser.Declaracao_localContext ctx, String indent) {
        StringBuilder sb = new StringBuilder();
        String primeiro = ctx.getChild(0).getText();

        if (primeiro.equals("declare")) {
            // declare variavel → tipo nome;
            sb.append(indent);
            sb.append(gerarDeclaracaoVariavel(ctx.variavel()));

            // Registra variáveis na tabela de símbolos (escopo local)
            registrarVariavel(ctx.variavel(), false);

        } else if (primeiro.equals("constante")) {
            // constante dentro de sub-rotina → #define no topo do arquivo (já emitido)
            // Aqui emitimos localmente se for dentro de bloco
            String nome  = ctx.IDENT().getText();
            String valor = ctx.valor_constante().getText();
            tabela.adicionarLocal(nome, TabelaDeSimbolos.converterTipo(ctx.tipo_basico().getText()));
            sb.append(indent).append("#define ").append(nome).append(" ").append(valor).append("\n");

        } else if (primeiro.equals("tipo")) {
            // tipo dentro de algoritmo → typedef struct dentro de main()
            String nomeTipo = ctx.IDENT().getText();
            tabela.adicionarLocal(nomeTipo, TabelaDeSimbolos.TipoLA.TIPO_USUARIO);
            // Registra os campos do typedef para uso posterior em "declare reg: treg"
            if (ctx.tipo().registro() != null) {
                for (LAGrammarParser.VariavelContext campo : ctx.tipo().registro().variavel()) {
                    TabelaDeSimbolos.TipoLA tipoCampo = inferirTipoVariavel(campo);
                    for (LAGrammarParser.IdentificadorContext idCampo : campo.identificador()) {
                        tabela.adicionarCampoStruct(nomeTipo, idCampo.IDENT(0).getText(), tipoCampo);
                    }
                }
            }
            sb.append(gerarTipodefIndentado(nomeTipo, ctx.tipo(), indent));
        }

        return sb.toString();
    }

    /**
     * Gera typedef struct com indentação.
     */
    private String gerarTipodefIndentado(String nomeTipo, LAGrammarParser.TipoContext tipoCtx, String indent) {
        if (tipoCtx.registro() != null) {
            StringBuilder sb = new StringBuilder();
            sb.append(indent).append("typedef struct {\n");
            for (LAGrammarParser.VariavelContext v : tipoCtx.registro().variavel()) {
                sb.append(indent).append("    ").append(gerarDeclaracaoVariavel(v));
            }
            sb.append(indent).append("} ").append(nomeTipo).append(";\n");
            return sb.toString();
        }
        return "";
    }

    /**
     * Registra variáveis declaradas na tabela de símbolos.
     * Para registros, também registra os tipos dos campos individuais
     * para permitir inferência de tipo em expressões como "reg.nome".
     *
     * @param ctx      contexto de variável
     * @param isGlobal se deve registrar no escopo global ou local
     */
    private void registrarVariavel(LAGrammarParser.VariavelContext ctx, boolean isGlobal) {
        String tipoStr = ctx.tipo().getText();

        // Extrai apenas o tipo básico (remove ^ de ponteiros e [] de vetores)
        String tipoBasicoStr = tipoStr.replaceAll("\\^", "").replaceAll("\\[.*\\]", "");

        TabelaDeSimbolos.TipoLA tipoLA;
        if (tipoStr.startsWith("^")) {
            tipoLA = TabelaDeSimbolos.TipoLA.PONTEIRO;
        } else if (ctx.tipo().registro() != null) {
            tipoLA = TabelaDeSimbolos.TipoLA.REGISTRO;
        } else {
            tipoLA = TabelaDeSimbolos.converterTipo(tipoBasicoStr);
        }

        for (LAGrammarParser.IdentificadorContext id : ctx.identificador()) {
            String nome = id.IDENT(0).getText();
            if (isGlobal) {
                tabela.adicionarGlobal(nome, tipoLA);
            } else {
                tabela.adicionarLocal(nome, tipoLA);
            }

            // Registra campos do registro para inferência de "nome.campo"
            if (ctx.tipo().registro() != null) {
                for (LAGrammarParser.VariavelContext campo : ctx.tipo().registro().variavel()) {
                    TabelaDeSimbolos.TipoLA tipoCampo = inferirTipoVariavel(campo);
                    for (LAGrammarParser.IdentificadorContext idCampo : campo.identificador()) {
                        tabela.adicionarCampoStruct(nome, idCampo.IDENT(0).getText(), tipoCampo);
                    }
                }
            }

            // Se o tipo é um typedef de usuário, copia os campos registrados
            if (tipoLA == TabelaDeSimbolos.TipoLA.TIPO_USUARIO) {
                tabela.copiarCamposStruct(tipoBasicoStr, nome);
            }
        }
    }

    /**
     * Retorna o TipoLA de uma variável simples (não-registro).
     */
    private TabelaDeSimbolos.TipoLA inferirTipoVariavel(LAGrammarParser.VariavelContext ctx) {
        if (ctx.tipo().registro() != null) return TabelaDeSimbolos.TipoLA.REGISTRO;
        String tipoStr = ctx.tipo().getText().replaceAll("\\^", "").replaceAll("\\[.*\\]", "");
        if (ctx.tipo().getText().startsWith("^")) return TabelaDeSimbolos.TipoLA.PONTEIRO;
        return TabelaDeSimbolos.converterTipo(tipoStr);
    }

    /**
     * Gera a declaração C de uma variável LA.
     * Exemplos:
     *   x: inteiro         → int x;
     *   x,y: real          → float x, y;
     *   v[5]: inteiro      → int v[5];
     *   r: registro...     → struct { ... } r;
     *   p: ^inteiro        → int* p;
     *   nome: literal      → char nome[80];
     */
    private String gerarDeclaracaoVariavel(LAGrammarParser.VariavelContext ctx) {
        StringBuilder sb = new StringBuilder();
        LAGrammarParser.TipoContext tipo = ctx.tipo();
        List<LAGrammarParser.IdentificadorContext> ids = ctx.identificador();

        if (tipo.registro() != null) {
            // struct anônima
            sb.append("struct {\n");
            for (LAGrammarParser.VariavelContext campo : tipo.registro().variavel()) {
                sb.append("        ").append(gerarDeclaracaoVariavel(campo));
            }
            sb.append("    } ");
            for (int i = 0; i < ids.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(ids.get(i).IDENT(0).getText());
            }
            sb.append(";\n");
        } else {
            // tipo estendido (com ou sem ponteiro)
            LAGrammarParser.Tipo_estendidoContext te = tipo.tipo_estendido();
            boolean isPointer  = te.getChild(0).getText().equals("^");
            String tipoBaseStr = te.tipo_basico_ident().getText();

            boolean isLiteral = tipoBaseStr.equals("literal");
            String tipoCStr   = gerarTipoC(tipoBaseStr);

            // Literal e ponteiro precisam de uma linha por identificador.
            // Tipos simples podem ser declarados juntos: int x, y;
            if (!isLiteral && !isPointer) {
                // int x, y; ou int v[5];
                sb.append(tipoCStr).append(" ");
                for (int i = 0; i < ids.size(); i++) {
                    if (i > 0) sb.append(", ");
                    LAGrammarParser.IdentificadorContext id = ids.get(i);
                    sb.append(id.IDENT(0).getText());
                    LAGrammarParser.DimensaoContext dim = id.dimensao();
                    if (dim != null && !dim.exp_aritmetica().isEmpty()) {
                        for (LAGrammarParser.Exp_aritmeticaContext expDim : dim.exp_aritmetica()) {
                            sb.append("[").append(visitExp_aritmetica(expDim)).append("]");
                        }
                    }
                }
                sb.append(";\n");
            } else {
                // Uma declaração por linha para literal (char x[80]) e ponteiro (int* x)
                for (LAGrammarParser.IdentificadorContext id : ids) {
                    sb.append(tipoCStr);
                    if (isPointer) sb.append("*");
                    sb.append(" ");
                    sb.append(id.IDENT(0).getText());
                    LAGrammarParser.DimensaoContext dim = id.dimensao();
                    if (dim != null && !dim.exp_aritmetica().isEmpty()) {
                        for (LAGrammarParser.Exp_aritmeticaContext expDim : dim.exp_aritmetica()) {
                            sb.append("[").append(visitExp_aritmetica(expDim)).append("]");
                        }
                    } else if (isLiteral) {
                        // literal sem dimensão explícita → char nome[80]
                        sb.append("[80]");
                    }
                    sb.append(";\n");
                }
            }
        }

        return sb.toString();
    }

    // =========================================================================
    // =========================================================================
    // UTILITÁRIO DE INDENTAÇÃO
    // =========================================================================

    /**
     * Adiciona um prefixo (indentação) a cada linha não-vazia de um bloco de código.
     * Necessário para indentar corretamente comandos multi-linha dentro de blocos
     * (for, while, if, do-while).
     *
     * @param codigo  código C com possivelmente várias linhas
     * @param prefixo string de indentação a adicionar (ex: "    ")
     * @return código com cada linha indentada
     */
    private String indentar(String codigo, String prefixo) {
        if (codigo == null || codigo.isEmpty()) return codigo;
        String[] linhas = codigo.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (String linha : linhas) {
            if (!linha.isEmpty()) {
                sb.append(prefixo).append(linha).append("\n");
            }
        }
        return sb.toString();
    }

    // =========================================================================
    // COMANDOS
    // =========================================================================

    /**
     * Despacha para o visitador do tipo específico de comando.
     */
    @Override
    public String visitCmd(LAGrammarParser.CmdContext ctx) {
        if (ctx.cmdLeia()      != null) return visitCmdLeia(ctx.cmdLeia());
        if (ctx.cmdEscreva()   != null) return visitCmdEscreva(ctx.cmdEscreva());
        if (ctx.cmdSe()        != null) return visitCmdSe(ctx.cmdSe());
        if (ctx.cmdCaso()      != null) return visitCmdCaso(ctx.cmdCaso());
        if (ctx.cmdPara()      != null) return visitCmdPara(ctx.cmdPara());
        if (ctx.cmdEnquanto()  != null) return visitCmdEnquanto(ctx.cmdEnquanto());
        if (ctx.cmdFaca()      != null) return visitCmdFaca(ctx.cmdFaca());
        if (ctx.cmdRetorne()   != null) return visitCmdRetorne(ctx.cmdRetorne());
        if (ctx.cmdAtribuicao()!= null) return visitCmdAtribuicao(ctx.cmdAtribuicao());
        if (ctx.cmdChamada()   != null) return visitCmdChamada(ctx.cmdChamada());
        return "";
    }

    /**
     * leia(x) → scanf("%d", &x) ou gets(x) para literal.
     * Múltiplos identificadores geram múltiplas chamadas.
     */
    @Override
    public String visitCmdLeia(LAGrammarParser.CmdLeiaContext ctx) {
        StringBuilder sb = new StringBuilder();
        for (LAGrammarParser.IdentificadorContext id : ctx.identificador()) {
            String nomeVar = id.IDENT(0).getText();
            TabelaDeSimbolos.TipoLA tipo = tabela.getTipo(nomeVar);

            String acesso = visitIdentificador(id);

            if (tipo == TabelaDeSimbolos.TipoLA.LITERAL) {
                sb.append("    gets(").append(acesso).append(");\n");
            } else if (tipo == TabelaDeSimbolos.TipoLA.REAL) {
                sb.append("    scanf(\"%f\",&").append(acesso).append(");\n");
            } else {
                // inteiro, logico, padrão
                sb.append("    scanf(\"%d\",&").append(acesso).append(");\n");
            }
        }
        return sb.toString();
    }

    /**
     * escreva(expr1, expr2, ...) → printf com formato adequado.
     * Cada expressão gera uma chamada printf separada ou combinada.
     *
     * Estratégia: agrupa expressões consecutivas em um único printf quando
     * possível (mesmo tipo), mas por simplicidade e correção gera um printf
     * por expressão.
     *
     * escreval adiciona "\n" ao final.
     */
    @Override
    public String visitCmdEscreva(LAGrammarParser.CmdEscrevaContext ctx) {
        StringBuilder sb = new StringBuilder();
        boolean isEscreval = ctx.getChild(0).getText().equals("escreval");

        for (LAGrammarParser.ExpressaoContext expr : ctx.expressao()) {
            String exprC  = visitExpressao(expr);
            String formato = inferirFormato(expr);

            if (formato.equals("\"%s\"")) {
                // String literal: printf("texto") sem variável extra
                if (exprC.startsWith("\"") && exprC.endsWith("\"")) {
                    sb.append("    printf(").append(exprC).append(");\n");
                } else {
                    sb.append("    printf(\"%s\",").append(exprC).append(");\n");
                }
            } else {
                sb.append("    printf(\"").append(formato.replace("\"", ""))
                  .append("\",").append(exprC).append(");\n");
            }
        }

        if (isEscreval) {
            sb.append("    printf(\"\\n\");\n");
        }

        return sb.toString();
    }

    /**
     * Infere o formato printf (%d, %f, %s) de uma expressão.
     * Verifica se é cadeia literal, identificador com tipo conhecido, etc.
     */
    private String inferirFormato(LAGrammarParser.ExpressaoContext expr) {
        String texto = expr.getText();

        // Cadeia literal entre aspas → %s (mas printf direta)
        if (texto.startsWith("\"") && texto.endsWith("\"")) {
            return "\"%s\"";
        }

        // Tenta extrair o nome da variável mais simples da expressão
        // para consultar a tabela de símbolos
        TabelaDeSimbolos.TipoLA tipo = inferirTipoExpressao(expr);

        switch (tipo) {
            case REAL:    return "\"%f\"";
            case LITERAL: return "\"%s\"";
            case INTEIRO:
            case LOGICO:
            default:      return "\"%d\"";
        }
    }

    /**
     * Infere o tipo de uma expressão percorrendo a hierarquia da AST
     * e consultando a tabela de símbolos.
     */
    private TabelaDeSimbolos.TipoLA inferirTipoExpressao(LAGrammarParser.ExpressaoContext expr) {
        // Expressão lógica composta → logico
        if (expr.op_logico_1() != null && !expr.op_logico_1().isEmpty()) {
            return TabelaDeSimbolos.TipoLA.LOGICO;
        }

        // Desce para termo_logico → fator_logico → parcela_logica → exp_relacional
        LAGrammarParser.Termo_logicoContext tl = expr.termo_logico(0);
        if (tl == null) return TabelaDeSimbolos.TipoLA.INTEIRO;

        if (tl.op_logico_2() != null && !tl.op_logico_2().isEmpty()) {
            return TabelaDeSimbolos.TipoLA.LOGICO;
        }

        LAGrammarParser.Fator_logicoContext fl = tl.fator_logico(0);
        if (fl == null) return TabelaDeSimbolos.TipoLA.INTEIRO;

        // 'nao' presente → logico
        if (fl.getChildCount() > 1) return TabelaDeSimbolos.TipoLA.LOGICO;

        LAGrammarParser.Parcela_logicaContext pl = fl.parcela_logica();
        if (pl == null) return TabelaDeSimbolos.TipoLA.INTEIRO;

        // 'verdadeiro' ou 'falso' → logico
        String textopl = pl.getText();
        if (textopl.equals("verdadeiro") || textopl.equals("falso")) {
            return TabelaDeSimbolos.TipoLA.LOGICO;
        }

        // exp_relacional com operador → inteiro (resultado booleano)
        LAGrammarParser.Exp_relacionalContext er = pl.exp_relacional();
        if (er == null) return TabelaDeSimbolos.TipoLA.INTEIRO;

        if (er.op_relacional() != null) {
            return TabelaDeSimbolos.TipoLA.INTEIRO;
        }

        return inferirTipoExpAritmetica(er.exp_aritmetica(0));
    }

    /**
     * Infere o tipo de uma expressão aritmética.
     * Se qualquer parcela for real → resultado é real.
     * Se algum identificador for real → resultado é real.
     */
    private TabelaDeSimbolos.TipoLA inferirTipoExpAritmetica(LAGrammarParser.Exp_aritmeticaContext ea) {
        if (ea == null) return TabelaDeSimbolos.TipoLA.INTEIRO;

        // Verifica cada termo
        for (LAGrammarParser.TermoContext termo : ea.termo()) {
            for (LAGrammarParser.FatorContext fator : termo.fator()) {
                for (LAGrammarParser.ParcelaContext parcela : fator.parcela()) {
                    TabelaDeSimbolos.TipoLA t = inferirTipoParcela(parcela);
                    if (t == TabelaDeSimbolos.TipoLA.REAL)    return TabelaDeSimbolos.TipoLA.REAL;
                    if (t == TabelaDeSimbolos.TipoLA.LITERAL)  return TabelaDeSimbolos.TipoLA.LITERAL;
                }
            }
        }
        return TabelaDeSimbolos.TipoLA.INTEIRO;
    }

    /**
     * Infere o tipo de uma parcela (folha da expressão aritmética).
     */
    private TabelaDeSimbolos.TipoLA inferirTipoParcela(LAGrammarParser.ParcelaContext p) {
        if (p.parcela_nao_unario() != null) {
            // Cadeia literal → literal
            if (p.parcela_nao_unario().CADEIA() != null) {
                return TabelaDeSimbolos.TipoLA.LITERAL;
            }
        }
        if (p.parcela_unario() != null) {
            LAGrammarParser.Parcela_unarioContext pu = p.parcela_unario();

            // Número real explícito
            if (pu.NUM_REAL() != null) return TabelaDeSimbolos.TipoLA.REAL;

            // Identificador: consulta tabela (suporta "reg.campo" via caminho completo)
            if (pu.identificador() != null) {
                List<TerminalNode> idents = pu.identificador().IDENT();

                if (idents.size() > 1) {
                    // Monta o caminho completo: "reg.nome"
                    StringBuilder path = new StringBuilder(idents.get(0).getText());
                    for (int i = 1; i < idents.size(); i++) {
                        path.append(".").append(idents.get(i).getText());
                    }
                    TabelaDeSimbolos.TipoLA tc = tabela.getTipo(path.toString());
                    if (tc != TabelaDeSimbolos.TipoLA.INVALIDO) return tc;
                }

                return tabela.getTipo(idents.get(0).getText());
            }

            // Chamada de função: consulta tabela pelo nome
            if (pu.IDENT() != null) {
                return tabela.getTipo(pu.IDENT().getText());
            }

            // Subexpressão parentética
            if (!pu.expressao().isEmpty()) {
                return inferirTipoExpressao(pu.expressao().get(0));
            }
        }
        return TabelaDeSimbolos.TipoLA.INTEIRO;
    }

    /**
     * se expressao entao cmd* [senao cmd*] fim_se
     * → if (cond) { ... } [else { ... }]
     */
    @Override
    public String visitCmdSe(LAGrammarParser.CmdSeContext ctx) {
        StringBuilder sb = new StringBuilder();
        String cond = visitExpressao(ctx.expressao());

        sb.append("    if (").append(cond).append(") {\n");

        // Comandos do ramo 'entao'
        // Tokens: 'se' expr 'entao' cmd* ['senao' cmd*] 'fim_se'
        // Percorremos os filhos para separar entao/senao
        boolean noSenao = false;
        for (int i = 0; i < ctx.getChildCount(); i++) {
            if (ctx.getChild(i).getText().equals("senao")) {
                noSenao = true;
            }
        }

        List<LAGrammarParser.CmdContext> cmds = ctx.cmd();
        int totalCmds = cmds.size();

        // Descobre quantos cmds são do 'entao' contando até o token 'senao'
        int indexSenao = -1;
        for (int i = 0; i < ctx.getChildCount(); i++) {
            if (ctx.getChild(i).getText().equals("senao")) {
                indexSenao = i;
                break;
            }
        }

        if (!noSenao) {
            // Sem senao: todos os cmds são do entao
            for (LAGrammarParser.CmdContext c : cmds) {
                sb.append(indentar(visitCmd(c), "    "));
            }
            sb.append("    }\n");
        } else {
            // Com senao: separa cmds pelo token 'senao'
            int cmdAntesSenao = 0;
            for (int i = 0; i < ctx.getChildCount(); i++) {
                if (ctx.getChild(i).getText().equals("senao")) break;
                if (ctx.getChild(i) instanceof LAGrammarParser.CmdContext) {
                    cmdAntesSenao++;
                }
            }

            for (int i = 0; i < cmdAntesSenao && i < cmds.size(); i++) {
                sb.append(indentar(visitCmd(cmds.get(i)), "    "));
            }
            sb.append("    }\n    else {\n");
            for (int i = cmdAntesSenao; i < cmds.size(); i++) {
                sb.append(indentar(visitCmd(cmds.get(i)), "    "));
            }
            sb.append("    }\n");
        }

        return sb.toString();
    }

    /**
     * caso exp_aritmetica seja selecao [senao cmd*] fim_caso
     * → switch (expr) { case N: ... break; default: ... }
     *
     * Intervalos "n..m" são expandidos em cases individuais.
     */
    @Override
    public String visitCmdCaso(LAGrammarParser.CmdCasoContext ctx) {
        StringBuilder sb = new StringBuilder();
        String expr = visitExp_aritmetica(ctx.exp_aritmetica());

        sb.append("    switch (").append(expr).append(") {\n");

        // Itera sobre cada item da seleção
        for (LAGrammarParser.Item_selecaoContext item : ctx.selecao().item_selecao()) {
            // Expande os números/intervalos em cases
            for (LAGrammarParser.Numero_intervaloContext ni : item.constantes().numero_intervalo()) {
                expandirCases(ni, sb);
            }
            // Comandos do item
            for (LAGrammarParser.CmdContext c : item.cmd()) {
                sb.append(indentar(visitCmd(c), "        "));
            }
            sb.append("        break;\n");
        }

        // Ramo 'senao' → default
        boolean temSenao = false;
        for (int i = 0; i < ctx.getChildCount(); i++) {
            if (ctx.getChild(i).getText().equals("senao")) {
                temSenao = true;
                break;
            }
        }

        if (temSenao) {
            sb.append("        default:\n");
            for (LAGrammarParser.CmdContext c : ctx.cmd()) {
                sb.append(indentar(visitCmd(c), "        "));
            }
        }

        sb.append("    }\n");
        return sb.toString();
    }

    /**
     * Expande um numero_intervalo em cases C.
     * "2" → "case 2:"
     * "3..7" → "case 3: case 4: case 5: case 6: case 7:"
     */
    private void expandirCases(LAGrammarParser.Numero_intervaloContext ni, StringBuilder sb) {
        List<TerminalNode> nums = ni.NUM_INT();
        int sinal = (ni.op_unario() != null && !ni.op_unario().isEmpty()) ? -1 : 1;

        if (nums.size() == 1) {
            int val = sinal * Integer.parseInt(nums.get(0).getText());
            sb.append("        case ").append(val).append(":\n");
        } else {
            // Intervalo n..m
            int inicio = Integer.parseInt(nums.get(0).getText());
            int fim    = Integer.parseInt(nums.get(1).getText());
            // O sinal unário se aplica ao primeiro número
            if (sinal == -1) inicio = -inicio;
            for (int v = inicio; v <= fim; v++) {
                sb.append("        case ").append(v).append(":\n");
            }
        }
    }

    /**
     * para IDENT <- inicio ate fim faca cmd* fim_para
     * → for (i = inicio; i <= fim; i++) { ... }
     */
    @Override
    public String visitCmdPara(LAGrammarParser.CmdParaContext ctx) {
        StringBuilder sb = new StringBuilder();
        String var    = ctx.IDENT().getText();
        String inicio = visitExp_aritmetica(ctx.exp_aritmetica(0));
        String fim    = visitExp_aritmetica(ctx.exp_aritmetica(1));

        sb.append("    for (").append(var).append(" = ").append(inicio)
          .append("; ").append(var).append(" <= ").append(fim)
          .append("; ").append(var).append("++) {\n");

        for (LAGrammarParser.CmdContext c : ctx.cmd()) {
            sb.append(indentar(visitCmd(c), "    "));
        }

        sb.append("    }\n");
        return sb.toString();
    }

    /**
     * enquanto expressao faca cmd* fim_enquanto
     * → while (cond) { ... }
     */
    @Override
    public String visitCmdEnquanto(LAGrammarParser.CmdEnquantoContext ctx) {
        StringBuilder sb = new StringBuilder();
        String cond = visitExpressao(ctx.expressao());

        sb.append("    while (").append(cond).append(") {\n");
        for (LAGrammarParser.CmdContext c : ctx.cmd()) {
            sb.append(indentar(visitCmd(c), "    "));
        }
        sb.append("    }\n");
        return sb.toString();
    }

    /**
     * faca cmd* ate expressao
     * → do { ... } while (!(cond));
     *
     * A condição LA é "pare quando cond for verdadeira" → negar em C.
     */
    @Override
    public String visitCmdFaca(LAGrammarParser.CmdFacaContext ctx) {
        StringBuilder sb = new StringBuilder();

        sb.append("    do {\n");
        for (LAGrammarParser.CmdContext c : ctx.cmd()) {
            sb.append(indentar(visitCmd(c), "    "));
        }
        sb.append("    } while (").append(visitExpressao(ctx.expressao())).append(");\n");
        return sb.toString();
    }

    /**
     * retorne expressao
     * → return expr;
     */
    @Override
    public String visitCmdRetorne(LAGrammarParser.CmdRetorneContext ctx) {
        return "    return " + visitExpressao(ctx.expressao()) + ";\n";
    }

    /**
     * [^]identificador <- expressao
     * → identificador = expr;  (ou *ident = expr para ponteiros)
     *
     * Campos de registro com literal usam strcpy.
     */
    @Override
    public String visitCmdAtribuicao(LAGrammarParser.CmdAtribuicaoContext ctx) {
        boolean isDeref = ctx.getChild(0).getText().equals("^");
        LAGrammarParser.IdentificadorContext id = ctx.identificador();
        String nomeVar = id.IDENT(0).getText();

        String lhs = visitIdentificador(id);
        if (isDeref) lhs = "*" + lhs;

        String rhs = visitExpressao(ctx.expressao());

        // Determina o tipo do lado esquerdo
        TabelaDeSimbolos.TipoLA tipo = tabela.getTipo(nomeVar);

        // Acesso a campo de registro: busca pelo caminho completo (ex: "reg.nome")
        if (id.IDENT().size() > 1) {
            StringBuilder path = new StringBuilder(id.IDENT(0).getText());
            for (int i = 1; i < id.IDENT().size(); i++) {
                path.append(".").append(id.IDENT(i).getText());
            }
            TabelaDeSimbolos.TipoLA tc = tabela.getTipo(path.toString());
            if (tc != TabelaDeSimbolos.TipoLA.INVALIDO) {
                tipo = tc;
            }
        }

        if (tipo == TabelaDeSimbolos.TipoLA.LITERAL && !isDeref) {
            // literal usa strcpy
            return "    strcpy(" + lhs + "," + rhs + ");\n";
        }

        return "    " + lhs + " = " + rhs + ";\n";
    }

    /**
     * IDENT(expr1, expr2, ...) → chamada de função/procedimento em C.
     */
    @Override
    public String visitCmdChamada(LAGrammarParser.CmdChamadaContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("    ").append(ctx.IDENT().getText()).append("(");
        List<LAGrammarParser.ExpressaoContext> args = ctx.expressao();
        for (int i = 0; i < args.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(visitExpressao(args.get(i)));
        }
        sb.append(");\n");
        return sb.toString();
    }

    // =========================================================================
    // EXPRESSÕES
    // =========================================================================

    /**
     * Expressão lógica: termo_logico (ou termo_logico)*
     * 'ou' → ||
     */
    @Override
    public String visitExpressao(LAGrammarParser.ExpressaoContext ctx) {
        StringBuilder sb = new StringBuilder();
        List<LAGrammarParser.Termo_logicoContext> termos = ctx.termo_logico();
        for (int i = 0; i < termos.size(); i++) {
            if (i > 0) sb.append(" || ");
            sb.append(visitTermo_logico(termos.get(i)));
        }
        return sb.toString();
    }

    /**
     * Termo lógico: fator_logico (e fator_logico)*
     * 'e' → &&
     */
    @Override
    public String visitTermo_logico(LAGrammarParser.Termo_logicoContext ctx) {
        StringBuilder sb = new StringBuilder();
        List<LAGrammarParser.Fator_logicoContext> fatores = ctx.fator_logico();
        for (int i = 0; i < fatores.size(); i++) {
            if (i > 0) sb.append(" && ");
            sb.append(visitFator_logico(fatores.get(i)));
        }
        return sb.toString();
    }

    /**
     * Fator lógico: [nao] parcela_logica
     * 'nao' → !
     */
    @Override
    public String visitFator_logico(LAGrammarParser.Fator_logicoContext ctx) {
        boolean temNao = ctx.getChild(0).getText().equals("nao");
        String parcela = visitParcela_logica(ctx.parcela_logica());
        return temNao ? "!(" + parcela + ")" : parcela;
    }

    /**
     * Parcela lógica: booleano literal ou expressão relacional.
     */
    @Override
    public String visitParcela_logica(LAGrammarParser.Parcela_logicaContext ctx) {
        String texto = ctx.getChild(0).getText();
        if (texto.equals("verdadeiro")) return "1";
        if (texto.equals("falso"))      return "0";
        return visitExp_relacional(ctx.exp_relacional());
    }

    /**
     * Expressão relacional: exp_aritmetica [op_relacional exp_aritmetica]
     * '=' → '==' em C
     * '<>' → '!='
     */
    @Override
    public String visitExp_relacional(LAGrammarParser.Exp_relacionalContext ctx) {
        String esq = visitExp_aritmetica(ctx.exp_aritmetica(0));
        if (ctx.op_relacional() == null) return esq;

        String op  = converterOpRelacional(ctx.op_relacional().getText());
        String dir = visitExp_aritmetica(ctx.exp_aritmetica(1));
        return esq + " " + op + " " + dir;
    }

    /**
     * Converte operadores relacionais LA → C.
     */
    private String converterOpRelacional(String op) {
        switch (op) {
            case "=":  return "==";
            case "<>": return "!=";
            default:   return op; // >=, <=, >, < já são iguais
        }
    }

    /**
     * Expressão aritmética: termo (op1 termo)*
     * op1: + ou -
     */
    @Override
    public String visitExp_aritmetica(LAGrammarParser.Exp_aritmeticaContext ctx) {
        StringBuilder sb = new StringBuilder();
        List<LAGrammarParser.TermoContext> termos = ctx.termo();
        List<LAGrammarParser.Op1Context>   ops    = ctx.op1();

        sb.append(visitTermo(termos.get(0)));
        for (int i = 0; i < ops.size(); i++) {
            sb.append(" ").append(ops.get(i).getText()).append(" ");
            sb.append(visitTermo(termos.get(i + 1)));
        }
        return sb.toString();
    }

    /**
     * Termo: fator (op2 fator)*
     * op2: * ou /
     */
    @Override
    public String visitTermo(LAGrammarParser.TermoContext ctx) {
        StringBuilder sb = new StringBuilder();
        List<LAGrammarParser.FatorContext> fatores = ctx.fator();
        List<LAGrammarParser.Op2Context>   ops     = ctx.op2();

        sb.append(visitFator(fatores.get(0)));
        for (int i = 0; i < ops.size(); i++) {
            sb.append(" ").append(ops.get(i).getText()).append(" ");
            sb.append(visitFator(fatores.get(i + 1)));
        }
        return sb.toString();
    }

    /**
     * Fator: parcela (op3 parcela)*
     * op3: % (módulo)
     */
    @Override
    public String visitFator(LAGrammarParser.FatorContext ctx) {
        StringBuilder sb = new StringBuilder();
        List<LAGrammarParser.ParcelaContext> parcelas = ctx.parcela();
        List<LAGrammarParser.Op3Context>     ops      = ctx.op3();

        sb.append(visitParcela(parcelas.get(0)));
        for (int i = 0; i < ops.size(); i++) {
            sb.append(" ").append(ops.get(i).getText()).append(" ");
            sb.append(visitParcela(parcelas.get(i + 1)));
        }
        return sb.toString();
    }

    /**
     * Parcela: [op_unario] parcela_unario | parcela_nao_unario
     */
    @Override
    public String visitParcela(LAGrammarParser.ParcelaContext ctx) {
        if (ctx.parcela_nao_unario() != null) {
            return visitParcela_nao_unario(ctx.parcela_nao_unario());
        }

        // parcela_unario com sinal unário opcional
        boolean temMenos = (ctx.op_unario() != null && ctx.op_unario().getText().equals("-"));
        String valor = visitParcela_unario(ctx.parcela_unario());
        return temMenos ? "-" + valor : valor;
    }

    /**
     * Parcela unária: [^]identificador | IDENT(args) | NUM_INT | NUM_REAL | (expr)
     */
    @Override
    public String visitParcela_unario(LAGrammarParser.Parcela_unarioContext ctx) {
        if (ctx.NUM_INT()  != null) return ctx.NUM_INT().getText();
        if (ctx.NUM_REAL() != null) return ctx.NUM_REAL().getText();

        // Chamada de função: IDENT(expr, ...)
        if (ctx.IDENT() != null) {
            StringBuilder sb = new StringBuilder();
            sb.append(ctx.IDENT().getText()).append("(");
            List<LAGrammarParser.ExpressaoContext> args = ctx.expressao();
            for (int i = 0; i < args.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(visitExpressao(args.get(i)));
            }
            sb.append(")");
            return sb.toString();
        }

        // Expressão entre parênteses: '(' expressao ')'
        if (!ctx.expressao().isEmpty()) {
            return "(" + visitExpressao(ctx.expressao().get(0)) + ")";
        }

        // [^]identificador
        boolean isDeref = ctx.getChild(0).getText().equals("^");
        String id = visitIdentificador(ctx.identificador());
        return isDeref ? "*" + id : id;
    }

    /**
     * Parcela não-unária: &identificador | CADEIA
     */
    @Override
    public String visitParcela_nao_unario(LAGrammarParser.Parcela_nao_unarioContext ctx) {
        if (ctx.CADEIA() != null) {
            return ctx.CADEIA().getText();
        }
        // &identificador → endereço em C
        return "&" + visitIdentificador(ctx.identificador());
    }

    /**
     * Identificador: IDENT (.IDENT)* [dimensao]
     * Gera acesso em C: nome, nome.campo, nome[idx], nome.campo[idx]
     */
    @Override
    public String visitIdentificador(LAGrammarParser.IdentificadorContext ctx) {
        StringBuilder sb = new StringBuilder();
        List<TerminalNode> idents = ctx.IDENT();

        // Monta acesso com ponto (campo de registro)
        sb.append(idents.get(0).getText());
        for (int i = 1; i < idents.size(); i++) {
            sb.append(".").append(idents.get(i).getText());
        }

        // Índices de vetor
        LAGrammarParser.DimensaoContext dim = ctx.dimensao();
        if (dim != null) {
            for (LAGrammarParser.Exp_aritmeticaContext ea : dim.exp_aritmetica()) {
                sb.append("[").append(visitExp_aritmetica(ea)).append("]");
            }
        }

        return sb.toString();
    }

    // =========================================================================
    // UTILITÁRIOS DE TIPO
    // =========================================================================

    /**
     * Converte um tipo LA (string) para o tipo equivalente em C.
     *
     * @param tipoLA string do tipo LA
     * @return string do tipo C
     */
    private String gerarTipoC(String tipoLA) {
        // Remove ^ de ponteiro se presente
        String base = tipoLA.replaceAll("\\^", "");
        switch (base) {
            case "inteiro": return "int";
            case "real":    return "float";
            case "literal": return "char";
            case "logico":  return "int";
            default:        return base; // tipo definido pelo usuário
        }
    }
}
