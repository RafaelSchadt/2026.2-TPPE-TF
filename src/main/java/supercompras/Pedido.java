package supercompras;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class Pedido {
    private static final int CASAS_DECIMAIS = 2;
    private static final RoundingMode MODO_ARREDONDAMENTO = RoundingMode.HALF_UP;

    private final String id;
    private final String compradorId;
    private final String mercado;
    private final String protocolo;
    private final Map<String, Integer> itens;
    private final Map<String, BigDecimal> valoresPorSku;
    private final BigDecimal subtotal;
    private final BigDecimal frete;
    private final BigDecimal total;

    Pedido(String protocolo,
           String compradorId,
           String mercado,
           Map<String, Integer> itens,
           Map<String, BigDecimal> valoresPorSku,
           BigDecimal subtotal,
           BigDecimal frete) {
        this.protocolo = protocolo;
        this.compradorId = compradorId;
        this.mercado = mercado;
        this.id = protocolo + "-" + compradorId;
        this.itens = itens == null ? Map.of() : Map.copyOf(itens);
        this.valoresPorSku = copiarValores(valoresPorSku);
        this.subtotal = arredondar(subtotal);
        this.frete = arredondar(frete);
        this.total = this.subtotal.add(this.frete);
    }

    private static Map<String, BigDecimal> copiarValores(Map<String, BigDecimal> valoresPorSku) {
        if (valoresPorSku == null) {
            return Map.of();
        }
        Map<String, BigDecimal> copia = new HashMap<>();
        for (Map.Entry<String, BigDecimal> entrada : valoresPorSku.entrySet()) {
            copia.put(entrada.getKey(), arredondar(entrada.getValue()));
        }
        return Map.copyOf(copia);
    }

    private static BigDecimal arredondar(BigDecimal valor) {
        return Objects.requireNonNull(valor, "valor").setScale(CASAS_DECIMAIS, MODO_ARREDONDAMENTO);
    }

    public String getId() { return id; }
    public String getCompradorId() { return compradorId; }
    public String getMercado() { return mercado; }
    public String getProtocolo() { return protocolo; }
    public Map<String, Integer> getItens() { return itens; }
    public Map<String, BigDecimal> getValoresPorSku() { return valoresPorSku; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getFrete() { return frete; }
    public BigDecimal getTotal() { return total; }
}
