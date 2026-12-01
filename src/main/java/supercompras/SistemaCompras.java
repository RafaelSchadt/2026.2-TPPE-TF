package supercompras;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.*;

// Orquestra o recebimento de listas, cotação, compra com fail-over e geração de pedidos.
public class SistemaCompras {
    private static final int CASAS_DECIMAIS = 2;
    private static final MathContext PRECISAO_DIVISAO = MathContext.DECIMAL128;
    private static final RoundingMode MODO_ARREDONDAMENTO = RoundingMode.HALF_UP;
    private static final BigDecimal PRECO_MINIMO_VALIDO = new BigDecimal("0.01");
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

    public ResultadoRodada fecharRodada() {
        Map<String, Integer> lote = consolidarLote();

        List<CotacaoAvaliada> cotacoesValidas = avaliarCotacoes(lote);
        if (cotacoesValidas.isEmpty()) {
            throw new SemCotacaoValidaException("Nenhum mercado apresentou cotacao valida para o lote.");
        }

        CompraConfirmada compra = comprarComFailOver(lote, cotacoesValidas);
        ResultadoRodada resultado = gerarESalvarPedidos(lote, compra.cotacao(), compra.protocolo());
        listas.clear();
        return resultado;
    }

    private static BigDecimal arredondar(BigDecimal valor) {
        return valor.setScale(CASAS_DECIMAIS, MODO_ARREDONDAMENTO);
    }

    private Map<String, Integer> consolidarLote() {
        Map<String, Integer> lote = new TreeMap<>();
        for (Map<String, Integer> lista : listas.values()) {
            for (Map.Entry<String, Integer> item : lista.entrySet()) {
                lote.merge(item.getKey(), item.getValue(), Integer::sum);
            }
        }
        return Collections.unmodifiableMap(lote);
    }

    private List<CotacaoAvaliada> avaliarCotacoes(Map<String, Integer> lote) {
        List<CotacaoAvaliada> validas = new ArrayList<>();
        for (Mercado mercado : mercados) {
            CotacaoAvaliada avaliada = avaliarMercado(mercado, lote);
            if (avaliada != null) {
                validas.add(avaliada);
            }
        }
        Collections.sort(validas);
        return validas;
    }

    private CotacaoAvaliada avaliarMercado(Mercado mercado, Map<String, Integer> lote) {
        if (mercado == null || mercado.nome() == null || mercado.nome().isBlank()) {
            return null;
        }
        try {
            Map<String, BigDecimal> cotados = mercado.cotarPrecosUnitarios(lote);
            Map<String, BigDecimal> precosFiltrados = filtrarECopiarPrecos(lote, cotados);
            if (precosFiltrados == null) {
                return null;
            }

            BigDecimal freteBruto = mercado.frete(lote);
            if (freteBruto == null || freteBruto.compareTo(BigDecimal.ZERO) < 0) {
                return null;
            }

            BigDecimal freteArredondado = freteBruto.setScale(CASAS_DECIMAIS, RoundingMode.HALF_EVEN);
            BigDecimal total = calcularTotalMercado(lote, precosFiltrados, freteArredondado);

            return new CotacaoAvaliada(
                    mercado,
                    Collections.unmodifiableMap(precosFiltrados),
                    freteArredondado,
                    total
            );
        } catch (MercadoIndisponivelException | RuntimeException e) {
            return null;
        }
    }

    private Map<String, BigDecimal> filtrarECopiarPrecos(
            Map<String, Integer> lote, Map<String, BigDecimal> cotados) {
        if (cotados == null) {
            return null;
        }
        Map<String, BigDecimal> copia = new HashMap<>();
        for (String sku : lote.keySet()) {
            BigDecimal preco = cotados.get(sku);
            if (preco == null || preco.compareTo(PRECO_MINIMO_VALIDO) < 0) {
                return null;
            }
            copia.put(sku, preco);
        }
        return copia;
    }

