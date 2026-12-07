package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import supercompras.MercadoHostil.Etapa;
import supercompras.MercadoHostil.Falha;

public class CotacaoTest {

    private Logger loggerRaiz;
    private CapturadorDeLogs capturador;

    @Before
    public void anexarHandlerDeLog() {
        loggerRaiz = Logger.getLogger("");
        capturador = new CapturadorDeLogs();
        loggerRaiz.addHandler(capturador);
    }

    @After
    public void removerHandlerDeLog() {
        loggerRaiz.removeHandler(capturador);
    }

    private static SistemaCompras sistemaCom(Mercado... mercados) {
        SistemaCompras sistema = new SistemaCompras(List.of(mercados), new RepositorioEmMemoria());
        sistema.receberLista("ana", Map.of("LEI-0001", 2, "ARR-0003", 1));
        return sistema;
    }

    @Test
    public void desqualificaMercadoComNomeNuloOuEmBrancoERegistraLog() {
        MercadoHostil nomeNulo = MercadoHostil.comportado("X").comNome(null);
        MercadoHostil nomeBranco = MercadoHostil.comportado("Y").comNome("   ");
        MercadoFalso valido = MercadoFalso.precoUnico("Valido", "5.00", "1.00");

        ResultadoRodada resultado = sistemaCom(nomeNulo, nomeBranco, valido).fecharRodada();

        assertEquals("Valido", resultado.getMercadoVencedor());
        assertEquals(2, capturador.mensagensWarning().size());
    }

