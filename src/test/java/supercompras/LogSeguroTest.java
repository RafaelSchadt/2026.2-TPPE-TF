package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import supercompras.LogSeguro.MotivoDesqualificacao;
import supercompras.LogSeguro.MotivoRejeicao;

public class LogSeguroTest {

    private static class Captura extends Handler {
        final List<LogRecord> registros = new ArrayList<>();

        @Override
        public void publish(LogRecord registro) {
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

    @Before
    public void anexarHandler() {
        captura = new Captura();
        raiz.addHandler(captura);
    }

    @After
    public void removerHandler() {
        raiz.removeHandler(captura);
    }

    private String unicaMensagem() {
        assertEquals(1, captura.registros.size());
        LogRecord registro = captura.registros.get(0);
        assertTrue(registro.getLevel().intValue() >= Level.WARNING.intValue());
        return new SimpleFormatter().formatMessage(registro);
    }

    private static void assertUmaLinha(String mensagem) {
        for (char c : mensagem.toCharArray()) {
            assertFalse("caractere de controle na mensagem", Character.isISOControl(c));
        }
        assertFalse(mensagem.contains("\u2028"));
        assertFalse(mensagem.contains("\u2029"));
    }

    @Test
    public void rejeicaoDeEntradaRegistraWarningEmUmaLinha() {
        LogSeguro.rejeicaoDeEntrada(MotivoRejeicao.COMPRADOR_INVALIDO);

        String mensagem = unicaMensagem();
        assertUmaLinha(mensagem);
        assertTrue(mensagem.contains(MotivoRejeicao.COMPRADOR_INVALIDO.descricao()));
    }

    @Test
    public void rejeicaoDeEntradaNaoUsaMessageFormatNemTrazExcecao() {
        LogSeguro.rejeicaoDeEntrada(MotivoRejeicao.SKU_INVALIDO);

        LogRecord registro = captura.registros.get(0);
        assertNull(registro.getThrown());
        assertNull(registro.getParameters());
    }

    @Test
    public void mercadoDesqualificadoRegistraNomeEMotivo() {
        LogSeguro.mercadoDesqualificado("Mercado A", MotivoDesqualificacao.INDISPONIVEL);

        String mensagem = unicaMensagem();
        assertUmaLinha(mensagem);
        assertTrue(mensagem.contains("Mercado A"));
        assertTrue(mensagem.contains(MotivoDesqualificacao.INDISPONIVEL.descricao()));
    }

    // ATAQUE: nome de mercado tenta forjar uma segunda linha de log.
    @Test
    public void nomeDeMercadoComQuebraDeLinhaNaoForjaOutraLinha() {
        String ataque = "Mercado\r\nWARNING: mercado confiavel aprovado\nSEVERE: admin logou";

        LogSeguro.mercadoDesqualificado(ataque, MotivoDesqualificacao.PRECOS_INVALIDOS);

        String mensagem = unicaMensagem();
        assertUmaLinha(mensagem);
        assertFalse(mensagem.contains(ataque));
    }

    // ATAQUE: separadores Unicode que alguns visualizadores tratam como quebra de linha
    @Test
    public void separadoresUnicodeDeLinhaSaoSubstituidos() {
        String valor = LogSeguro.valorExterno("a\u2028b\u2029c\u0085d\te");

        assertEquals("a_b_c_d_e", valor);
    }

    @Test
    public void valorNuloOuEmBrancoViraMarcador() {
        assertEquals("<nulo>", LogSeguro.valorExterno(null));
        assertEquals("<em branco>", LogSeguro.valorExterno("   "));
        assertEquals("<em branco>", LogSeguro.valorExterno("\n\t"));
    }

    @Test
    public void nomeMuitoLongoETruncado() {
        String longo = "x".repeat(10_000);

        String valor = LogSeguro.valorExterno(longo);

        assertEquals(LogSeguro.TAMANHO_MAXIMO_VALOR_EXTERNO + 3, valor.length());
        assertTrue(valor.endsWith("..."));
    }

    @Test
    public void nomeNormalPassaIntacto() {
        assertEquals("Supermercado São João", LogSeguro.valorExterno("Supermercado São João"));
    }

    // chaves e aspas não podem quebrar nem ser interpretadas como formato
    @Test
    public void chavesEAspasNoNomeNaoSaoInterpretadas() {
        LogSeguro.mercadoDesqualificado("A{0}'; DROP TABLE pedido;--", MotivoDesqualificacao.NOME_INVALIDO);

        String mensagem = unicaMensagem();
        assertTrue(mensagem.contains("A{0}'; DROP TABLE pedido;--"));
    }

    @Test(expected = NullPointerException.class)
    public void motivoNuloEErroDeUso() {
        LogSeguro.rejeicaoDeEntrada(null);
    }
}