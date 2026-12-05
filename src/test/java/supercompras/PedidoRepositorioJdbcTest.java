package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class PedidoRepositorioJdbcTest {

    private Connection conexaoReal;
    private ConexaoEspia espia;
    private PedidoRepositorioJdbc repositorio;

    @Before
    public void configurar() throws SQLException {
        String url = "jdbc:h2:mem:repo_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        conexaoReal = DriverManager.getConnection(url);
        espia = new ConexaoEspia(conexaoReal);
        repositorio = new PedidoRepositorioJdbc(espia.conexao());
    }

    @After
    public void encerrar() throws SQLException {
        if (conexaoReal != null && !conexaoReal.isClosed()) {
            conexaoReal.close();
        }
    }

    @Test
    public void construtor_criaEsquemaFechaStatementENaoFechaConexao() throws SQLException {
        assertFalse(conexaoReal.isClosed());
        assertEquals(0, espia.getChamadasCloseConexao());
        assertTrue(espia.todosStatementsFechados());
    }

    @Test
    public void construtor_falhaSqlLancaPersistenciaExceptionComCausa() throws SQLException {
        ConexaoEspia espiaComFalha = new ConexaoEspia(conexaoReal);
        espiaComFalha.falharNoCreateStatement();

        try {
            new PedidoRepositorioJdbc(espiaComFalha.conexao());
            fail("Esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
            assertFalse(conexaoReal.isClosed());
            assertEquals(0, espiaComFalha.getChamadasCloseConexao());
        }
    }

    @Test
    public void salvarEBuscarPorComprador_retornaEscalaDoisEColecoesImutaveis() throws SQLException {
        Pedido pedido = PedidosDeTeste.pedidoCom(
                "ana",
                Map.of("LEI-0001", 2, "ARR-0002", 1),
                Map.of("LEI-0001", new BigDecimal("6"), "ARR-0002", new BigDecimal("4.5")));
        pedido.setSubtotal(new BigDecimal("10.5"));
        pedido.setFrete(new BigDecimal("2"));
        pedido.setTotal(new BigDecimal("12.5"));

        repositorio.salvar(pedido);
        assertTrue(conexaoReal.getAutoCommit());

        List<Pedido> encontrados = repositorio.buscarPorComprador("ana");
        assertEquals(1, encontrados.size());
        Pedido salvo = encontrados.get(0);
        assertEquals(new BigDecimal("10.50"), salvo.getSubtotal());
        assertEquals(new BigDecimal("2.00"), salvo.getFrete());
        assertEquals(new BigDecimal("12.50"), salvo.getTotal());
        assertEquals(2, salvo.getSubtotal().scale());
        assertEquals(2, salvo.getFrete().scale());
        assertEquals(2, salvo.getTotal().scale());
        assertEquals(new BigDecimal("6.00"), salvo.getValoresPorSku().get("LEI-0001"));
        assertEquals(new BigDecimal("4.50"), salvo.getValoresPorSku().get("ARR-0002"));
        assertEquals(2, salvo.getValoresPorSku().get("LEI-0001").scale());
        assertEquals(2, salvo.getValoresPorSku().get("ARR-0002").scale());

        assertImutavel(() -> encontrados.clear());
        assertImutavel(() -> salvo.getItens().put("EXT-0001", 1));
        assertImutavel(() -> salvo.getValoresPorSku().put("EXT-0001", new BigDecimal("1.00")));

        assertTrue(espia.todosStatementsFechados());
        assertTrue(espia.todosResultSetsFechados());
        assertEquals(0, espia.getChamadasCloseConexao());
        assertFalse(conexaoReal.isClosed());
    }

    @Test
    public void salvarEBuscarPorComprador_preservaDadosLiteraisComAspasPontoEVirgulaESql() {
        String mercadoHostil = "Mercado D'Agua; DROP TABLE pedido; --";
        String protocoloHostil = "PROTO'1; DELETE FROM pedido; --";

        Pedido pedido = PedidosDeTeste.pedidoCom(
                "ana",
                Map.of("LEI-0001", 3),
                Map.of("LEI-0001", new BigDecimal("15.00")));
        pedido.setId(protocoloHostil + "-ana");
        pedido.setMercado(mercadoHostil);
        pedido.setProtocolo(protocoloHostil);

        repositorio.salvar(pedido);
        repositorio.salvar(PedidosDeTeste.pedidoDe("bia"));

        List<Pedido> encontrados = repositorio.buscarPorComprador("ana");
        assertEquals(1, encontrados.size());
        assertEquals(mercadoHostil, encontrados.get(0).getMercado());
        assertEquals(protocoloHostil, encontrados.get(0).getProtocolo());
        assertEquals(Map.of("LEI-0001", 3), encontrados.get(0).getItens());
        assertEquals(1, repositorio.buscarPorComprador("bia").size());
    }

    @Test
    public void buscarPorComprador_idInvalidoOuSqlInjectionLancaEntradaInvalidaESemVazarDados() {
        repositorio.salvar(PedidosDeTeste.pedidoDe("ana"));
        repositorio.salvar(PedidosDeTeste.pedidoDe("bia"));

        String[] entradasInvalidas = {
            null,
            "",
            "ab",
            "ANA",
            "' OR '1'='1",
            "ana'; DROP TABLE pedido; --"
        };

        for (String entrada : entradasInvalidas) {
            try {
                repositorio.buscarPorComprador(entrada);
                fail("Esperava EntradaInvalidaException para: " + entrada);
            } catch (EntradaInvalidaException e) {
                if (entrada != null && !entrada.isEmpty()) {
                    assertFalse(e.getMessage().contains(entrada));
                }
            }
        }

        assertEquals(1, repositorio.buscarPorComprador("ana").size());
        assertEquals(1, repositorio.buscarPorComprador("bia").size());
    }

    @Test
    public void buscarPorComprador_idValidoSemPedidosRetornaListaVaziaImutavel() {
        List<Pedido> encontrados = repositorio.buscarPorComprador("carlos");

        assertNotNull(encontrados);
        assertTrue(encontrados.isEmpty());
        assertImutavel(() -> encontrados.add(PedidosDeTeste.pedidoDe("carlos")));
    }

    @Test
    public void salvar_idDuplicadoLancaPersistenciaExceptionComCausaERestauraAutoCommit() throws SQLException {
        Pedido pedido = PedidosDeTeste.pedidoDe("ana");
        repositorio.salvar(pedido);

        try {
            repositorio.salvar(pedido);
            fail("Esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
            assertTrue(conexaoReal.getAutoCommit());
            assertFalse(conexaoReal.isClosed());
            assertEquals(0, espia.getChamadasCloseConexao());
            assertTrue(espia.todosStatementsFechados());
        }

        assertEquals(1, repositorio.buscarPorComprador("ana").size());
    }

    @Test
    public void salvar_falhaAoInserirItemFazRollbackSemDeixarPedidoOrfao() throws SQLException {
        Pedido pedido = PedidosDeTeste.pedidoCom(
                "ana",
                Map.of("LEI-0001", 2),
                Map.of("LEI-0001", new BigDecimal("10.00")));
        espia.falharNoExecuteUpdateNaChamada(2);

        try {
            repositorio.salvar(pedido);
            fail("Esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
            assertEquals(1, espia.getChamadasRollback());
            assertTrue(conexaoReal.getAutoCommit());
            assertFalse(conexaoReal.isClosed());
            assertEquals(0, espia.getChamadasCloseConexao());
            assertTrue(espia.todosStatementsFechados());
        }

        assertTrue(repositorio.buscarPorComprador("ana").isEmpty());
    }

    @Test
    public void salvar_falhaNoCommitFazRollbackERestauraAutoCommit() throws SQLException {
        Pedido pedido = PedidosDeTeste.pedidoCom(
                "ana",
                Map.of("LEI-0001", 1),
                Map.of("LEI-0001", new BigDecimal("10.00")));
        espia.falharNoCommit();

        try {
            repositorio.salvar(pedido);
            fail("Esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
            assertEquals(1, espia.getChamadasCommit());
            assertEquals(1, espia.getChamadasRollback());
            assertTrue(conexaoReal.getAutoCommit());
            assertFalse(conexaoReal.isClosed());
            assertEquals(0, espia.getChamadasCloseConexao());
            assertTrue(espia.todosStatementsFechados());
        }

        assertTrue(repositorio.buscarPorComprador("ana").isEmpty());
    }

    @Test
    public void salvar_preservaAutoCommitFalseAposSucesso() throws SQLException {
        conexaoReal.setAutoCommit(false);
        Pedido pedido = PedidosDeTeste.pedidoCom(
                "ana",
                Map.of("LEI-0001", 1),
                Map.of("LEI-0001", new BigDecimal("10.00")));

        repositorio.salvar(pedido);

        assertFalse(conexaoReal.getAutoCommit());
        assertFalse(conexaoReal.isClosed());
        assertEquals(0, espia.getChamadasCloseConexao());
        assertEquals(1, repositorio.buscarPorComprador("ana").size());
    }

    @Test
    public void salvar_preservaAutoCommitFalseAposFalha() throws SQLException {
        conexaoReal.setAutoCommit(false);
        Pedido pedido = PedidosDeTeste.pedidoCom(
                "ana",
                Map.of("LEI-0001", 1),
                Map.of("LEI-0001", new BigDecimal("10.00")));
        espia.falharNoExecuteUpdateNaChamada(2);

        try {
            repositorio.salvar(pedido);
            fail("Esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
            assertEquals(1, espia.getChamadasRollback());
            assertFalse(conexaoReal.getAutoCommit());
            assertFalse(conexaoReal.isClosed());
            assertEquals(0, espia.getChamadasCloseConexao());
            assertTrue(espia.todosStatementsFechados());
        }

        assertTrue(repositorio.buscarPorComprador("ana").isEmpty());
    }

    @Test
    public void buscarPorComprador_fechaResultSetEPreparedStatementMesmoComExcecaoNaLeitura() throws SQLException {
        Pedido pedido = PedidosDeTeste.pedidoCom(
                "ana",
                Map.of("LEI-0001", 2),
                Map.of("LEI-0001", new BigDecimal("10.00")));
        repositorio.salvar(pedido);
        espia.falharNoNextNaChamada(2);

        try {
            repositorio.buscarPorComprador("ana");
            fail("Esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
            assertTrue(espia.todosResultSetsFechados());
            assertTrue(espia.todosStatementsFechados());
            assertFalse(conexaoReal.isClosed());
            assertEquals(0, espia.getChamadasCloseConexao());
        }
    }

    private static void assertImutavel(Runnable acao) {
        try {
            acao.run();
            fail("Esperava UnsupportedOperationException");
        } catch (UnsupportedOperationException esperado) {
            assertNotNull(esperado);
        }
    }
}