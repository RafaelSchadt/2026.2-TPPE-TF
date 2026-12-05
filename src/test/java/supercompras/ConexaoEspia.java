package supercompras;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

final class ConexaoEspia {

    private final Connection conexaoProxy;
    private final List<Statement> statements = new ArrayList<>();
    private final List<ResultSet> resultSets = new ArrayList<>();

    private boolean falharNoCreateStatement;
    private boolean falharNoCommit;
    private int falharNoExecuteUpdateNaChamada;
    private int falharNoNextNaChamada;

    private int chamadasCloseConexao;
    private int chamadasCommit;
    private int chamadasRollback;
    private int chamadasExecuteUpdate;
    private int chamadasNext;

    ConexaoEspia(Connection conexaoReal) {
        this.conexaoProxy = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[] { Connection.class },
                (proxy, method, args) -> interceptarConexao(conexaoReal, method, args));
    }

    Connection conexao() {
        return conexaoProxy;
    }

    void falharNoCreateStatement() {
        this.falharNoCreateStatement = true;
    }

    void falharNoCommit() {
        this.falharNoCommit = true;
    }

    void falharNoExecuteUpdateNaChamada(int numeroDaChamada) {
        this.chamadasExecuteUpdate = 0;
        this.falharNoExecuteUpdateNaChamada = numeroDaChamada;
    }

    void falharNoNextNaChamada(int numeroDaChamada) {
        this.chamadasNext = 0;
        this.falharNoNextNaChamada = numeroDaChamada;
    }

    int getChamadasCloseConexao() {
        return chamadasCloseConexao;
    }

    int getChamadasCommit() {
        return chamadasCommit;
    }

    int getChamadasRollback() {
        return chamadasRollback;
    }

    boolean todosStatementsFechados() throws SQLException {
        if (statements.isEmpty()) {
            return false;
        }
        for (Statement statement : statements) {
            if (!statement.isClosed()) {
                return false;
            }
        }
        return true;
    }

    boolean todosResultSetsFechados() throws SQLException {
        if (resultSets.isEmpty()) {
            return false;
        }
        for (ResultSet rs : resultSets) {
            if (!rs.isClosed()) {
                return false;
            }
        }
        return true;
    }

    private Object interceptarConexao(Connection real, Method method, Object[] args) throws Throwable {
        String nome = method.getName();
        if ("close".equals(nome)) {
            chamadasCloseConexao++;
        } else if ("commit".equals(nome)) {
            chamadasCommit++;
            if (falharNoCommit) {
                throw new SQLException("falha simulada no commit");
            }
        } else if ("rollback".equals(nome)) {
            chamadasRollback++;
        } else if ("createStatement".equals(nome)) {
            if (falharNoCreateStatement) {
                throw new SQLException("falha simulada ao criar statement");
            }
            Statement statementReal = (Statement) invocar(real, method, args);
            statements.add(statementReal);
            return statementReal;
        } else if ("prepareStatement".equals(nome)) {
            PreparedStatement psReal = (PreparedStatement) invocar(real, method, args);
            statements.add(psReal);
            return envolverPreparedStatement(psReal);
        }
        return invocar(real, method, args);
    }

    private PreparedStatement envolverPreparedStatement(PreparedStatement psReal) {
        return (PreparedStatement) Proxy.newProxyInstance(
                PreparedStatement.class.getClassLoader(),
                new Class<?>[] { PreparedStatement.class },
                (proxy, method, args) -> {
                    String nome = method.getName();
                    if ("executeUpdate".equals(nome)) {
                        chamadasExecuteUpdate++;
                        if (falharNoExecuteUpdateNaChamada > 0
                                && chamadasExecuteUpdate == falharNoExecuteUpdateNaChamada) {
                            throw new SQLException("falha simulada no executeUpdate");
                        }
                    } else if ("executeQuery".equals(nome)) {
                        ResultSet rsReal = (ResultSet) invocar(psReal, method, args);
                        resultSets.add(rsReal);
                        return envolverResultSet(rsReal);
                    }
                    return invocar(psReal, method, args);
                });
    }

    private ResultSet envolverResultSet(ResultSet rsReal) {
        return (ResultSet) Proxy.newProxyInstance(
                ResultSet.class.getClassLoader(),
                new Class<?>[] { ResultSet.class },
                (proxy, method, args) -> {
                    if ("next".equals(method.getName())) {
                        chamadasNext++;
                        if (falharNoNextNaChamada > 0 && chamadasNext == falharNoNextNaChamada) {
                            throw new SQLException("falha simulada na leitura do ResultSet");
                        }
                    }
                    return invocar(rsReal, method, args);
                });
    }

    private static Object invocar(Object alvo, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(alvo, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }
}