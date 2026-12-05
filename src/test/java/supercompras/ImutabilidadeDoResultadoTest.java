package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;

import org.junit.Test;

public class ImutabilidadeDoResultadoTest {

    private static ResultadoRodada rodadaComDoisCompradores() {
        // Listas mutáveis de propósito: com Map.of, o getItens() já sairia imutável
        // sem o sistema fazer nada.
        return rodadaCom(new HashMap<>(Map.of("LEI-0001", 2, "ARR-0002", 1)));
    }

    private static ResultadoRodada rodadaCom(Map<String, Integer> listaDaAna) {
        Mercado mercado = MercadoFalso.precoUnico("Mercado", "10.00", "4.00");
        SistemaCompras sistema = new SistemaCompras(List.of(mercado), new RepositorioEmMemoria());
        sistema.receberLista("ana", listaDaAna);
        sistema.receberLista("bia", new HashMap<>(Map.of("LEI-0001", 3)));
        return sistema.fecharRodada();
    }

    @Test
    public void getPedidosRejeitaAlteracaoDireta() {
        List<Pedido> pedidos = rodadaComDoisCompradores().getPedidos();
        List<Pedido> antes = List.copyOf(pedidos);
        Pedido primeiro = pedidos.get(0);

        assertRejeita("add", () -> pedidos.add(primeiro));
        assertRejeita("add na posição", () -> pedidos.add(0, primeiro));
        assertRejeita("set", () -> pedidos.set(0, primeiro));
        assertRejeita("remove por índice", () -> pedidos.remove(0));
        assertRejeita("remove por objeto", () -> pedidos.remove(primeiro));
        assertRejeita("clear", pedidos::clear);
        assertEquals("getPedidos mudou mesmo lançando a exceção", antes, pedidos);
    }

    @Test
    public void getPedidosRejeitaAlteracaoIndireta() {
        List<Pedido> pedidos = rodadaComDoisCompradores().getPedidos();
        List<Pedido> antes = List.copyOf(pedidos);
        Pedido primeiro = pedidos.get(0);

        assertRejeita("iterator().remove", () -> {
            Iterator<Pedido> it = pedidos.iterator();
            it.next();
            it.remove();
        });
        assertRejeita("listIterator().set", () -> {
            ListIterator<Pedido> it = pedidos.listIterator();
            it.next();
            it.set(primeiro);
        });
        assertRejeita("subList().clear", () -> pedidos.subList(0, 1).clear());
        assertRejeita("removeIf", () -> pedidos.removeIf(p -> true));
        assertRejeita("replaceAll", () -> pedidos.replaceAll(p -> primeiro));
        // Reordenar também é alterar: a ordem por comprador é regra (RN-09).
        assertRejeita("sort", () -> pedidos.sort(Comparator.comparing(Pedido::getCompradorId).reversed()));
        assertEquals("getPedidos mudou mesmo lançando a exceção", antes, pedidos);
    }

    @Test
    public void getItensRejeitaAlteracaoDireta() {
        for (Pedido pedido : rodadaComDoisCompradores().getPedidos()) {
            assertMapaRejeitaAlteracaoDireta("getItens de " + pedido.getCompradorId(), pedido.getItens(), 1);
        }
    }

    @Test
    public void getItensRejeitaAlteracaoPelasVisoes() {
        for (Pedido pedido : rodadaComDoisCompradores().getPedidos()) {
            assertMapaRejeitaAlteracaoPelasVisoes("getItens de " + pedido.getCompradorId(), pedido.getItens(), 1);
        }
    }

    // Um unmodifiableMap por cima da lista do comprador passa em todos os outros testes,
    // mas quem guardou a lista ainda consegue mudar o pedido.
    @Test
    public void getItensNaoMudaQuandoCompradorAlteraSuaLista() {
        Map<String, Integer> listaDaAna = new HashMap<>(Map.of("LEI-0001", 2));
        Pedido daAna = rodadaCom(listaDaAna).getPedidos().get(0);

        listaDaAna.put("LEI-0001", 999);
        listaDaAna.put("EXT-9999", 1);

        assertEquals(Map.of("LEI-0001", 2), daAna.getItens());
    }

    @Test
    public void getValoresPorSkuRejeitaAlteracaoDireta() {
        BigDecimal valor = new BigDecimal("0.01");
        for (Pedido pedido : rodadaComDoisCompradores().getPedidos()) {
            assertMapaRejeitaAlteracaoDireta(
                    "getValoresPorSku de " + pedido.getCompradorId(), pedido.getValoresPorSku(), valor);
        }
    }

    @Test
    public void getValoresPorSkuRejeitaAlteracaoPelasVisoes() {
        BigDecimal valor = new BigDecimal("0.01");
        for (Pedido pedido : rodadaComDoisCompradores().getPedidos()) {
            assertMapaRejeitaAlteracaoPelasVisoes(
                    "getValoresPorSku de " + pedido.getCompradorId(), pedido.getValoresPorSku(), valor);
        }
    }

    private static <V> void assertMapaRejeitaAlteracaoDireta(String nome, Map<String, V> mapa, V valor) {
        assertFalse(nome + " veio vazio", mapa.isEmpty());
        Map<String, V> antes = new HashMap<>(mapa);
        String sku = mapa.keySet().iterator().next();

        assertRejeita(nome + ": put de SKU novo", () -> mapa.put("EXT-9999", valor));
        assertRejeita(nome + ": put sobrescrevendo", () -> mapa.put(sku, valor));
        assertRejeita(nome + ": putAll", () -> mapa.putAll(Map.of("EXT-9999", valor)));
        assertRejeita(nome + ": remove", () -> mapa.remove(sku));
        assertRejeita(nome + ": clear", mapa::clear);
        assertRejeita(nome + ": replaceAll", () -> mapa.replaceAll((k, v) -> valor));
        assertRejeita(nome + ": merge", () -> mapa.merge(sku, valor, (antigo, novo) -> novo));
        assertEquals(nome + " mudou mesmo lançando a exceção", antes, mapa);
    }

    private static <V> void assertMapaRejeitaAlteracaoPelasVisoes(String nome, Map<String, V> mapa, V valor) {
        assertFalse(nome + " veio vazio", mapa.isEmpty());
        Map<String, V> antes = new HashMap<>(mapa);
        // Chave que existe: no Map.copyOf, keySet().remove de chave ausente devolve false sem lançar.
        String sku = mapa.keySet().iterator().next();

        assertRejeita(nome + ": keySet().remove", () -> mapa.keySet().remove(sku));
        assertRejeita(nome + ": values().clear", () -> mapa.values().clear());
        assertRejeita(nome + ": entrySet().iterator().remove", () -> {
            Iterator<Map.Entry<String, V>> it = mapa.entrySet().iterator();
            it.next();
            it.remove();
        });
        // Um embrulho que protege o entrySet mas devolve as entries internas só é pego aqui.
        assertRejeita(nome + ": entry.setValue", () -> mapa.entrySet().iterator().next().setValue(valor));
        assertEquals(nome + " mudou mesmo lançando a exceção", antes, mapa);
    }

    private static void assertRejeita(String operacao, Runnable alteracao) {
        assertThrows(operacao + " deveria lançar UnsupportedOperationException",
                UnsupportedOperationException.class, alteracao::run);
    }
}
