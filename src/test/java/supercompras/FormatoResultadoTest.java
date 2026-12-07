package supercompras;

import org.junit.Test;
import java.math.BigDecimal;
import java.util.*;

import static org.junit.Assert.*;

public class FormatoResultadoTest {

    @Test
    public void deveExporTodosOsValoresMonetariosComEscalaExatamenteDois() {
        // Arrange: preços e frete com 0, 1 e 3 casas decimais para forçar normalização (escala 2)
        Mercado mercado = new MercadoComPrecosVariados(
                "SuperBom",
                "PROT-77",
                Map.of("ARR-0001", new BigDecimal("10"), "LEI-0001", new BigDecimal("2.5")),
                new BigDecimal("4.125") // HALF_EVEN -> 4.12
        );
        SistemaCompras sistema = new SistemaCompras(List.of(mercado), new RepositorioEmMemoriaStub());
        sistema.receberLista("ana", Map.of("ARR-0001", 1, "LEI-0001", 2));

        // Act
        ResultadoRodada resultado = sistema.fecharRodada();

        // Assert: RN-09 exige scale() == 2 em absolutamente todo BigDecimal exposto
        assertEquals("totalLote deve ter escala 2", 2, resultado.getTotalLote().scale());
        assertEquals(1, resultado.getPedidos().size());

        Pedido pedido = resultado.getPedidos().get(0);
        assertEquals("subtotal deve ter escala 2", 2, pedido.getSubtotal().scale());
        assertEquals("frete deve ter escala 2", 2, pedido.getFrete().scale());
        assertEquals("total deve ter escala 2", 2, pedido.getTotal().scale());

        for (Map.Entry<String, BigDecimal> entrada : pedido.getValoresPorSku().entrySet()) {
            assertEquals(
                    "Valor do SKU " + entrada.getKey() + " deve ter escala 2",
                    2,
                    entrada.getValue().scale()
            );
        }
    }

    @Test
    public void deveFormatarIdDoPedidoECalcularSubtotalTotalETotalLoteCorretamente() {
        Mercado mercado = new MercadoComPrecosVariados(
                "MercadoCentral",
                "PROT-901",
                Map.of("CAF-0001", new BigDecimal("15.00"), "ACU-0002", new BigDecimal("5.00")),
                new BigDecimal("6.00")
        );
        SistemaCompras sistema = new SistemaCompras(List.of(mercado), new RepositorioEmMemoriaStub());
        sistema.receberLista("bia", Map.of("CAF-0001", 2, "ACU-0002", 1));

        ResultadoRodada resultado = sistema.fecharRodada();
        Pedido pedido = resultado.getPedidos().get(0);

        // RN-09: Pedido.getId() == protocolo + "-" + compradorId
        assertEquals("PROT-901-bia", pedido.getId());
        assertEquals("bia", pedido.getCompradorId());
        assertEquals(Map.of("CAF-0001", 2, "ACU-0002", 1), pedido.getItens());

        // RN-09: subtotal == soma(valoresPorSku) e total == subtotal + frete
        BigDecimal somaValores = pedido.getValoresPorSku().values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(somaValores, pedido.getSubtotal());
        assertEquals(pedido.getSubtotal().add(pedido.getFrete()), pedido.getTotal());
        assertEquals(new BigDecimal("41.00"), resultado.getTotalLote());
    }

    @Test
    public void deveMontarIdSemAlterarCompradorNemProtocoloComHifenEPonto() {
        // '-' e '.' são válidos no compradorId (RN-01) e o protocolo vem do mercado
        Mercado mercado = new MercadoComPrecosVariados(
                "MercadoCentral",
                "PROT-9-X",
                Map.of("CAF-0001", new BigDecimal("15.00")),
                new BigDecimal("6.00")
        );
        SistemaCompras sistema = new SistemaCompras(List.of(mercado), new RepositorioEmMemoriaStub());
        sistema.receberLista("ana", Map.of("CAF-0001", 1));
        sistema.receberLista("ana.b-c", Map.of("CAF-0001", 1));

        ResultadoRodada resultado = sistema.fecharRodada();

        List<String> ids = resultado.getPedidos().stream().map(Pedido::getId).toList();
        assertEquals(List.of("PROT-9-X-ana", "PROT-9-X-ana.b-c"), ids);
    }

    @Test
    public void deveOrdenarPedidosPorCompradorIdEmOrdemCrescente() {
        Mercado mercado = new MercadoComPrecosVariados(
                "SuperBom",
                "PROT-55",
                Map.of("ARR-0001", new BigDecimal("10.00")),
                new BigDecimal("3.00")
        );
        SistemaCompras sistema = new SistemaCompras(List.of(mercado), new RepositorioEmMemoriaStub());

        // Inseridos propositalmente fora de ordem (testando ordem ASCII crescente)
        sistema.receberLista("carlos", Map.of("ARR-0001", 1));
        sistema.receberLista("ana", Map.of("ARR-0001", 1));
        sistema.receberLista("01_ze", Map.of("ARR-0001", 1));
        sistema.receberLista("bruno", Map.of("ARR-0001", 1));

        ResultadoRodada resultado = sistema.fecharRodada();
        List<String> ordemObtida = resultado.getPedidos().stream()
                .map(Pedido::getCompradorId)
                .toList();

        assertEquals(List.of("01_ze", "ana", "bruno", "carlos"), ordemObtida);
    }

    // --- Dublês internos (substitua pelos dublês compartilhados da Etapa 1.1 se já estiverem na branch) ---

    private static class MercadoComPrecosVariados implements Mercado {
        private final String nome;
        private final String protocolo;
        private final Map<String, BigDecimal> precos;
        private final BigDecimal frete;

        MercadoComPrecosVariados(String nome, String protocolo, Map<String, BigDecimal> precos, BigDecimal frete) {
            this.nome = nome;
            this.protocolo = protocolo;
            this.precos = precos;
            this.frete = frete;
        }

        @Override public String nome() { return nome; }
        @Override public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> lote) { return precos; }
        @Override public BigDecimal frete(Map<String, Integer> lote) { return frete; }
        @Override public String comprar(Map<String, Integer> lote, Map<String, BigDecimal> precosUnitarios) { return protocolo; }
    }

    private static class RepositorioEmMemoriaStub implements PedidoRepositorio {
        private final List<Pedido> salvos = new ArrayList<>();
        @Override public void salvar(Pedido pedido) { salvos.add(pedido); }
        @Override public List<Pedido> buscarPorComprador(String compradorId) { return List.copyOf(salvos); }
    }
}