    @Test
    public void desqualificaMercadoQueLancaRuntimeExceptionNoNome() {
        Mercado nomeHostil = new Mercado() {
            @Override public String nome() { throw new IllegalStateException("nome quebrou"); }
            @Override public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens) { return Map.of(); }
            @Override public BigDecimal frete(Map<String, Integer> itens) { return BigDecimal.ZERO; }
            @Override public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> precos) { return "P"; }
        };
        MercadoFalso valido = MercadoFalso.precoUnico("Valido", "5.00", "1.00");

        ResultadoRodada resultado = sistemaCom(nomeHostil, valido).fecharRodada();

        assertEquals("Valido", resultado.getMercadoVencedor());
        assertEquals(1, capturador.mensagensWarning().size());
    }

    @Test
    public void desqualificaMercadoIndisponivelOuComRuntimeNaCotacaoENoFreteERegistraLog() {
        MercadoHostil indisponivelCotar = MercadoHostil.comportado("IndCotar").falhandoEm(Etapa.COTAR, Falha.INDISPONIVEL);
        MercadoHostil runtimeCotar = MercadoHostil.comportado("RunCotar").falhandoEm(Etapa.COTAR, Falha.RUNTIME);
        MercadoHostil indisponivelFrete = MercadoHostil.comportado("IndFrete").falhandoEm(Etapa.FRETE, Falha.INDISPONIVEL);
        MercadoHostil runtimeFrete = MercadoHostil.comportado("RunFrete").falhandoEm(Etapa.FRETE, Falha.RUNTIME);
        MercadoFalso valido = MercadoFalso.precoUnico("Valido", "5.00", "1.00");

        ResultadoRodada resultado = sistemaCom(
                indisponivelCotar, runtimeCotar, indisponivelFrete, runtimeFrete, valido
        ).fecharRodada();

        assertEquals("Valido", resultado.getMercadoVencedor());
        assertEquals(4, capturador.mensagensWarning().size());
    }

    @Test
    public void errorNaCotacaoJamaisEhCapturadoEPropaga() {
        MercadoHostil comError = MercadoHostil.comportado("QuebraJvm").falhandoEm(Etapa.COTAR, Falha.ERROR);
        MercadoFalso valido = MercadoFalso.precoUnico("Valido", "5.00", "1.00");

        assertThrows(MercadoHostil.ErroSimulado.class, () -> sistemaCom(comError, valido).fecharRodada());
    }

    @Test
    public void errorNoFreteJamaisEhCapturadoEPropaga() {
        MercadoHostil comError = MercadoHostil.comportado("QuebraJvm").falhandoEm(Etapa.FRETE, Falha.ERROR);
        MercadoFalso valido = MercadoFalso.precoUnico("Valido", "5.00", "1.00");

        assertThrows(MercadoHostil.ErroSimulado.class, () -> sistemaCom(comError, valido).fecharRodada());
    }

    @Test
    public void desqualificaPrecosNulosAusentesZeroOuNegativosERegistraLog() {
        MercadoHostil mapaNulo = MercadoHostil.comportado("MapaNulo").devolvendoPrecosNulos();
        MercadoHostil semSku = MercadoHostil.comportado("SemSku").semOSku("ARR-0003");
        MercadoHostil precoNulo = MercadoHostil.comportado("PrecoNulo").comPrecoDoSku("LEI-0001", null);
        MercadoHostil precoZero = MercadoHostil.comportado("PrecoZero").comPrecoDoSku("LEI-0001", BigDecimal.ZERO);
        MercadoHostil precoNegativo = MercadoHostil.comportado("PrecoNeg").comPrecoDoSku("LEI-0001", new BigDecimal("-0.01"));
        MercadoFalso valido = MercadoFalso.precoUnico("Valido", "5.00", "1.00");

        ResultadoRodada resultado = sistemaCom(
                mapaNulo, semSku, precoNulo, precoZero, precoNegativo, valido
        ).fecharRodada();

        assertEquals("Valido", resultado.getMercadoVencedor());
        assertEquals(5, capturador.mensagensWarning().size());
    }

    @Test
    public void desqualificaFreteNuloOuNegativoEAceitaFreteZero() {
        MercadoHostil freteNulo = MercadoHostil.comportado("FreteNulo").comFrete(null);
        MercadoHostil freteNegativo = MercadoHostil.comportado("FreteNeg").comFrete(new BigDecimal("-0.01"));
        MercadoFalso freteZero = MercadoFalso.precoUnico("FreteZero", "2.00", "0.00");

        ResultadoRodada resultado = sistemaCom(freteNulo, freteNegativo, freteZero).fecharRodada();

        assertEquals("FreteZero", resultado.getMercadoVencedor());
        assertEquals(new BigDecimal("6.00"), resultado.getTotalLote());
        assertEquals(2, capturador.mensagensWarning().size());
    }

    @Test
    public void aceitaPrecoMinimoComVariasCasasDecimaisEIgnoraChavesExtras() {
        Map<String, BigDecimal> ultimosPrecosComprados = new HashMap<>();
        Mercado mercadoComExtras = new Mercado() {
            @Override public String nome() { return "ComExtras"; }
            @Override public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens) {
                Map<String, BigDecimal> mapa = new HashMap<>();
                mapa.put("LEI-0001", new BigDecimal("0.01"));
                mapa.put("ARR-0003", new BigDecimal("1.2345"));
                mapa.put("EXT-9999", new BigDecimal("-999.00")); // chave extra deve ser ignorada
                return mapa;
            }
            @Override public BigDecimal frete(Map<String, Integer> itens) { return BigDecimal.ZERO; }
            @Override public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> precos) {
                ultimosPrecosComprados.putAll(precos);
                return "PROTO-EXTRA";
            }
        };

        ResultadoRodada resultado = sistemaCom(mercadoComExtras).fecharRodada();

        assertEquals("ComExtras", resultado.getMercadoVencedor());
        assertEquals(new BigDecimal("1.25"), resultado.getTotalLote()); // (0.01*2=0.02) + (1.2345*1=1.23)
        assertFalse(ultimosPrecosComprados.containsKey("EXT-9999"));
        assertEquals(2, ultimosPrecosComprados.size());
    }

    @Test
    public void alteracaoPosteriorNoMapaDePrecosPeloMercadoNaoTemEfeito() {
        // MercadoHostil devolve 2.50 na cotacao e tenta mudar para 0.01 quando frete() e comprar() sao chamados
        MercadoHostil adulterador = MercadoHostil.comportado("Adulterador").adulterandoPrecosDevolvidos();

        ResultadoRodada resultado = sistemaCom(adulterador).fecharRodada();

        // Total esperado com 2.50: (2.50*2) + (2.50*1) + 1.00 = 8.50 (nao 1.03)
        assertEquals(new BigDecimal("8.50"), resultado.getTotalLote());
        assertEquals(new BigDecimal("2.50"), adulterador.getUltimosPrecosDaCompra().get("LEI-0001"));
        assertEquals(new BigDecimal("2.50"), adulterador.getUltimosPrecosDaCompra().get("ARR-0003"));
    }

    @Test
    public void logDeDesqualificacaoSanitizaQuebrasDeLinhaDoNomeDoMercado() {
        MercadoHostil malicioso = MercadoHostil.comportado("Ruim\nFAKE WARNING\r\nLinhaExtra")
                .falhandoEm(Etapa.COTAR, Falha.INDISPONIVEL);
        MercadoFalso valido = MercadoFalso.precoUnico("Valido", "5.00", "1.00");

        sistemaCom(malicioso, valido).fecharRodada();

        List<String> logs = capturador.mensagensWarning();
        assertEquals(1, logs.size());
        String mensagem = logs.get(0);
        assertFalse("Log nao pode conter \\n", mensagem.contains("\n"));
        assertFalse("Log nao pode conter \\r", mensagem.contains("\r"));
        assertTrue(mensagem.contains("Mercado desqualificado"));
    }

    @Test
    public void lancaSemCotacaoValidaQuandoTodosOsMercadosSaoDesqualificados() {
        MercadoHostil indisponivel = MercadoHostil.comportado("A").falhandoEm(Etapa.COTAR, Falha.INDISPONIVEL);
        MercadoHostil freteInvalido = MercadoHostil.comportado("B").comFrete(new BigDecimal("-1.00"));

        assertThrows(SemCotacaoValidaException.class, () -> sistemaCom(indisponivel, freteInvalido).fecharRodada());
        assertEquals(2, capturador.mensagensWarning().size());
    }

    private static final class CapturadorDeLogs extends Handler {
        private final List<String> warnings = new ArrayList<>();

        @Override
        public void publish(LogRecord record) {
            if (record != null
                    && "supercompras".equals(record.getLoggerName())
                    && record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record.getMessage());
            }
        }

        List<String> mensagensWarning() {
            return List.copyOf(warnings);
        }

        @Override public void flush() {}
        @Override public void close() {}
    }
}