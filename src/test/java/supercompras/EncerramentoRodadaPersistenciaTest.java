package supercompras;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.Test;

// RN-10: encerramento da rodada e tratamento agregado de falhas de persistência.
public class EncerramentoRodadaPersistenciaTest {

    private static MercadoFalso mercado() {
        return MercadoFalso.precoUnico("Mercado", "5.00", "0.00");
    }

    private static SistemaCompras sistemaCom(PedidoRepositorio repo, Mercado... mercados) {
        return new SistemaCompras(List.of(mercados), repo);
    }

    @Test
    public void rodadaFelizPersisteTodosOsPedidosNoH2EmOrdemCrescente() throws SQLException {
        String url = "jdbc:h2:mem:rn10_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        try (Connection conexao = DriverManager.getConnection(url)) {
            PedidoRepositorioJdbc repo = new PedidoRepositorioJdbc(conexao);
            MercadoFalso mercado = MercadoFalso.precoUnico("Mercado H2", "5.00", "0.00");
            SistemaCompras sistema = sistemaCom(repo, mercado);

            sistema.receberLista("caio", Map.of("LEI-0001", 3));
            sistema.receberLista("ana", Map.of("LEI-0001", 1));
            sistema.receberLista("bia", Map.of("LEI-0001", 2));

            ResultadoRodada resultado = sistema.fecharRodada();

            assertEquals("Mercado H2", resultado.getMercadoVencedor());
            assertEquals("PROTO-Mercado H2", resultado.getProtocolo());
            assertEquals(List.of("ana", "bia", "caio"), compradoresDe(resultado.getPedidos()));

            assertEquals(1, repo.buscarPorComprador("ana").size());
            assertEquals(1, repo.buscarPorComprador("bia").size());
            assertEquals(1, repo.buscarPorComprador("caio").size());
        }
    }

    @Test
    public void fecharRodadaSemListasLancaIllegalStateException() {
        SistemaCompras sistema = sistemaCom(new RepositorioEmMemoria(), mercado());

        assertThrows(IllegalStateException.class, sistema::fecharRodada);
    }

    @Test
    public void fecharRodadaNovamenteAposRodadaBemSucedidaLancaIllegalStateException() {
        SistemaCompras sistema = sistemaCom(new RepositorioEmMemoria(), mercado());
        sistema.receberLista("ana", Map.of("LEI-0001", 1));

        sistema.fecharRodada();

        assertThrows(IllegalStateException.class, sistema::fecharRodada);
    }

    @Test
    public void falhaNoMeioNaoImpedeOsPedidosPosteriores() {
        RepositorioQueFalha repo = RepositorioQueFalha.falhandoParaCompradores("bia");
        SistemaCompras sistema = sistemaCom(repo, mercado());
        sistema.receberLista("caio", Map.of("LEI-0001", 1));
        sistema.receberLista("ana", Map.of("LEI-0001", 1));
        sistema.receberLista("bia", Map.of("LEI-0001", 1));

        assertThrows(PersistenciaException.class, sistema::fecharRodada);

        assertEquals(List.of("ana", "bia", "caio"), repo.getTentativas());
        assertEquals(List.of("ana", "caio"), repo.getCompradoresSalvos());
        assertEquals(1, repo.getFalhasLancadas().size());
    }

    @Test
    public void todosOsPedidosFalhamComNMaisUmSuprimidas() {
        RepositorioQueFalha repo = RepositorioQueFalha.falhandoSempre();
        SistemaCompras sistema = sistemaCom(repo, mercado());
        sistema.receberLista("ana", Map.of("LEI-0001", 1));
        sistema.receberLista("bia", Map.of("LEI-0001", 1));
        sistema.receberLista("caio", Map.of("LEI-0001", 1));

        PersistenciaException lancada = assertThrows(PersistenciaException.class, sistema::fecharRodada);

        assertEquals(3, repo.getTentativas().size());
        assertTrue(repo.getSalvos().isEmpty());
        assertEquals(2, lancada.getSuppressed().length);
    }

    @Test
    public void errorDoRepositorioNoMeioDoLoopPropagaEEncerraARodada() {
        RepositorioQueLancaError repo = new RepositorioQueLancaError(2);
        SistemaCompras sistema = sistemaCom(repo, mercado());
        sistema.receberLista("ana", Map.of("LEI-0001", 1));
        sistema.receberLista("bia", Map.of("LEI-0001", 1));
        sistema.receberLista("caio", Map.of("LEI-0001", 1));

        assertThrows(AssertionError.class, sistema::fecharRodada);

        assertEquals(List.of("ana", "bia"), repo.tentativas);
        assertThrows(IllegalStateException.class, sistema::fecharRodada);
    }

    @Test
    public void mensagemContemProtocoloEMercadoSemEntradaBruta() {
        MercadoFalso mercado = MercadoFalso.precoUnico("MercadoSeguro", "5.00", "0.00")
                .comProtocolo("PROTO-RN10");
        RepositorioQueFalha repo = RepositorioQueFalha.falhandoSempre();
        SistemaCompras sistema = sistemaCom(repo, mercado);
        sistema.receberLista("alice", Map.of("LEI-0001", 1));

        PersistenciaException lancada = assertThrows(PersistenciaException.class, sistema::fecharRodada);

        assertTrue(lancada.getMessage().contains("PROTO-RN10"));
        assertTrue(lancada.getMessage().contains("MercadoSeguro"));
        assertFalse(lancada.getMessage().contains("alice"));
        assertFalse(lancada.getMessage().contains("LEI-0001"));
    }

    @Test
    public void causaEhAPrimeiraFalhaEDemaisFicamSuprimidas() {
        RepositorioQueFalha repo = RepositorioQueFalha.falhandoSempre();
        SistemaCompras sistema = sistemaCom(repo, mercado());
        sistema.receberLista("ana", Map.of("LEI-0001", 1));
        sistema.receberLista("bia", Map.of("LEI-0001", 1));
        sistema.receberLista("caio", Map.of("LEI-0001", 1));

        PersistenciaException lancada = assertThrows(PersistenciaException.class, sistema::fecharRodada);
        List<RuntimeException> falhas = repo.getFalhasLancadas();

        assertEquals(3, falhas.size());
        assertSame(falhas.get(0), lancada.getCause());
        assertArrayEquals(falhas.subList(1, 3).toArray(), lancada.getSuppressed());
    }

    @Test
    public void rodadaEncerradaNaoPodeSerRetentadaAposFalhaDePersistencia() {
        RepositorioQueFalha repo = RepositorioQueFalha.falhandoSempre();
        SistemaCompras sistema = sistemaCom(repo, mercado());
        sistema.receberLista("ana", Map.of("LEI-0001", 1));

        assertThrows(PersistenciaException.class, sistema::fecharRodada);

        assertThrows(IllegalStateException.class, sistema::fecharRodada);
    }

    private static List<String> compradoresDe(List<Pedido> pedidos) {
        List<String> compradores = new ArrayList<>();
        for (Pedido pedido : pedidos) {
            compradores.add(pedido.getCompradorId());
        }
        return compradores;
    }

    private static final class RepositorioQueLancaError implements PedidoRepositorio {
        private final int chamadaQueFalha;
        private final List<String> tentativas = new ArrayList<>();

        RepositorioQueLancaError(int chamadaQueFalha) {
            this.chamadaQueFalha = chamadaQueFalha;
        }

        @Override
        public void salvar(Pedido pedido) {
            tentativas.add(pedido.getCompradorId());
            if (tentativas.size() == chamadaQueFalha) {
                throw new AssertionError("falha grave da JVM");
            }
        }

        @Override
        public List<Pedido> buscarPorComprador(String compradorId) {
            return List.of();
        }
    }
}
