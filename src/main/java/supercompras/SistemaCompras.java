package supercompras;
import java.math.BigDecimal;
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
    private final Object trava = new Object();
    private static final String MSG_LISTA_REPETIDA = "Lista de compras ja enviada nesta rodada";

    public SistemaCompras(List<Mercado> mercados, PedidoRepositorio repo) {
        this.mercados = mercados;
        this.repo = repo;
    }

    // recebe a lista de um comprador (rn-02): valida tudo antes de alterar o estado
    public void receberLista(String compradorId, Map<String, Integer> itens) {
        CompradorId comprador = validarComprador(compradorId);
        ListaCompras lista = ListaCompras.de(itens, LogSeguro::rejeicaoDeEntrada);
        registrarLista(comprador, lista);
    }

    private void registrarLista(CompradorId comprador, ListaCompras lista) {
        synchronized (trava) {
            if (listas.containsKey(comprador.valor())) {
                LogSeguro.rejeicaoDeEntrada(LogSeguro.MotivoRejeicao.LISTA_REPETIDA);
                throw new EntradaInvalidaException(MSG_LISTA_REPETIDA);
            }
            listas.put(comprador.valor(), lista.itens());
        }
    }

    private static CompradorId validarComprador(String compradorId) {
        try {
            return CompradorId.de(compradorId);
        } catch (EntradaInvalidaException e) {
            LogSeguro.rejeicaoDeEntrada(LogSeguro.MotivoRejeicao.COMPRADOR_INVALIDO);
            throw e;
        }
    }

    public ResultadoRodada fecharRodada() {
        synchronized (trava) {
            Map<String, Integer> lote = Lote.consolidar(listas.values());

            List<CotacaoAvaliada> cotacoesValidas = avaliarCotacoes(lote);
            if (cotacoesValidas.isEmpty()) {
                throw new SemCotacaoValidaException("Nenhum mercado apresentou cotacao valida para o lote.");
            }

            CompraConfirmada compra = comprarComFailOver(lote, cotacoesValidas);
            ResultadoRodada resultado = gerarESalvarPedidos(compra.cotacao(), compra.protocolo());
            listas.clear();
            return resultado;
        }
    }

    private static BigDecimal arredondar(BigDecimal valor) {
        return valor.setScale(CASAS_DECIMAIS, MODO_ARREDONDAMENTO);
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
        if (mercado == null) {
            LogSeguro.mercadoDesqualificado(null, LogSeguro.MotivoDesqualificacao.NOME_INVALIDO);
            return null;
        }
        String nome = null;
        try {
            nome = mercado.nome();
            if (nome == null || nome.isBlank()) {
                LogSeguro.mercadoDesqualificado(nome, LogSeguro.MotivoDesqualificacao.NOME_INVALIDO);
                return null;
            }

            Map<String, BigDecimal> cotados = mercado.cotarPrecosUnitarios(lote);
            Map<String, BigDecimal> precosFiltrados = filtrarECopiarPrecos(lote, cotados);
            if (precosFiltrados == null) {
                LogSeguro.mercadoDesqualificado(nome, LogSeguro.MotivoDesqualificacao.PRECOS_INVALIDOS);
                return null;
            }

            BigDecimal freteBruto = mercado.frete(lote);
            if (freteBruto == null || freteBruto.compareTo(BigDecimal.ZERO) < 0) {
                LogSeguro.mercadoDesqualificado(nome, LogSeguro.MotivoDesqualificacao.FRETE_INVALIDO);
                return null;
            }

            BigDecimal freteArredondado = freteBruto.setScale(CASAS_DECIMAIS, RoundingMode.HALF_EVEN);
            BigDecimal total = calcularTotalMercado(lote, precosFiltrados, freteArredondado);

            return new CotacaoAvaliada(
                    mercado,
                    nome,
                    Collections.unmodifiableMap(precosFiltrados),
                    freteArredondado,
                    total
            );
        } catch (MercadoIndisponivelException e) {
            LogSeguro.mercadoDesqualificado(nome, LogSeguro.MotivoDesqualificacao.INDISPONIVEL);
            return null;
        } catch (RuntimeException e) {
            LogSeguro.mercadoDesqualificado(nome, LogSeguro.MotivoDesqualificacao.ERRO_DE_EXECUCAO);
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

    private ResultadoRodada gerarESalvarPedidos(CotacaoAvaliada vencedora, String protocolo) {
        String mercadoVencedor = vencedora.nomeMercado();
        BigDecimal fretePorComprador = listas.isEmpty()
                ? BigDecimal.ZERO
                : vencedora.freteArredondado().divide(BigDecimal.valueOf(listas.size()), PRECISAO_DIVISAO);
        List<Pedido> pedidos = new ArrayList<>();
        for (Map.Entry<String, Map<String, Integer>> entrada : listas.entrySet()) {
            Pedido pedido = montarPedido(
                    entrada.getKey(),
                    entrada.getValue(),
                    mercadoVencedor,
                    protocolo,
                    vencedora.precosUnitarios(),
                    fretePorComprador);
            pedidos.add(pedido);
            repo.salvar(pedido);
        }
        // RN-09: totalLote é o total do mercado vencedor (RN-05), não a soma dos pedidos
        return new ResultadoRodada(mercadoVencedor, protocolo, vencedora.total(), pedidos);
    }

    private Pedido montarPedido(
            String compradorId,
            Map<String, Integer> itens,
            String mercadoVencedor,
            String protocolo,
            Map<String, BigDecimal> precos,
            BigDecimal fretePorComprador) {
        Pedido pedido = new Pedido();
        pedido.setId(protocolo + "-" + compradorId);
        pedido.setCompradorId(compradorId);
        pedido.setMercado(mercadoVencedor);
        pedido.setProtocolo(protocolo);
        pedido.setItens(new HashMap<>(itens));
        BigDecimal subtotal = BigDecimal.ZERO;
        Map<String, BigDecimal> valores = new HashMap<>();
        for (Map.Entry<String, Integer> item : itens.entrySet()) {
            BigDecimal valor = arredondar(precos.get(item.getKey()).multiply(BigDecimal.valueOf(item.getValue())));
            valores.put(item.getKey(), valor);
            subtotal = subtotal.add(valor);
        }
        pedido.setValoresPorSku(valores);
        pedido.setSubtotal(subtotal);
        pedido.setFrete(arredondar(fretePorComprador));
        pedido.setTotal(arredondar(subtotal.add(fretePorComprador)));
        return pedido;
    }

    private record CotacaoAvaliada(
            Mercado mercado,
            String nomeMercado,
            Map<String, BigDecimal> precosUnitarios,
            BigDecimal freteArredondado,
            BigDecimal total
    ) implements Comparable<CotacaoAvaliada> {

        @Override
        public int compareTo(CotacaoAvaliada outra) {
            int cmpTotal = this.total.compareTo(outra.total);
            return (cmpTotal != 0)
                    ? cmpTotal
                    : this.nomeMercado.compareTo(outra.nomeMercado);
        }
    }

    private record CompraConfirmada(CotacaoAvaliada cotacao, String protocolo) {}
}