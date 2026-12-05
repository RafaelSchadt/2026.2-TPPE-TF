package supercompras;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class PedidoRepositorioJdbc implements PedidoRepositorio {

    private static final int ESCALA_MONETARIA = 2;

    private static final String SQL_CRIAR_TABELA_PEDIDO =
            "CREATE TABLE IF NOT EXISTS pedido ("
                    + "id VARCHAR(1000) PRIMARY KEY, "
                    + "comprador_id VARCHAR(100) NOT NULL, "
                    + "mercado VARCHAR(1000) NOT NULL, "
                    + "protocolo VARCHAR(1000) NOT NULL, "
                    + "subtotal DECIMAL(19, 2) NOT NULL, "
                    + "frete DECIMAL(19, 2) NOT NULL, "
                    + "total DECIMAL(19, 2) NOT NULL)";

    private static final String SQL_CRIAR_TABELA_PEDIDO_ITEM =
            "CREATE TABLE IF NOT EXISTS pedido_item ("
                    + "pedido_id VARCHAR(1000) NOT NULL, "
                    + "sku VARCHAR(50) NOT NULL, "
                    + "quantidade INT NOT NULL, "
                    + "valor DECIMAL(19, 2) NOT NULL, "
                    + "PRIMARY KEY (pedido_id, sku), "
                    + "FOREIGN KEY (pedido_id) REFERENCES pedido(id))";

    private static final String SQL_INSERIR_PEDIDO =
            "INSERT INTO pedido (id, comprador_id, mercado, protocolo, subtotal, frete, total) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)";

    private static final String SQL_INSERIR_ITEM =
            "INSERT INTO pedido_item (pedido_id, sku, quantidade, valor) VALUES (?, ?, ?, ?)";

    private static final String SQL_BUSCAR_PEDIDOS =
            "SELECT id, comprador_id, mercado, protocolo, subtotal, frete, total "
                    + "FROM pedido WHERE comprador_id = ?";

    private static final String SQL_BUSCAR_ITENS =
            "SELECT sku, quantidade, valor FROM pedido_item WHERE pedido_id = ?";

    private final Connection conexao;

    public PedidoRepositorioJdbc(Connection conexao) {
        this.conexao = Objects.requireNonNull(conexao, "conexao");
        criarEsquema();
    }

    @Override
    public void salvar(Pedido pedido) {
        Objects.requireNonNull(pedido, "pedido");
        boolean autoCommitOriginal = consultarAutoCommit();
        boolean alterouAutoCommit = false;
        Throwable falhaPrincipal = null;
        try {
            if (autoCommitOriginal) {
                conexao.setAutoCommit(false);
                alterouAutoCommit = true;
            }
            inserirPedido(pedido);
            inserirItens(pedido);
            conexao.commit();
        } catch (SQLException e) {
            PersistenciaException erro = new PersistenciaException("Falha ao salvar pedido no banco", e);
            falhaPrincipal = erro;
            executarRollback(erro);
            throw erro;
        } catch (RuntimeException | Error e) {
            falhaPrincipal = e;
            executarRollback(e);
            throw e;
        } finally {
            if (alterouAutoCommit) {
                restaurarAutoCommit(autoCommitOriginal, falhaPrincipal);
            }
        }
    }

    @Override
    public List<Pedido> buscarPorComprador(String compradorId) {
        String compradorValidado = CompradorId.de(compradorId).valor();
        List<Pedido> pedidos = new ArrayList<>();
        try (PreparedStatement ps = conexao.prepareStatement(SQL_BUSCAR_PEDIDOS)) {
            ps.setString(1, compradorValidado);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    pedidos.add(reconstruirPedido(rs));
                }
            }
        } catch (SQLException e) {
            throw new PersistenciaException("Falha ao buscar pedidos do comprador", e);
        }
        return List.copyOf(pedidos);
    }

    private void criarEsquema() {
        try (Statement statement = conexao.createStatement()) {
            statement.execute(SQL_CRIAR_TABELA_PEDIDO);
            statement.execute(SQL_CRIAR_TABELA_PEDIDO_ITEM);
        } catch (SQLException e) {
            throw new PersistenciaException("Falha ao criar esquema do repositorio de pedidos", e);
        }
    }

    private boolean consultarAutoCommit() {
        try {
            return conexao.getAutoCommit();
        } catch (SQLException e) {
            throw new PersistenciaException("Falha ao consultar modo autocommit da conexao", e);
        }
    }

    private void inserirPedido(Pedido pedido) throws SQLException {
        try (PreparedStatement ps = conexao.prepareStatement(SQL_INSERIR_PEDIDO)) {
            ps.setString(1, pedido.getId());
            ps.setString(2, pedido.getCompradorId());
            ps.setString(3, pedido.getMercado());
            ps.setString(4, pedido.getProtocolo());
            ps.setBigDecimal(5, normalizarEscala(pedido.getSubtotal()));
            ps.setBigDecimal(6, normalizarEscala(pedido.getFrete()));
            ps.setBigDecimal(7, normalizarEscala(pedido.getTotal()));
            ps.executeUpdate();
        }
    }

    private void inserirItens(Pedido pedido) throws SQLException {
        Map<String, Integer> itens = pedido.getItens();
        if (itens == null || itens.isEmpty()) {
            return;
        }
        Map<String, BigDecimal> valoresPorSku = pedido.getValoresPorSku();
        try (PreparedStatement ps = conexao.prepareStatement(SQL_INSERIR_ITEM)) {
            for (Map.Entry<String, Integer> entrada : itens.entrySet()) {
                String sku = entrada.getKey();
                BigDecimal valor = valoresPorSku == null ? null : valoresPorSku.get(sku);
                ps.setString(1, pedido.getId());
                ps.setString(2, sku);
                ps.setInt(3, entrada.getValue());
                ps.setBigDecimal(4, normalizarEscala(valor));
                ps.executeUpdate();
            }
        }
    }

    private Pedido reconstruirPedido(ResultSet rs) throws SQLException {
        String pedidoId = rs.getString("id");
        Map<String, Integer> itens = new LinkedHashMap<>();
        Map<String, BigDecimal> valoresPorSku = new LinkedHashMap<>();
        carregarItens(pedidoId, itens, valoresPorSku);

        Pedido pedido = new Pedido();
        pedido.setId(pedidoId);
        pedido.setCompradorId(rs.getString("comprador_id"));
        pedido.setMercado(rs.getString("mercado"));
        pedido.setProtocolo(rs.getString("protocolo"));
        pedido.setSubtotal(normalizarEscala(rs.getBigDecimal("subtotal")));
        pedido.setFrete(normalizarEscala(rs.getBigDecimal("frete")));
        pedido.setTotal(normalizarEscala(rs.getBigDecimal("total")));
        pedido.setItens(Map.copyOf(itens));
        pedido.setValoresPorSku(Map.copyOf(valoresPorSku));
        return pedido;
    }

    private void carregarItens(String pedidoId, Map<String, Integer> itens,
            Map<String, BigDecimal> valoresPorSku) throws SQLException {
        try (PreparedStatement ps = conexao.prepareStatement(SQL_BUSCAR_ITENS)) {
            ps.setString(1, pedidoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String sku = rs.getString("sku");
                    itens.put(sku, rs.getInt("quantidade"));
                    valoresPorSku.put(sku, normalizarEscala(rs.getBigDecimal("valor")));
                }
            }
        }
    }

    private void executarRollback(Throwable falhaPrincipal) {
        try {
            conexao.rollback();
        } catch (SQLException erroRollback) {
            falhaPrincipal.addSuppressed(erroRollback);
        }
    }

    private void restaurarAutoCommit(boolean autoCommitOriginal, Throwable falhaPrincipal) {
        try {
            conexao.setAutoCommit(autoCommitOriginal);
        } catch (SQLException erroRestauracao) {
            if (falhaPrincipal != null) {
                falhaPrincipal.addSuppressed(erroRestauracao);
            } else {
                throw new PersistenciaException("Falha ao restaurar autocommit da conexao", erroRestauracao);
            }
        }
    }

    private static BigDecimal normalizarEscala(BigDecimal valor) {
        return valor == null ? null : valor.setScale(ESCALA_MONETARIA, RoundingMode.HALF_EVEN);
    }
}