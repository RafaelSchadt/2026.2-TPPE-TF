package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * rn-02 na fronteira: SistemaCompras.receberLista integrando CompradorId (2.2), ListaCompras e LogSeguro
 */
public class SistemaComprasReceberListaTest {
    private static class Captura extends Handler {
        final List<LogRecord> registros = new ArrayList<>();

        @Override
        public synchronized void publish(LogRecord registro) {
            registros.add(registro);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    private final Logger raiz = Logger.getLogger("");
    private Captura captura;
    private MercadoFalso mercado;
    private RepositorioEmMemoria repositorio;
    private SistemaCompras sistema;

    @Before
    public void preparar() {
        captura = new Captura();
        raiz.addHandler(captura);
        mercado = MercadoFalso.precoUnico("A", "2.50", "1.00");
        repositorio = new RepositorioEmMemoria();
        sistema = new SistemaCompras(List.of(mercado), repositorio);
    }

    @After
    public void limpar() {
        raiz.removeHandler(captura);
    }

    private static Map<String, Integer> lista(String sku, int quantidade) {
        Map<String, Integer> itens = new HashMap<>();
        itens.put(sku, quantidade);
        return itens;
    }

    /** Envia a entrada, exige EntradaInvalidaException e exatamente um WARNING em uma linha. */
    private void assertRejeitadaComUmWarning(String compradorId, Map<String, Integer> itens,
            String... trechosProibidos) {
        captura.registros.clear();

        EntradaInvalidaException ex = assertThrows(EntradaInvalidaException.class,
                () -> sistema.receberLista(compradorId, itens));

        assertEquals("deve haver um unico registro de log", 1, captura.registros.size());
        LogRecord registro = captura.registros.get(0);
        assertTrue(registro.getLevel().intValue() >= Level.WARNING.intValue());
        String linha = new SimpleFormatter().formatMessage(registro);
        for (char c : linha.toCharArray()) {
            assertFalse("quebra/controle no log", Character.isISOControl(c));
        }
        for (String proibido : trechosProibidos) {
            assertFalse("log vazou entrada bruta", linha.contains(proibido));
            assertFalse("excecao vazou entrada bruta", String.valueOf(ex.getMessage()).contains(proibido));
        }
    }

    @Test
    public void rejeitaCompradorIdForaDoFormato() {
        String[] invalidos = { null, "", "ab", "a".repeat(31), "Ana", "ana maria", "ana\n", "ana\u00e7",
                "ana\u0663", "_ana", "-ana", ".ana" };
        for (String id : invalidos) {
            assertThrows("id: " + id, EntradaInvalidaException.class,
                    () -> sistema.receberLista(id, lista("LEI-0001", 1)));
        }
    }

    @Test
    public void rejeitaListaInvalida() {
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", null));
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", new HashMap<>()));
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", lista("lei-0001", 1)));
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", lista("LEI-0001", 0)));
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", lista("LEI-0001", 1000)));
    }

    @Test
    public void rejeitaSegundaListaDoMesmoCompradorNaMesmaRodada() {
        sistema.receberLista("ana", lista("LEI-0001", 2));

        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", lista("ARR-0003", 1)));
    }

    @Test
    public void segundaListaRejeitadaNaoSobrescreveAPrimeira() {
        sistema.receberLista("ana", lista("LEI-0001", 2));
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", lista("ARR-0003", 1)));

        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(1, resultado.getPedidos().size());
        assertEquals(Map.of("LEI-0001", 2), resultado.getPedidos().get(0).getItens());
    }

    @Test
    public void compradorELiberadoDepoisDeFecharRodada() {
        sistema.receberLista("ana", lista("LEI-0001", 2));
        sistema.fecharRodada();

        mercado.comProtocolo("PROTO-2");
        sistema.receberLista("ana", lista("ARR-0003", 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(Map.of("ARR-0003", 1), resultado.getPedidos().get(0).getItens());
    }

    @Test
    public void listaInvalidaNaoDeixaRastroECompradorContinuaLivre() {
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", lista("LEI-0001", -1)));

        sistema.receberLista("ana", lista("ARR-0003", 3));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(1, resultado.getPedidos().size());
        assertEquals("ana", resultado.getPedidos().get(0).getCompradorId());
        assertEquals(Map.of("ARR-0003", 3), resultado.getPedidos().get(0).getItens());
    }

    @Test
    public void compradorInvalidoNaoAlteraAsListasPendentes() {
        sistema.receberLista("ana", lista("LEI-0001", 2));
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("BIA!", lista("ARR-0003", 1)));

        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(1, resultado.getPedidos().size());
        assertEquals(Map.of("LEI-0001", 2), mercado.getUltimoLoteCotado());
    }

    @Test
    public void compradorInvalidoGeraUmWarningSemEntradaBruta() {
        assertRejeitadaComUmWarning("SEGREDO-ana\nFORJADO", lista("LEI-0001", 1), "SEGREDO", "FORJADO");
    }

    @Test
    public void skuInvalidoGeraUmWarningSemEntradaBruta() {
        assertRejeitadaComUmWarning("ana", lista("SEGREDO-9999\nFORJADO", 1), "SEGREDO", "FORJADO");
    }

    @Test
    public void quantidadeInvalidaEListaNulaGeramUmWarning() {
        assertRejeitadaComUmWarning("ana", lista("LEI-0001", 0));
        assertRejeitadaComUmWarning("ana", null);
    }

    @Test
    public void listaRepetidaGeraUmWarning() {
        sistema.receberLista("ana", lista("LEI-0001", 1));

        assertRejeitadaComUmWarning("ana", lista("ARR-0003", 1));
    }

    @Test
    public void entradaValidaNaoGeraLog() {
        captura.registros.clear();

        sistema.receberLista("ana", lista("LEI-0001", 1));

        assertTrue(captura.registros.isEmpty());
    }

    @Test
    public void receberListaNaoEscreveNoSystemOut() {
        PrintStream original = System.out;
        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        System.setOut(new PrintStream(saida, true));
        try {
            sistema.receberLista("ana", lista("LEI-0001", 1));
            assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", lista("LEI-0001", 1)));
        } finally {
            System.setOut(original);
        }

        assertEquals("", saida.toString());
    }

    @Test
    public void mutarOMapaDepoisDeReceberNaoAlteraOLoteNemOPedido() {
        Map<String, Integer> itens = lista("LEI-0001", 2);
        sistema.receberLista("ana", itens);

        itens.put("LEI-0001", 999);
        itens.put("INV", -1);
        itens.clear();
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(Map.of("LEI-0001", 2), mercado.getUltimoLoteCotado());
        assertEquals(Map.of("LEI-0001", 2), resultado.getPedidos().get(0).getItens());
    }

    @Test
    public void variasThreadsComOMesmoCompradorSoUmaListaEAceita() throws Exception {
        int tentativas = 8;
        CountDownLatch largada = new CountDownLatch(1);
        AtomicInteger aceitas = new AtomicInteger();
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < tentativas; i++) {
            Thread t = new Thread(() -> {
                try {
                    largada.await();
                    sistema.receberLista("ana", lista("LEI-0001", 1));
                    aceitas.incrementAndGet();
                } catch (EntradaInvalidaException esperada) { // rejeitada como lista repetida
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            threads.add(t);
            t.start();
        }
        largada.countDown();
        for (Thread t : threads) {
            t.join(TimeUnit.SECONDS.toMillis(5));
        }

        assertEquals(1, aceitas.get());
    }
}