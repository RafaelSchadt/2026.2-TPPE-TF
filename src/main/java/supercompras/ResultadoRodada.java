package supercompras;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class ResultadoRodada {
    private static final int CASAS_DECIMAIS = 2;
    private static final RoundingMode MODO_ARREDONDAMENTO = RoundingMode.HALF_UP;

    private final String mercadoVencedor;
    private final String protocolo;
    private final BigDecimal totalLote;
    private final List<Pedido> pedidos;

    ResultadoRodada(String mercadoVencedor, String protocolo, BigDecimal totalLote, List<Pedido> pedidos) {
        this.mercadoVencedor = mercadoVencedor;
        this.protocolo = protocolo;
        this.totalLote = Objects.requireNonNull(totalLote, "totalLote")
                .setScale(CASAS_DECIMAIS, MODO_ARREDONDAMENTO);
        this.pedidos = List.copyOf(Objects.requireNonNull(pedidos, "pedidos").stream()
                .sorted(Comparator.comparing(Pedido::getCompradorId))
                .toList());
    }

    public String getMercadoVencedor() { return mercadoVencedor; }
    public String getProtocolo() { return protocolo; }
    public BigDecimal getTotalLote() { return totalLote; }
    public List<Pedido> getPedidos() { return pedidos; }
}
