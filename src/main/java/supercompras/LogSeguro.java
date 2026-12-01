package supercompras;

import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * logging seguro (rn-02, rn-04 e rn-11) sobre java.util.logging
 *
 * duas defesas:
 *  1. entrada do usuário nunca vira texto do log. pois a API só aceita motivos fixos (enum),
 *     então é impossível, por tipo, passar um compradorId ou SKU bruto
 *  2. valores de sistemas externos (nome de mercado) passam por {@link #valorExterno},
 *     que remove quebras de linha/caracteres de controle e limita o tamanho
 *     (para evitar log injection)
 *
 * não configura nível nem handlers. usa o logger "supercompras", que propaga para o
 * logger raiz (nele que a suíte anexa o handler)
 */
final class LogSeguro {

    private static final Logger LOGGER = Logger.getLogger("supercompras");

    static final int TAMANHO_MAXIMO_VALOR_EXTERNO = 40;
    private static final char SUBSTITUTO = '_';

    private LogSeguro() {
    }

    /** motivos fixos de rejeição de entrada (rn-01/rn-02). nenhum carrega dado do usuário */
    enum MotivoRejeicao {
        COMPRADOR_INVALIDO("identificador de comprador fora do formato"),
        LISTA_NULA("lista nula"),
        LISTA_FORA_DO_TAMANHO("lista com quantidade de itens fora do limite"),
        SKU_INVALIDO("SKU fora do formato"),
        QUANTIDADE_INVALIDA("quantidade fora do limite"),
        LISTA_REPETIDA("comprador já enviou lista nesta rodada");

        private final String descricao;

        MotivoRejeicao(String descricao) {
            this.descricao = descricao;
        }

        String descricao() {
            return descricao;
        }
    }

    /** motivos fixos de desqualificação de mercado (rn-04) */
    enum MotivoDesqualificacao {
        NOME_INVALIDO("nome nulo ou em branco"),
        INDISPONIVEL("mercado indisponível"),
        ERRO_DE_EXECUCAO("exceção em tempo de execução no mercado"),
        PRECOS_INVALIDOS("preços nulos, ausentes ou abaixo do mínimo"),
        FRETE_INVALIDO("frete nulo ou negativo");

        private final String descricao;

        MotivoDesqualificacao(String descricao) {
            this.descricao = descricao;
        }

        String descricao() {
            return descricao;
        }
    }

    static void rejeicaoDeEntrada(MotivoRejeicao motivo) {
        Objects.requireNonNull(motivo, "motivo");
        // log(Level, String) sem parâmetros: não passa por MessageFormat
        // sem Throwable: o stack trace seria impresso em várias linhas
        LOGGER.log(Level.WARNING, "Entrada rejeitada: " + motivo.descricao());
    }

    static void mercadoDesqualificado(String nomeDoMercado, MotivoDesqualificacao motivo) {
        Objects.requireNonNull(motivo, "motivo");
        LOGGER.log(Level.WARNING, "Mercado desqualificado: nome=[" + valorExterno(nomeDoMercado)
                + "] motivo=" + motivo.descricao());
    }

    /** torna um valor vindo de fora seguro para uma única linha de log */
    static String valorExterno(String valor) {
        if (valor == null) {
            return "<nulo>";
        }
        if (valor.isBlank()) {
            return "<em branco>";
        }
        StringBuilder saida = new StringBuilder();
        int[] pontos = valor.codePoints().toArray();
        int limite = Math.min(pontos.length, TAMANHO_MAXIMO_VALOR_EXTERNO);
        for (int i = 0; i < limite; i++) {
            if (deveSubstituir(pontos[i])) {
                saida.append(SUBSTITUTO);
            } else {
                saida.appendCodePoint(pontos[i]);
            }
        }
        if (pontos.length > limite) {
            saida.append("...");
        }
        return saida.toString();
    }

    // controle, formatação, separadores de linha/parágrafo e surrogates soltos
    private static boolean deveSubstituir(int pontoDeCodigo) {
        switch (Character.getType(pontoDeCodigo)) {
            case Character.CONTROL:
            case Character.FORMAT:
            case Character.LINE_SEPARATOR:
            case Character.PARAGRAPH_SEPARATOR:
            case Character.SURROGATE:
                return true;
            default:
                return false;
        }
    }
}