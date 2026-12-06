package supercompras;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.*;

// Orquestra o recebimento de listas, cotação, compra com fail-over, rateio e geração de pedidos.
public class SistemaCompras {
    private static final int CASAS_DECIMAIS = 2;
    private final List<Mercado> mercados;
    private final PedidoRepositorio repo;
    private final Map<String, Map<String, Integer>> listas = new TreeMap<>();
    private final Object trava = new Object();
    private static final String MSG_LISTA_REPETIDA = "Lista de compras ja enviada nesta rodada";
    private static final String MSG_SEM_LISTAS = "Nenhuma lista pendente para fechar a rodada";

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
            if (listas.isEmpty()) {
                throw new IllegalStateException(MSG_SEM_LISTAS);
            }
            Map<String, Map<String, Integer>> pendentes = new TreeMap<>(listas);
            Map<String, Integer> lote = Lote.consolidar(pendentes.values());

            List<Cotador.CotacaoAvaliada> cotacoesValidas = Cotador.avaliar(mercados, lote);
            if (cotacoesValidas.isEmpty()) {
                throw new SemCotacaoValidaException("Nenhum mercado apresentou cotacao valida para o lote.");
            }

            CompraConfirmada compra = comprarComFailOver(lote, cotacoesValidas);
            // RN-10: com a compra confirmada a rodada se encerra, mesmo se a persistencia falhar.
            listas.clear();
            return gerarESalvarPedidos(lote, compra.cotacao(), compra.protocolo(), pendentes);
        }
    }

    private CompraConfirmada comprarComFailOver(
            Map<String, Integer> lote, List<Cotador.CotacaoAvaliada> cotacoesOrdenadas) {
        Set<Mercado> jaTentados = Collections.newSetFromMap(new IdentityHashMap<>());

        for (Cotador.CotacaoAvaliada cotacao : cotacoesOrdenadas) {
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
            Map<String, Integer> lote,
            Cotador.CotacaoAvaliada vencedora,
            String protocolo,
            Map<String, Map<String, Integer>> pendentes) {
        String mercadoVencedor = vencedora.nomeMercado();

        Map<String, Map<String, BigInteger>> valoresPorComprador = new HashMap<>();
        Map<String, BigInteger> subtotais = new HashMap<>();
        for (String compradorId : pendentes.keySet()) {
            valoresPorComprador.put(compradorId, new HashMap<>());
            subtotais.put(compradorId, BigInteger.ZERO);
        }

        // RN-07: reparte o valor de cada linha do lote (HALF_EVEN) proporcionalmente a quantidade pedida
        for (Map.Entry<String, Integer> linha : lote.entrySet()) {
            String sku = linha.getKey();
            BigInteger centavosDaLinha = emCentavos(
                    valorDaLinha(vencedora.precosUnitarios().get(sku), linha.getValue()));
            Map<String, BigInteger> quantidades = new HashMap<>();
            for (Map.Entry<String, Map<String, Integer>> lista : pendentes.entrySet()) {
                Integer quantidade = lista.getValue().get(sku);
                if (quantidade != null) {
                    quantidades.put(lista.getKey(), BigInteger.valueOf(quantidade));
                }
            }
            Map<String, BigInteger> partes = Rateio.repartir(centavosDaLinha, quantidades);
            for (Map.Entry<String, BigInteger> parte : partes.entrySet()) {
                valoresPorComprador.get(parte.getKey()).put(sku, parte.getValue());
                subtotais.merge(parte.getKey(), parte.getValue(), BigInteger::add);
            }
        }

        // RN-07: reparte o frete proporcionalmente ao subtotal de cada comprador
        Map<String, BigInteger> fretes = Rateio.repartir(emCentavos(vencedora.freteArredondado()), subtotais);

        List<Pedido> pedidos = new ArrayList<>();
        List<RuntimeException> falhas = new ArrayList<>();
        // RN-10: pedidos em ordem crescente de comprador; uma falha nao interrompe as demais.
        for (Map.Entry<String, Map<String, Integer>> entrada : pendentes.entrySet()) {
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
            try {
                repo.salvar(pedido);
            } catch (RuntimeException falha) {
                falhas.add(falha);
            }
        }
        if (!falhas.isEmpty()) {
            throw agregarFalhas(protocolo, mercadoVencedor, falhas);
        }
        // RN-09: totalLote é o total do mercado vencedor (RN-05), não a soma dos pedidos
        return new ResultadoRodada(mercadoVencedor, protocolo, vencedora.total(), pedidos);
    }

    private static BigDecimal valorDaLinha(BigDecimal preco, int quantidade) {
        return preco.multiply(BigDecimal.valueOf(quantidade)).setScale(CASAS_DECIMAIS, RoundingMode.HALF_EVEN);
    }

    private static BigInteger emCentavos(BigDecimal valor) {
        return valor.setScale(CASAS_DECIMAIS).unscaledValue();
    }

    private static BigDecimal emReais(BigInteger centavos) {
        return new BigDecimal(centavos, CASAS_DECIMAIS);
    }

    private static PersistenciaException agregarFalhas(
            String protocolo, String mercado, List<RuntimeException> falhas) {
        PersistenciaException agregada = new PersistenciaException(
                "Falha ao salvar pedidos da compra no mercado " + mercado
                        + " (protocolo " + protocolo + ")",
                falhas.get(0));
        for (int i = 1; i < falhas.size(); i++) {
            agregada.addSuppressed(falhas.get(i));
        }
        return agregada;
    }

    private Pedido montarPedido(
            String compradorId,
            Map<String, Integer> itens,
            String mercadoVencedor,
            String protocolo,
            Map<String, BigInteger> centavosPorSku,
            BigInteger subtotal,
            BigInteger frete) {
        Map<String, BigDecimal> valores = new HashMap<>();
        for (Map.Entry<String, BigInteger> valor : centavosPorSku.entrySet()) {
            valores.put(valor.getKey(), emReais(valor.getValue()));
        }
        return new Pedido(
                protocolo,
                compradorId,
                mercadoVencedor,
                itens,
                valores,
                emReais(subtotal),
                emReais(frete));
    }

    private record CompraConfirmada(Cotador.CotacaoAvaliada cotacao, String protocolo) {}
}