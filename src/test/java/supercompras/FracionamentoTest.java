package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class FracionamentoTest {

    private static Pedido pedidoDe(ResultadoRodada resultado, String compradorId) {
        for (Pedido pedido : resultado.getPedidos()) {
            if (pedido.getCompradorId().equals(compradorId)) {
                return pedido;
            }
        }
        fail("sem pedido de " + compradorId);
        return null;
    }

    private static ResultadoRodada fecharCom(Mercado mercado, Map<String, Map<String, Integer>> listas) {
        SistemaCompras sistema = new SistemaCompras(List.of(mercado), new RepositorioEmMemoria());
        for (Map.Entry<String, Map<String, Integer>> lista : listas.entrySet()) {
            sistema.receberLista(lista.getKey(), lista.getValue());
        }
        return sistema.fecharRodada();
    }

    private static BigDecimal linhaDoLote(BigDecimal preco, int quantidadeNoLote) {
        return preco.multiply(BigDecimal.valueOf(quantidadeNoLote)).setScale(2, RoundingMode.HALF_EVEN);
    }

    private static void assertSomaDosTotaisIgualAoTotalLote(ResultadoRodada resultado) {
        BigDecimal soma = BigDecimal.ZERO;
        for (Pedido pedido : resultado.getPedidos()) {
            soma = soma.add(pedido.getTotal());
        }
        assertEquals(resultado.getTotalLote(), soma);
    }

    private static void assertSomaDoSkuIgualALinha(ResultadoRodada resultado, String sku, BigDecimal linha) {
        BigDecimal soma = BigDecimal.ZERO;
        for (Pedido pedido : resultado.getPedidos()) {
            BigDecimal valor = pedido.getValoresPorSku().get(sku);
            if (valor != null) {
                soma = soma.add(valor);
            }
        }
        assertEquals("soma do " + sku, linha, soma);
    }

    @Test
    public void reparteLinhaDoSkuPelaQuantidadeComoNoExemploDoApendice() {
        // 1.4286 x 7 = 10.0002, a linha de 10.00 do apêndice
        MercadoFalso mercado = MercadoFalso.precoUnico("Mercado", "1.4286", "0.00");

        ResultadoRodada resultado = fecharCom(mercado, Map.of(
                "ana", Map.of("LEI-0001", 1),
                "bia", Map.of("LEI-0001", 2),
                "caio", Map.of("LEI-0001", 4)));

        assertEquals(new BigDecimal("1.43"), pedidoDe(resultado, "ana").getValoresPorSku().get("LEI-0001"));
        assertEquals(new BigDecimal("2.86"), pedidoDe(resultado, "bia").getValoresPorSku().get("LEI-0001"));
        assertEquals(new BigDecimal("5.71"), pedidoDe(resultado, "caio").getValoresPorSku().get("LEI-0001"));
        assertEquals(new BigDecimal("1.43"), pedidoDe(resultado, "ana").getSubtotal());
        assertEquals(new BigDecimal("2.86"), pedidoDe(resultado, "bia").getSubtotal());
        assertEquals(new BigDecimal("5.71"), pedidoDe(resultado, "caio").getSubtotal());
    }

    @Test
    public void centavoDoEmpateDeRestoVaiParaMenorCompradorMesmoChegandoPorUltimo() {
        // 0.0333 x 3 = 0.0999, linha de 0.10: dividindo em 3, sobra 1 centavo
        MercadoFalso mercado = MercadoFalso.precoUnico("Mercado", "0.0333", "0.00");
        SistemaCompras sistema = new SistemaCompras(List.of(mercado), new RepositorioEmMemoria());
        sistema.receberLista("caio", Map.of("LEI-0001", 1));
        sistema.receberLista("bia", Map.of("LEI-0001", 1));
        sistema.receberLista("ana", Map.of("LEI-0001", 1));

        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(new BigDecimal("0.04"), pedidoDe(resultado, "ana").getValoresPorSku().get("LEI-0001"));
        assertEquals(new BigDecimal("0.03"), pedidoDe(resultado, "bia").getValoresPorSku().get("LEI-0001"));
        assertEquals(new BigDecimal("0.03"), pedidoDe(resultado, "caio").getValoresPorSku().get("LEI-0001"));
    }

    @Test
    public void reparteFreteProporcionalAoSubtotal() {
        // 4.00 na proporção 20:40 dá 1.333 e 2.666; o centavo que sobra vai para bia
        MercadoFalso mercado = MercadoFalso.precoUnico("Mercado", "10.00", "4.00");

        ResultadoRodada resultado = fecharCom(mercado, Map.of(
                "ana", Map.of("LEI-0001", 2),
                "bia", Map.of("LEI-0001", 3, "ARR-0002", 1)));

        Pedido ana = pedidoDe(resultado, "ana");
        Pedido bia = pedidoDe(resultado, "bia");
        assertEquals(new BigDecimal("20.00"), ana.getSubtotal());
        assertEquals(new BigDecimal("1.33"), ana.getFrete());
        assertEquals(new BigDecimal("21.33"), ana.getTotal());
        assertEquals(new BigDecimal("40.00"), bia.getSubtotal());
        assertEquals(new BigDecimal("2.67"), bia.getFrete());
        assertEquals(new BigDecimal("42.67"), bia.getTotal());
    }

    @Test
    public void centavoDoEmpateDeRestoNoFreteVaiParaMenorComprador() {
        MercadoFalso mercado = MercadoFalso.precoUnico("Mercado", "5.00", "0.01");
        SistemaCompras sistema = new SistemaCompras(List.of(mercado), new RepositorioEmMemoria());
        sistema.receberLista("bia", Map.of("LEI-0001", 1));
        sistema.receberLista("ana", Map.of("LEI-0001", 1));

        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(new BigDecimal("0.01"), pedidoDe(resultado, "ana").getFrete());
        assertEquals(new BigDecimal("0.00"), pedidoDe(resultado, "bia").getFrete());
    }

    @Test
    public void naoCriaNemPerdeCentavosComVariosSkusEArredondamentoHalfEven() {
        BigDecimal arroz = new BigDecimal("1.005");
        BigDecimal feijao = new BigDecimal("0.333");
        BigDecimal leite = new BigDecimal("2.675");
        MercadoFalso mercado = MercadoFalso.comPrecos("Mercado",
                Map.of("ARR-0001", arroz, "FEI-0002", feijao, "LEI-0003", leite), "1.00");

        ResultadoRodada resultado = fecharCom(mercado, Map.of(
                "ana", Map.of("ARR-0001", 1, "FEI-0002", 2),
                "bia", Map.of("ARR-0001", 2, "LEI-0003", 1),
                "caio", Map.of("FEI-0002", 1, "LEI-0003", 3)));

        assertSomaDoSkuIgualALinha(resultado, "ARR-0001", linhaDoLote(arroz, 3));
        assertSomaDoSkuIgualALinha(resultado, "FEI-0002", linhaDoLote(feijao, 3));
        assertSomaDoSkuIgualALinha(resultado, "LEI-0003", linhaDoLote(leite, 4));
        assertSomaDosTotaisIgualAoTotalLote(resultado);
    }

    @Test
    public void naoPerdeCentavosComPrecoAltoEQuantidadeMaxima() {
        // centavos da linha x 999 passa do limite de long
        BigDecimal preco = new BigDecimal("99999999999.995");
        MercadoFalso mercado = MercadoFalso.precoUnico("Mercado", preco.toPlainString(), "0.07");

        ResultadoRodada resultado = fecharCom(mercado, Map.of(
                "ana", Map.of("LEI-0001", 999),
                "bia", Map.of("LEI-0001", 998),
                "caio", Map.of("LEI-0001", 1)));

        assertSomaDoSkuIgualALinha(resultado, "LEI-0001", linhaDoLote(preco, 1998));
        assertSomaDosTotaisIgualAoTotalLote(resultado);
    }
}
