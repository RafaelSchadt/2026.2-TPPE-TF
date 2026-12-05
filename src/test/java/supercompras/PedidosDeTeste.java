package supercompras;

import java.math.BigDecimal;
import java.util.Map;

// Único lugar dos testes que cria Pedido.
final class PedidosDeTeste {

    private PedidosDeTeste() {
    }

    static Pedido pedidoDe(String compradorId) {
        return pedidoDe(compradorId, "Mercado Teste");
    }

    static Pedido pedidoDe(String compradorId, String mercado) {
        return new Pedido(
                "PROTO-1",
                compradorId,
                mercado,
                Map.of(),
                Map.of(),
                new BigDecimal("10.00"),
                new BigDecimal("1.00"));
    }

    static Pedido pedidoCom(String compradorId, Map<String, Integer> itens, Map<String, BigDecimal> valoresPorSku) {
        return pedidoCom(
                compradorId,
                "PROTO-1",
                "Mercado Teste",
                itens,
                valoresPorSku,
                new BigDecimal("10.00"),
                new BigDecimal("1.00"));
    }

    static Pedido pedidoCom(
            String compradorId,
            String protocolo,
            String mercado,
            Map<String, Integer> itens,
            Map<String, BigDecimal> valoresPorSku,
            BigDecimal subtotal,
            BigDecimal frete) {
        return new Pedido(protocolo, compradorId, mercado, itens, valoresPorSku, subtotal, frete);
    }

    // Só os mapas precisam de cópia nova; String e BigDecimal não mudam.
    static Pedido copiaDe(Pedido original) {
        return new Pedido(
                original.getProtocolo(),
                original.getCompradorId(),
                original.getMercado(),
                original.getItens(),
                original.getValoresPorSku(),
                original.getSubtotal(),
                original.getFrete());
    }
}
