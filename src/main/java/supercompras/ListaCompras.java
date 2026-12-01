package supercompras;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Lista de compras validada e imutável de um comprador (RN-02).
 * Atua como barricada de fronteira com cópia defensiva em passagem única.
 */
final class ListaCompras {

    private static final int MIN_ITENS = 1;
    private static final int MAX_ITENS = 20;
    private static final int MIN_QUANTIDADE = 1;
    private static final int MAX_QUANTIDADE = 999;
    private static final int TAMANHO_SKU = 8;
    private static final Pattern PADRAO_SKU = Pattern.compile("[A-Z]{3}-[0-9]{4}");

    private static final String MSG_LISTA_NULA = "Lista de compras invalida";
    private static final String MSG_TAMANHO_INVALIDO = "Lista de compras fora do tamanho permitido";
    private static final String MSG_SKU_INVALIDO = "SKU invalido na lista de compras";
    private static final String MSG_QUANTIDADE_INVALIDA = "Quantidade invalida na lista de compras";

    private final Map<String, Integer> itens;

    private ListaCompras(Map<String, Integer> itens) {
        assert itens != null && itens.size() >= MIN_ITENS && itens.size() <= MAX_ITENS
                : "Invariante violada: lista de compras ja deveria estar validada";
        this.itens = itens;
    }

    static ListaCompras de(Map<String, Integer> itens) {
        return de(itens, null);
    }

    static ListaCompras de(Map<String, Integer> itens, Consumer<LogSeguro.MotivoRejeicao> aoRejeitar) {
        if (itens == null) {
            throw rejeitar(aoRejeitar, LogSeguro.MotivoRejeicao.LISTA_NULA, MSG_LISTA_NULA);
        }
        Set<Map.Entry<String, Integer>> entradas = itens.entrySet();
        if (entradas == null) {
            throw rejeitar(aoRejeitar, LogSeguro.MotivoRejeicao.LISTA_NULA, MSG_LISTA_NULA);
        }
        Map<String, Integer> copia = copiarEValidarEntradas(entradas, aoRejeitar);
        return new ListaCompras(Collections.unmodifiableMap(copia));
    }

    private static Map<String, Integer> copiarEValidarEntradas(
            Set<Map.Entry<String, Integer>> entradas,
            Consumer<LogSeguro.MotivoRejeicao> aoRejeitar) {
        Map<String, Integer> copia = new LinkedHashMap<>();
        int entradasLidas = 0;
        for (Map.Entry<String, Integer> entrada : entradas) {
            entradasLidas++;
            if (entradasLidas > MAX_ITENS) {
                throw rejeitar(aoRejeitar, LogSeguro.MotivoRejeicao.LISTA_FORA_DO_TAMANHO, MSG_TAMANHO_INVALIDO);
            }
            if (entrada == null) {
                throw rejeitar(aoRejeitar, LogSeguro.MotivoRejeicao.SKU_INVALIDO, MSG_SKU_INVALIDO);
            }
            String sku = entrada.getKey();
            Integer quantidade = entrada.getValue();
            validarSku(sku, aoRejeitar);
            validarQuantidade(quantidade, aoRejeitar);
            copia.put(sku, quantidade);
        }
        if (copia.size() < MIN_ITENS) {
            throw rejeitar(aoRejeitar, LogSeguro.MotivoRejeicao.LISTA_FORA_DO_TAMANHO, MSG_TAMANHO_INVALIDO);
        }
        return copia;
    }

    private static void validarSku(String sku, Consumer<LogSeguro.MotivoRejeicao> aoRejeitar) {
        if (sku == null || sku.length() != TAMANHO_SKU || !PADRAO_SKU.matcher(sku).matches()) {
            throw rejeitar(aoRejeitar, LogSeguro.MotivoRejeicao.SKU_INVALIDO, MSG_SKU_INVALIDO);
        }
    }

    private static void validarQuantidade(Integer quantidade, Consumer<LogSeguro.MotivoRejeicao> aoRejeitar) {
        if (quantidade == null || quantidade < MIN_QUANTIDADE || quantidade > MAX_QUANTIDADE) {
            throw rejeitar(aoRejeitar, LogSeguro.MotivoRejeicao.QUANTIDADE_INVALIDA, MSG_QUANTIDADE_INVALIDA);
        }
    }

    private static EntradaInvalidaException rejeitar(
            Consumer<LogSeguro.MotivoRejeicao> aoRejeitar,
            LogSeguro.MotivoRejeicao motivo,
            String mensagem) {
        if (aoRejeitar != null) {
            aoRejeitar.accept(motivo);
        }
        return new EntradaInvalidaException(mensagem);
    }

    Map<String, Integer> itens() {
        return itens;
    }
}
