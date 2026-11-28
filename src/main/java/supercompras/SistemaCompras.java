package supercompras;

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
        double totalLote = 0;
        List<Pedido> pedidos = new ArrayList<>();
        // divide entre os compradores
        for (String c : listas.keySet()) {
            Map<String, Integer> l = listas.get(c);
            Pedido p = new Pedido();
            p.setId(protocolo + "-" + c);
            p.setCompradorId(c);
            p.setMercado(mercadoVencedor);
            p.setProtocolo(protocolo);
            p.setItens(l);
            double sub = 0;
            Map<String, BigDecimal> valores = new HashMap<>();
            for (String sku : l.keySet()) {
                double v = melhorPrecos.get(sku).doubleValue() * l.get(sku);
                v = Math.round(v * 100) / 100.0;
                valores.put(sku, BigDecimal.valueOf(v));
                sub += v;
            }
            p.setValoresPorSku(valores);
            p.setSubtotal(BigDecimal.valueOf(sub));
            double f = freteLote.doubleValue() / listas.size();
            p.setFrete(BigDecimal.valueOf(Math.round(f * 100) / 100.0));
            p.setTotal(BigDecimal.valueOf(Math.round((sub + f) * 100) / 100.0));
            totalLote += sub + f;
            pedidos.add(p);
            repo.salvar(p);
        }
        ResultadoRodada r = new ResultadoRodada(
                mercadoVencedor,
                protocolo,
                BigDecimal.valueOf(Math.round(totalLote * 100) / 100.0),
                pedidos);
        listas.clear();
        return r;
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
        double melhorTotal = 999999999;
        Map<String, BigDecimal> melhorPrecos = null;
        for (Mercado m : mercados) {
            double total = 0;
            Map<String, BigDecimal> precos;
            try {
                precos = m.cotarPrecosUnitarios(lote);
                for (String sku : lote.keySet()) {
                    BigDecimal p = precos.get(sku);
                    if (p != null) {
                        total += p.doubleValue() * lote.get(sku);
                    }
                }
                // frete a gente soma depois
            } catch (Throwable t) {
                System.out.println("erro no mercado " + m.nome());
                continue;
            }
            if (total < melhorTotal) {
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

    private record CotacaoSelecionada(Mercado mercado, Map<String, BigDecimal> precos) {
    }
}
