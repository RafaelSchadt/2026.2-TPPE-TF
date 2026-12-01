package supercompras;

import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Lista de compras validada de um comprador (RN-02). */
final class ListaCompras {

    private static final Pattern PADRAO_SKU = Pattern.compile("[A-Z]{3}-[0-9]{4}");

    private final Map<String, Integer> itens;

    private ListaCompras(Map<String, Integer> itens) {
        this.itens = itens;
    }

    static ListaCompras de(Map<String, Integer> itens) {
        return de(itens, null);
    }

    static ListaCompras de(Map<String, Integer> itens, Consumer<LogSeguro.MotivoRejeicao> aoRejeitar) {
        if (itens == null) {
            if (aoRejeitar != null) {
                aoRejeitar.accept(LogSeguro.MotivoRejeicao.LISTA_NULA);
            }
            throw new EntradaInvalidaException("Lista de compras invalida");
        }
        if (itens.size() < 1 || itens.size() > 20) {
            if (aoRejeitar != null) {
                aoRejeitar.accept(LogSeguro.MotivoRejeicao.LISTA_FORA_DO_TAMANHO);
            }
            throw new EntradaInvalidaException("Lista de compras fora do tamanho permitido");
        }
        for (String sku : itens.keySet()) {
            if (sku == null || !PADRAO_SKU.matcher(sku).matches()) {
                if (aoRejeitar != null) {
                    aoRejeitar.accept(LogSeguro.MotivoRejeicao.SKU_INVALIDO);
                }
                throw new EntradaInvalidaException("SKU invalido na lista de compras");
            }
            Integer quantidade = itens.get(sku);
            if (quantidade == null || quantidade < 1 || quantidade > 999) {
                if (aoRejeitar != null) {
                    aoRejeitar.accept(LogSeguro.MotivoRejeicao.QUANTIDADE_INVALIDA);
                }
                throw new EntradaInvalidaException("Quantidade invalida na lista de compras");
            }
        }
        return new ListaCompras(itens);
    }

    Map<String, Integer> itens() {
        return itens;
    }
}
