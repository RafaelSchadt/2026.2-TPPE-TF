package supercompras;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Componente responsável por executar a compra com fail-over (RN-08).
 * Extraído de SistemaCompras para resolver parcialmente o SM-08 (God Object).
 */
final class CompraComFailOver {

    private final Map<String, Integer> lote;
    private final List<CotacaoAvaliada> cotacoesOrdenadas;

    CompraComFailOver(Map<String, Integer> lote, List<CotacaoAvaliada> cotacoesOrdenadas) {
        this.lote = lote;
        this.cotacoesOrdenadas = cotacoesOrdenadas;
    }

    CompraConfirmada confirmar() {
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
                // Falha na compra: tenta o próximo mercado; Error propaga (RN-08)
            }
        }
        throw new CompraNaoRealizadaException("Nenhum mercado aceitou a compra do lote.");
    }

    // --- Records movidos para cá ---
    record CotacaoAvaliada(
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

    record CompraConfirmada(CotacaoAvaliada cotacao, String protocolo) {}
}