package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class LoteTest {

    private static SistemaCompras sistemaCom(Mercado... mercados) {
        return new SistemaCompras(List.of(mercados), new RepositorioEmMemoria());
    }

    @Test
    public void umCompradorGeraLoteComOsMesmosSkusEQuantidades() {
        MercadoFalso mercado = MercadoFalso.precoUnico("A", "1.00", "0.00");
        SistemaCompras sistema = sistemaCom(mercado);
        sistema.receberLista("ana", Map.of("ARR-0001", 3, "FEI-0002", 1));

        sistema.fecharRodada();

        assertEquals(Map.of("ARR-0001", 3, "FEI-0002", 1), mercado.getUltimoLoteCotado());
    }

    @Test
    public void variosCompradoresSomamSkusEmComumEPreservamExclusivos() {
        MercadoFalso mercado = MercadoFalso.precoUnico("A", "1.00", "0.00");
        SistemaCompras sistema = sistemaCom(mercado);
        sistema.receberLista("ana", Map.of("ARR-0001", 3, "FEI-0002", 1));
        sistema.receberLista("bia", Map.of("ARR-0001", 2, "LEI-0003", 5));
        sistema.receberLista("caio", Map.of("ARR-0001", 999));

        sistema.fecharRodada();

        Map<String, Integer> esperado = Map.of("ARR-0001", 1004, "FEI-0002", 1, "LEI-0003", 5);
        assertEquals(esperado, mercado.getUltimoLoteCotado());
        assertEquals(esperado, mercado.getUltimoLoteComprado());
    }

    @Test
    public void mercadoNaoConsegueAlterarOLoteEmNenhumaEtapa() {
        MercadoQueMexeNoLote mercado = new MercadoQueMexeNoLote("A");
        SistemaCompras sistema = sistemaCom(mercado);
        sistema.receberLista("ana", Map.of("ARR-0001", 3));
        sistema.receberLista("bia", Map.of("ARR-0001", 2, "FEI-0002", 1));

        ResultadoRodada resultado = sistema.fecharRodada();

        // 3 chamadas (cotar, frete, comprar) x 7 formas de alterar
        assertEquals(21, mercado.tentativas);
        Map<String, Integer> esperado = Map.of("ARR-0001", 5, "FEI-0002", 1);
        for (Map<String, Integer> recebido : mercado.lotesRecebidos) {
            assertEquals(esperado, recebido);
        }
        assertEquals("PROTO-A", resultado.getProtocolo());
    }

    @Test
    public void mercadoQueLimpaOLoteSemTratarEhDesqualificadoESemEfeitoNosOutros() {
        Mercado vandalo = new MercadoQueLimpaOLote("A-BARATO");
        MercadoFalso honesto = MercadoFalso.precoUnico("B-CARO", "9.00", "0.00");
        SistemaCompras sistema = sistemaCom(vandalo, honesto);
        sistema.receberLista("ana", Map.of("ARR-0001", 3));

        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("B-CARO", resultado.getMercadoVencedor());
        assertEquals(Map.of("ARR-0001", 3), honesto.getUltimoLoteCotado());
        assertEquals(Map.of("ARR-0001", 3), honesto.getUltimoLoteComprado());
    }

    // Tenta alterar o lote de todas as formas; a primeira que passar derruba o teste.
    private static class MercadoQueMexeNoLote implements Mercado {
        private final String nome;
        int tentativas;
        final List<Map<String, Integer>> lotesRecebidos = new ArrayList<>();

        MercadoQueMexeNoLote(String nome) {
            this.nome = nome;
        }

        @Override
        public String nome() {
            return nome;
        }

        @Override
        public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens) {
            atacar(itens);
            Map<String, BigDecimal> precos = new HashMap<>();
            for (String sku : itens.keySet()) {
                precos.put(sku, BigDecimal.ONE);
            }
            return precos;
        }

        @Override
        public BigDecimal frete(Map<String, Integer> itens) {
            atacar(itens);
            return BigDecimal.ZERO;
        }

        @Override
        public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> precosUnitarios) {
            atacar(itens);
            return "PROTO-" + nome;
        }

        private void atacar(Map<String, Integer> lote) {
            lotesRecebidos.add(lote);
            tentar("put", () -> lote.put("HAC-0001", 1));
            tentar("remove", () -> lote.remove("ARR-0001"));
            tentar("clear", lote::clear);
            tentar("replace", () -> lote.replace("ARR-0001", 0));
            tentar("putAll", () -> lote.putAll(Map.of("HAC-0002", 1)));
            tentar("entry.setValue", () -> lote.entrySet().iterator().next().setValue(0));
            tentar("iterator.remove", () -> {
                Iterator<String> skus = lote.keySet().iterator();
                skus.next();
                skus.remove();
            });
        }

        private void tentar(String forma, Runnable alteracao) {
            tentativas++;
            try {
                alteracao.run();
                // fail lança Error, que o sistema não engole (RN-04)
                fail("lote aceitou " + forma);
            } catch (UnsupportedOperationException esperado) {
                // imutável
            }
        }
    }

    // Mais barato de todos, mas chama clear() sem tratar a exceção.
    private static class MercadoQueLimpaOLote implements Mercado {
        private final String nome;

        MercadoQueLimpaOLote(String nome) {
            this.nome = nome;
        }

        @Override
        public String nome() {
            return nome;
        }

        @Override
        public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens) {
            itens.clear();
            return Map.of("ARR-0001", new BigDecimal("0.01"));
        }

        @Override
        public BigDecimal frete(Map<String, Integer> itens) {
            return BigDecimal.ZERO;
        }

        @Override
        public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> precosUnitarios) {
            return "PROTO-" + nome;
        }
    }
}
