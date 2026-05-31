package br.ufscar.dc.compiladores.la.gerador;

import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.misc.ParseCancellationException;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/**
 * Ponto de entrada do compilador LA → C.
 *
 * Uso:
 *   java -jar compilador.jar <arquivo_entrada> <arquivo_saida>
 *
 * Comportamento:
 *   1. Análise léxica: detecta tokens inválidos (COMENTARIO_NAO_FECHADO,
 *      CADEIA_NAO_FECHADA, SIMBOLO_NAO_IDENTIFICADO).
 *   2. Análise sintática: verifica a estrutura do programa LA.
 *   3. Se houver erros léxicos ou sintáticos, salva as mensagens de erro
 *      seguidas de "Fim da compilacao" no arquivo de saída.
 *   4. Se não houver erros, gera código C equivalente e salva no arquivo.
 *
 * A saída é SEMPRE gravada no arquivo; nada é impresso no terminal.
 */
public class Main {

    public static void main(String[] args) {
        // Valida os dois argumentos obrigatórios
        if (args.length != 2) {
            System.err.println("Uso: java -jar compilador.jar <arquivo_entrada> <arquivo_saida>");
            System.exit(1);
        }

        String caminhoEntrada = args[0];
        String caminhoSaida   = args[1];

        StringBuilder saida = new StringBuilder();

        try {
            // Lê o arquivo de entrada como fluxo de caracteres UTF-8
            CharStream input = CharStreams.fromFileName(caminhoEntrada, StandardCharsets.UTF_8);

            // ----------------------------------------------------------------
            // FASE 1: Análise Léxica
            // ----------------------------------------------------------------

            LAGrammarLexer lexer = new LAGrammarLexer(input);
            lexer.removeErrorListeners();
            MyErrorListener lexerErrorListener = new MyErrorListener();
            lexer.addErrorListener(lexerErrorListener);

            // Tokeniza todo o arquivo para inspeção dos tokens de erro
            CommonTokenStream tokenStream = new CommonTokenStream(lexer);
            tokenStream.fill();

            // Verifica erros do listener (token recognition error)
            if (lexerErrorListener.temErro()) {
                saida.append(lexerErrorListener.getMensagemErro());
                saida.append("Fim da compilacao\n");
                gravarSaida(caminhoSaida, saida.toString());
                return;
            }

            // Verifica tokens de erro léxico especiais inseridos pela gramática
            for (Token token : tokenStream.getTokens()) {
                if (token.getType() == LAGrammarLexer.COMENTARIO_NAO_FECHADO) {
                    saida.append(String.format("Linha %d: comentario nao fechado%n",
                            token.getLine()));
                    saida.append("Fim da compilacao\n");
                    gravarSaida(caminhoSaida, saida.toString());
                    return;
                }
                if (token.getType() == LAGrammarLexer.CADEIA_NAO_FECHADA) {
                    saida.append(String.format("Linha %d: cadeia literal nao fechada%n",
                            token.getLine()));
                    saida.append("Fim da compilacao\n");
                    gravarSaida(caminhoSaida, saida.toString());
                    return;
                }
                if (token.getType() == LAGrammarLexer.SIMBOLO_NAO_IDENTIFICADO) {
                    saida.append(String.format("Linha %d: %s - simbolo nao identificado%n",
                            token.getLine(), token.getText()));
                    saida.append("Fim da compilacao\n");
                    gravarSaida(caminhoSaida, saida.toString());
                    return;
                }
            }

            // ----------------------------------------------------------------
            // FASE 2: Análise Sintática
            // ----------------------------------------------------------------

            tokenStream.reset();

            LAGrammarParser parser = new LAGrammarParser(tokenStream);
            parser.removeErrorListeners();
            MyErrorListener parserErrorListener = new MyErrorListener();
            parser.addErrorListener(parserErrorListener);

            LAGrammarParser.ProgramaContext arvore = null;
            try {
                arvore = parser.programa();
            } catch (ParseCancellationException pce) {
                // Erro sintático: interrompido pelo MyErrorListener
            }

            if (parserErrorListener.temErro()) {
                saida.append(parserErrorListener.getMensagemErro());
                saida.append("Fim da compilacao\n");
                gravarSaida(caminhoSaida, saida.toString());
                return;
            }

            // ----------------------------------------------------------------
            // FASE 3: Geração de Código C
            // ----------------------------------------------------------------

            GeradorDeCodigo gerador = new GeradorDeCodigo();
            String codigoC = gerador.visit(arvore);
            gravarSaida(caminhoSaida, codigoC);
            return;

        } catch (IOException e) {
            System.err.println("Erro ao ler arquivo de entrada: " + e.getMessage());
            System.exit(1);
        }

        // Fallback: só chega aqui em caso de erro não tratado
        saida.append("Fim da compilacao\n");
        gravarSaida(caminhoSaida, saida.toString());
    }

    /**
     * Grava o conteúdo no arquivo de saída em UTF-8.
     *
     * @param caminho  caminho completo do arquivo de saída
     * @param conteudo string a ser gravada
     */
    private static void gravarSaida(String caminho, String conteudo) {
        try (PrintWriter escritor = new PrintWriter(
                new OutputStreamWriter(
                        new FileOutputStream(caminho),
                        StandardCharsets.UTF_8
                )
        )) {
            escritor.print(conteudo);
        } catch (IOException e) {
            System.err.println("Erro ao gravar arquivo de saída: " + e.getMessage());
            System.exit(1);
        }
    }
}