    private BigDecimal calcularTotalMercado(
            Map<String, Integer> lote,
            Map<String, BigDecimal> precos,
            BigDecimal freteArredondado) {
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<String, Integer> item : lote.entrySet()) {
            BigDecimal valorLinha = precos.get(item.getKey())
                    .multiply(BigDecimal.valueOf(item.getValue()))
                    .setScale(CASAS_DECIMAIS, RoundingMode.HALF_EVEN);
            total = total.add(valorLinha);
        }
        total = total.add(freteArredondado);
        assert total.scale() == CASAS_DECIMAIS : "Total do mercado deve ter escala 2";
        return total;
    }

    private CompraConfirmada comprarComFailOver(
            Map<String, Integer> lote, List<CotacaoAvaliada> cotacoesOrdenadas) {
        Set<Mercado> jaTentados = Collections.newSetFromMap(new IdentityHashMap<>());

        for (CotacaoAvaliada cotacao : cotacoesOrdenadas) {
            Mercado mercado = cotacao.mercado();
            if (!jaTentados.add(mercado)) {
                continue;
            }
            try {
                String protocolo = mercado.comprar(lote, cotacao.precosUnitarios());
                if (protocolo != null && !protocolo.isBlank()) {
                    return new CompraConfirmada(cotacao, protocolo);
                }
            } catch (MercadoIndisponivelException | RuntimeException e) {
                // Falha na compra: tenta o próximo mercado; Error propaga (RN 8)
            }
        }
        throw new CompraNaoRealizadaException("Nenhum mercado aceitou a compra do lote.");
    }

    private ResultadoRodada gerarESalvarPedidos(
            Map<String, Integer> lote, CotacaoAvaliada vencedora, String protocolo) {
        String mercadoVencedor = vencedora.mercado().nome();
        Map<String, Map<String, BigInteger>> valoresPorComprador = new HashMap<>();
        Map<String, BigInteger> subtotais = new HashMap<>();
        for (String compradorId : listas.keySet()) {
            valoresPorComprador.put(compradorId, new HashMap<>());
            subtotais.put(compradorId, BigInteger.ZERO);
        }

        for (Map.Entry<String, Integer> linha : lote.entrySet()) {
            String sku = linha.getKey();
            BigInteger centavosDaLinha = emCentavos(vencedora.precosUnitarios().get(sku)
                    .multiply(BigDecimal.valueOf(linha.getValue())));
            Map<String, BigInteger> quantidades = new HashMap<>();
            for (Map.Entry<String, Map<String, Integer>> lista : listas.entrySet()) {
                Integer quantidade = lista.getValue().get(sku);
                if (quantidade != null) {
                    quantidades.put(lista.getKey(), BigInteger.valueOf(quantidade));
                }
            }
            Map<String, BigInteger> partes = repartir(centavosDaLinha, quantidades);
            for (Map.Entry<String, BigInteger> parte : partes.entrySet()) {
                valoresPorComprador.get(parte.getKey()).put(sku, parte.getValue());
                subtotais.merge(parte.getKey(), parte.getValue(), BigInteger::add);
            }
        }

        Map<String, BigInteger> fretes = repartir(emCentavos(vencedora.freteArredondado()), subtotais);

        List<Pedido> pedidos = new ArrayList<>();
        for (Map.Entry<String, Map<String, Integer>> entrada : listas.entrySet()) {
            String compradorId = entrada.getKey();
            Pedido pedido = montarPedido(
                    compradorId,
                    entrada.getValue(),
                    mercadoVencedor,
                    protocolo,
                    valoresPorComprador.get(compradorId),
                    subtotais.get(compradorId),
                    fretes.get(compradorId));
            pedidos.add(pedido);
            repo.salvar(pedido);
        }
        // RN-09: totalLote é o total do mercado vencedor (RN-05), não a soma dos pedidos
        return new ResultadoRodada(mercadoVencedor, protocolo, vencedora.total(), pedidos);
    }

    private static BigInteger emCentavos(BigDecimal valor) {
        return valor.setScale(CASAS_DECIMAIS, RoundingMode.HALF_EVEN).unscaledValue();
    }

    private static BigDecimal emReais(BigInteger centavos) {
        return new BigDecimal(centavos, CASAS_DECIMAIS);
    }

    // RN-07. BigInteger porque centavos x peso passa do limite de long com preço alto.
    private static Map<String, BigInteger> repartir(BigInteger centavos, Map<String, BigInteger> pesos) {
        Map<String, BigInteger> partes = new TreeMap<>();
        if (pesos.isEmpty()) {
            return partes;
        }
        BigInteger somaDosPesos = BigInteger.ZERO;
        for (BigInteger peso : pesos.values()) {
            somaDosPesos = somaDosPesos.add(peso);
        }
        Map<String, BigInteger> restos = new HashMap<>();
        BigInteger distribuido = BigInteger.ZERO;
        for (Map.Entry<String, BigInteger> peso : pesos.entrySet()) {
            BigInteger[] divisao = centavos.multiply(peso.getValue()).divideAndRemainder(somaDosPesos);
            partes.put(peso.getKey(), divisao[0]);
            restos.put(peso.getKey(), divisao[1]);
            distribuido = distribuido.add(divisao[0]);
        }

        List<String> ordemDeDesempate = new ArrayList<>(pesos.keySet());
        ordemDeDesempate.sort(Comparator.comparing((String id) -> restos.get(id)).reversed()
                .thenComparing(Comparator.naturalOrder()));
        int sobra = centavos.subtract(distribuido).intValueExact();
        for (int i = 0; i < sobra; i++) {
            partes.merge(ordemDeDesempate.get(i), BigInteger.ONE, BigInteger::add);
        }

        assert partes.values().stream().reduce(BigInteger.ZERO, BigInteger::add).equals(centavos)
                : "rateio criou ou perdeu centavos";
        return partes;
    }

    private Pedido montarPedido(
            String compradorId,
            Map<String, Integer> itens,
            String mercadoVencedor,
            String protocolo,
            Map<String, BigInteger> centavosPorSku,
            BigInteger subtotal,
            BigInteger frete) {
        Pedido pedido = new Pedido();
        pedido.setId(protocolo + "-" + compradorId);
        pedido.setCompradorId(compradorId);
        pedido.setMercado(mercadoVencedor);
        pedido.setProtocolo(protocolo);
        pedido.setItens(itens);
        Map<String, BigDecimal> valores = new HashMap<>();
        for (Map.Entry<String, BigInteger> valor : centavosPorSku.entrySet()) {
            valores.put(valor.getKey(), emReais(valor.getValue()));
        }
        pedido.setValoresPorSku(valores);
        pedido.setSubtotal(emReais(subtotal));
        pedido.setFrete(emReais(frete));
        pedido.setTotal(emReais(subtotal.add(frete)));
        return pedido;
    }

    private record CotacaoAvaliada(
            Mercado mercado,
            Map<String, BigDecimal> precosUnitarios,
            BigDecimal freteArredondado,
            BigDecimal total
    ) implements Comparable<CotacaoAvaliada> {

        @Override
        public int compareTo(CotacaoAvaliada outra) {
            int cmpTotal = this.total.compareTo(outra.total);
            return (cmpTotal != 0)
                    ? cmpTotal
                    : this.mercado.nome().compareTo(outra.mercado.nome());
        }
    }

    private record CompraConfirmada(CotacaoAvaliada cotacao, String protocolo) {}
}
