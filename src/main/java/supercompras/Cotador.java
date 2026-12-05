package supercompras;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Avalia cotações de mercados externos (RN-04, RN-05 e RN-06).
 * Valida respostas, faz cópia imediata dos preços, registra desqualificações
 * com log seguro e ordena as cotações válidas por menor total e menor nome.
 */
final class Cotador {

    private static final int CASAS_DECIMAIS = 2;
    private static final BigDecimal PRECO_MINIMO_VALIDO = new BigDecimal("0.01");

    private Cotador() {
    }

    static List<CotacaoAvaliada> avaliar(List<Mercado> mercados, Map<String, Integer> lote) {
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

    private static CotacaoAvaliada avaliarMercado(Mercado mercado, Map<String, Integer> lote) {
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

    private static Map<String, BigDecimal> filtrarECopiarPrecos(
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

    private static BigDecimal calcularTotalMercado(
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

    record CotacaoAvaliada(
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
}