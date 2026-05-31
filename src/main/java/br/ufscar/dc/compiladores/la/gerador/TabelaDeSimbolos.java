package br.ufscar.dc.compiladores.la.gerador;

import java.util.HashMap;
import java.util.Map;

/**
 * Tabela de símbolos simples utilizada pelo gerador de código para rastrear
 * o tipo de cada variável declarada. Necessária para determinar o formato
 * correto de printf/scanf (%d, %f, %s) em tempo de geração.
 *
 * Suporta escopos aninhados (global + local por função/procedimento).
 */
public class TabelaDeSimbolos {

    /**
     * Representa os tipos possíveis de variáveis na linguagem LA,
     * mapeados aos tipos equivalentes em C.
     */
    public enum TipoLA {
        INTEIRO,   // int
        REAL,      // float
        LITERAL,   // char[80]
        LOGICO,    // int (0 ou 1)
        PONTEIRO,  // tipo* (ponteiro para outro tipo)
        REGISTRO,  // struct
        TIPO_USUARIO, // typedef definido pelo usuário
        INVALIDO
    }

    /** Escopo global: constantes, tipos e variáveis declaradas fora do algoritmo */
    private final Map<String, TipoLA> escopoGlobal = new HashMap<>();

    /** Escopo local: variáveis declaradas dentro do algoritmo ou sub-rotina atual */
    private final Map<String, TipoLA> escopoLocal = new HashMap<>();

    /**
     * Campos de structs/registros: mapeia "nomeVar.nomeCampo" → tipo do campo.
     * Permite inferir o tipo de expressões como reg.nome, reg.idade.
     * Funciona para structs anônimas e para typedefs (armazena os campos do typedef
     * com a chave "nomeTipo.campo" e depois replica para "nomeVar.campo").
     */
    private final Map<String, TipoLA> camposStruct = new HashMap<>();

    /**
     * Adiciona uma variável no escopo global (constantes, tipos).
     *
     * @param nome   nome do símbolo
     * @param tipo   tipo LA do símbolo
     */
    public void adicionarGlobal(String nome, TipoLA tipo) {
        escopoGlobal.put(nome, tipo);
    }

    /**
     * Adiciona uma variável no escopo local (corpo do algoritmo ou sub-rotina).
     *
     * @param nome   nome do símbolo
     * @param tipo   tipo LA do símbolo
     */
    public void adicionarLocal(String nome, TipoLA tipo) {
        escopoLocal.put(nome, tipo);
    }

    /**
     * Busca o tipo de um símbolo, procurando primeiro no escopo local
     * e depois no escopo global. Suporta caminhos com ponto ("reg.nome").
     *
     * @param nome nome do símbolo (simples ou com ponto)
     * @return tipo LA do símbolo, ou INVALIDO se não encontrado
     */
    public TipoLA getTipo(String nome) {
        // Verifica primeiro o caminho completo (ex: "reg.nome")
        if (camposStruct.containsKey(nome)) {
            return camposStruct.get(nome);
        }
        if (escopoLocal.containsKey(nome)) {
            return escopoLocal.get(nome);
        }
        if (escopoGlobal.containsKey(nome)) {
            return escopoGlobal.get(nome);
        }
        return TipoLA.INVALIDO;
    }

    /**
     * Registra os campos de uma struct/registro para permitir inferência de tipo
     * em expressões como "reg.nome" ou "reg.idade".
     *
     * @param nomeVar  nome da variável do tipo struct (ex: "reg") ou do typedef (ex: "treg")
     * @param campo    nome do campo (ex: "nome")
     * @param tipo     tipo do campo
     */
    public void adicionarCampoStruct(String nomeVar, String campo, TipoLA tipo) {
        camposStruct.put(nomeVar + "." + campo, tipo);
    }

    /**
     * Copia os campos registrados de um typedef para uma variável concreta.
     * Usado quando "declare reg: treg" precisa herdar os campos de "treg".
     *
     * @param nomeTipo nome do typedef (ex: "treg")
     * @param nomeVar  nome da variável concreta (ex: "reg")
     */
    public void copiarCamposStruct(String nomeTipo, String nomeVar) {
        String prefixo = nomeTipo + ".";
        // Copia para lista antes de iterar para evitar ConcurrentModificationException
        Map<String, TipoLA> copia = new HashMap<>(camposStruct);
        for (Map.Entry<String, TipoLA> entry : copia.entrySet()) {
            if (entry.getKey().startsWith(prefixo)) {
                String campo = entry.getKey().substring(prefixo.length());
                camposStruct.put(nomeVar + "." + campo, entry.getValue());
            }
        }
    }

    /**
     * Limpa o escopo local ao entrar em uma nova sub-rotina (função ou procedimento).
     */
    public void limparEscopoLocal() {
        escopoLocal.clear();
    }

    /**
     * Converte uma string de tipo LA para o enum TipoLA correspondente.
     *
     * @param tipoStr string do tipo ("inteiro", "real", "literal", "logico")
     * @return TipoLA correspondente, ou INVALIDO se não reconhecido
     */
    public static TipoLA converterTipo(String tipoStr) {
        switch (tipoStr) {
            case "inteiro": return TipoLA.INTEIRO;
            case "real":    return TipoLA.REAL;
            case "literal": return TipoLA.LITERAL;
            case "logico":  return TipoLA.LOGICO;
            default:        return TipoLA.TIPO_USUARIO;
        }
    }
}
