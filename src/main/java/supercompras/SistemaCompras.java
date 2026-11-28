package supercompras;
import java.math.RoundingMode;
import java.math.BigDecimal;
import java.util.*;

/**
 * Compras coletivas de supermercado.
 * (código legado: funciona "na maioria dos casos")
 */
public class SistemaCompras {
    private final List<Mercado> mercados;
    private final PedidoRepositorio repo;
    private final Map<String, Map<String, Integer>> listas = new LinkedHashMap<>();

    public SistemaCompras(List<Mercado> mercados, PedidoRepositorio repo) {
        this.mercados = mercados;
        this.repo = repo;
    }

    // recebe a lista de um comprador
    public void receberLista(String compradorId, Map<String, Integer> itens) {
        System.out.println("Recebendo lista de " + compradorId + " com itens " + itens);
        if (itens == null) {
            return;
        }
        listas.put(compradorId, itens);
    }

    // fecha a rodada: cota, compra e divide
    public ResultadoRodada fecharRodada() {
        Map<String, Integer> lote = consolidarLote();
        CotacaoSelecionada cotacao = cotarMelhorMercado(lote);
        Mercado vencedor = cotacao.mercado();
        Map<String, BigDecimal> melhorPrecos = cotacao.precos();
        String protocolo = efetuarCompra(vencedor, lote, melhorPrecos);
        String mercadoVencedor = vencedor.nome();
        BigDecimal freteLote = obterFrete(vencedor, lote);
        ResultadoRodada resultado = gerarESalvarPedidos(mercadoVencedor, protocolo, melhorPrecos, freteLote);
        listas.clear();
        return resultado;
    }

    private Map<String, Integer> consolidarLote() {
        Map<String, Integer> lote = new TreeMap<>();
        for (Map<String, Integer> lista : listas.values()) {
            for (Map.Entry<String, Integer> item : lista.entrySet()) {
                lote.merge(item.getKey(), item.getValue(), Integer::sum);
            }
        }
        return lote;
    }

    private CotacaoSelecionada cotarMelhorMercado(Map<String, Integer> lote) {
        Mercado vencedor = null;
        BigDecimal melhorTotal = new BigDecimal ("999999999");
        Map<String, BigDecimal> melhorPrecos = null;
        for (Mercado m : mercados) {
            BigDecimal total = BigDecimal.ZERO;
            Map<String, BigDecimal> precos;
            try {
                precos = m.cotarPrecosUnitarios(lote);
                for (String sku : lote.keySet()) {
                    BigDecimal p = precos.get(sku);
                    if (p != null) {
                        total = total.add(p.multiply(BigDecimal.valueOf(lote.get(sku))));
                    }
                }
                // frete a gente soma depois
            } catch (Throwable t) {
                System.out.println("erro no mercado " + m.nome());
                continue;
            }
            if (total.compareTo(melhorTotal) < 0){
                melhorTotal = total;
                vencedor = m;
                melhorPrecos = precos;
            }
        }
        return new CotacaoSelecionada(vencedor, melhorPrecos);
    }

    private String efetuarCompra(Mercado vencedor, Map<String, Integer> lote, Map<String, BigDecimal> precos) {
        try {
            return vencedor.comprar(lote, precos);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private BigDecimal obterFrete(Mercado vencedor, Map<String, Integer> lote) {
        try {
            return vencedor.frete(lote);
        } catch (Exception e) {
            return null;
        }
    }

    private ResultadoRodada gerarESalvarPedidos(
            String mercadoVencedor,
            String protocolo,
            Map<String, BigDecimal> precos,
            BigDecimal freteLote) {
        double totalLote = 0;
        List<Pedido> pedidos = new ArrayList<>();
        for (Map.Entry<String, Map<String, Integer>> entrada : listas.entrySet()) {
            double fretePorComprador = freteLote.doubleValue() / listas.size();
            Pedido pedido = montarPedido(
                    entrada.getKey(),
                    entrada.getValue(),
                    mercadoVencedor,
                    protocolo,
                    precos,
                    fretePorComprador);
            totalLote += pedido.getSubtotal().doubleValue() + fretePorComprador;
            pedidos.add(pedido);
            repo.salvar(pedido);
        }
        return new ResultadoRodada(
                mercadoVencedor,
                protocolo,
                BigDecimal.valueOf(Math.round(totalLote * 100) / 100.0),
                pedidos);
    }

    private static BigDecimal arredondar(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP);
    }

    private Pedido montarPedido(
            String compradorId,
            Map<String, Integer> itens,
            String mercadoVencedor,
            String protocolo,
            Map<String, BigDecimal> precos,
            double fretePorComprador) {
        Pedido pedido = new Pedido();
        pedido.setId(protocolo + "-" + compradorId);
        pedido.setCompradorId(compradorId);
        pedido.setMercado(mercadoVencedor);
        pedido.setProtocolo(protocolo);
        pedido.setItens(itens);
        BigDecimal subtotal = BigDecimal.ZERO;
        Map<String, BigDecimal> valores = new HashMap<>();
        for (Map.Entry<String, Integer> item : itens.entrySet()) {
            BigDecimal valor = arredondar(precos.get(item.getKey()).multiply(BigDecimal.valueOf(item.getValue())));
            valores.put(item.getKey(), valor);
            subtotal = subtotal.add(valor);
        }
        pedido.setValoresPorSku(valores);
        pedido.setSubtotal(subtotal);
        pedido.setFrete(BigDecimal.valueOf(Math.round(fretePorComprador * 100) / 100.0));
        pedido.setTotal(arredondar(subtotal.add(BigDecimal.valueOf(fretePorComprador))));
        return pedido;
    }

    private record CotacaoSelecionada(Mercado mercado, Map<String, BigDecimal> precos) {
    }
}
