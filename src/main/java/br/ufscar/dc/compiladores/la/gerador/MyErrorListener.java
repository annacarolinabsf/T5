package br.ufscar.dc.compiladores.la.gerador;

import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.misc.ParseCancellationException;

/**
 * Listener de erros para o analisador léxico e sintático da linguagem LA.
 * Captura o primeiro erro encontrado e interrompe a análise imediatamente.
 *
 * Formatos de saída:
 *   Léxico (símbolo):    "Linha N: X - simbolo nao identificado"
 *   Léxico (comentário): "Linha N: comentario nao fechado"
 *   Sintático:           "Linha N: erro sintatico proximo a TOKEN"
 */
public class MyErrorListener extends BaseErrorListener {

    /** Acumula a mensagem do primeiro erro encontrado. */
    private final StringBuilder erros = new StringBuilder();

    /** Indica se algum erro já foi registrado. */
    private boolean temErro = false;

    public boolean temErro() {
        return temErro;
    }

    public String getMensagemErro() {
        return erros.toString();
    }

    @Override
    public void syntaxError(Recognizer<?, ?> recognizer,
                            Object offendingSymbol,
                            int line,
                            int charPositionInLine,
                            String msg,
                            RecognitionException e) {
        // Registra apenas o primeiro erro
        if (temErro) return;
        temErro = true;

        String mensagem;

        if (offendingSymbol == null) {
            // Erro léxico: extrai o caractere problemático da mensagem do ANTLR4
            String charOfensor = extrairCaractere(msg);
            mensagem = String.format("Linha %d: %s - simbolo nao identificado", line, charOfensor);
        } else {
            // Erro sintático: usa o texto do token inesperado
            org.antlr.v4.runtime.Token token = (org.antlr.v4.runtime.Token) offendingSymbol;
            String lexema = token.getText();
            if (lexema.equals("<EOF>")) {
                lexema = "EOF";
            }
            mensagem = String.format("Linha %d: erro sintatico proximo a %s", line, lexema);
        }

        erros.append(mensagem).append("\n");
        throw new ParseCancellationException(mensagem);
    }

    /**
     * Extrai o caractere problemático da mensagem do ANTLR4.
     * Formato esperado: "token recognition error at: 'X'"
     */
    private String extrairCaractere(String msg) {
        int primeiraAspa = msg.indexOf("'");
        int ultimaAspa   = msg.lastIndexOf("'");
        if (primeiraAspa >= 0 && ultimaAspa > primeiraAspa) {
            return msg.substring(primeiraAspa + 1, ultimaAspa);
        }
        return msg;
    }
}
