package supercompras;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
        // a ordem por comprador (RN-09) vem do TreeMap de pendentes, a mesma em que foram salvos (RN-10)
        this.pedidos = List.copyOf(Objects.requireNonNull(pedidos, "pedidos"));
    }

    public String getMercadoVencedor() { return mercadoVencedor; }
    public String getProtocolo() { return protocolo; }
    public BigDecimal getTotalLote() { return totalLote; }
    public List<Pedido> getPedidos() { return pedidos; }
}
