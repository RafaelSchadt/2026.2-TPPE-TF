package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class CompradorIdTest {

    private static EntradaInvalidaException esperarInvalido(String entrada) {
        try {
            CompradorId.de(entrada);
            fail("Esperava EntradaInvalidaException para: " + entrada);
            return null;
        } catch (EntradaInvalidaException esperado) {
            return esperado;
        }
    }

    @Test
    public void aceitaIdentificadorComTamanhoMinimoDeTresCaracteres() {
        assertEquals("ana", CompradorId.de("ana").valor());
        assertEquals("a1b", CompradorId.de("a1b").valor());
        assertEquals("0_-", CompradorId.de("0_-").valor());
        assertEquals("9.a", CompradorId.de("9.a").valor());
    }

    @Test
    public void aceitaIdentificadorComTamanhoMaximoDeTrintaCaracteres() {
        String trintaLetras = "a" + "b".repeat(29);
        String trintaMisto = "9" + "a_.-0".repeat(5) + "1234";

        assertEquals(30, trintaLetras.length());
        assertEquals(30, trintaMisto.length());
        assertEquals(trintaLetras, CompradorId.de(trintaLetras).valor());
        assertEquals(trintaMisto, CompradorId.de(trintaMisto).valor());
    }

    @Test
    public void aceitaTodosCaracteresPermitidosAposOPrimeiro() {
        assertEquals("a_.-09z", CompradorId.de("a_.-09z").valor());
        assertEquals("0a.b_c-d", CompradorId.de("0a.b_c-d").valor());
        assertEquals("user.name_01-br", CompradorId.de("user.name_01-br").valor());
    }

    @Test
    public void implementaIgualdadeHashCodeEOrdenacaoPorValor() {
        CompradorId ana1 = CompradorId.de("ana");
        CompradorId ana2 = CompradorId.de("ana");
        CompradorId bia = CompradorId.de("bia");

        assertEquals(ana1, ana2);
        assertEquals(ana1.hashCode(), ana2.hashCode());
        assertTrue(ana1.compareTo(bia) < 0);
        assertTrue(bia.compareTo(ana1) > 0);
        assertEquals(0, ana1.compareTo(ana2));
        assertEquals("ana", ana1.toString());
    }

    @Test
    public void rejeitaNuloEVazio() {
        esperarInvalido(null);
        esperarInvalido("");
    }

    @Test
    public void rejeitaIdentificadorComMenosDeTresCaracteres() {
        esperarInvalido("a");
        esperarInvalido("ab");
        esperarInvalido("01");
    }

    @Test
    public void rejeitaIdentificadorComMaisDeTrintaCaracteres() {
        String trintaEUm = "a".repeat(31);
        assertEquals(31, trintaEUm.length());
        esperarInvalido(trintaEUm);
    }

    @Test
    public void rejeitaIdentificadorQueNaoComecaComLetraMinusculaOuDigito() {
        esperarInvalido("_ana");
        esperarInvalido(".ana");
        esperarInvalido("-ana");
    }

    @Test
    public void rejeitaLetrasMaiusculas() {
        esperarInvalido("Ana");
        esperarInvalido("ANA");
        esperarInvalido("aNa");
        esperarInvalido("anaB");
    }

    @Test
    public void rejeitaEspacosEmBranco() {
        esperarInvalido("   ");
        esperarInvalido(" ana");
        esperarInvalido("ana ");
        esperarInvalido("ana bia");
        esperarInvalido("ana\tbia");
    }

    @Test
    public void rejeitaAcentosEOutrosCaracteresUnicode() {
        esperarInvalido("jo\u00e3o");
        esperarInvalido("andr\u00e9");
        esperarInvalido("\u00e7ab");
        esperarInvalido("ana\u00e9");
    }

    @Test
    public void rejeitaDigitosELetrasDeOutrosAlfabetosUnicode() {
        esperarInvalido("ab\u0661");   // digito arabe-indico ١
        esperarInvalido("\u0661ab");   // digito arabe-indico no inicio
        esperarInvalido("ab\u0967");   // digito devanagari १
        esperarInvalido("ab\uff11");   // digito fullwidth １
        esperarInvalido("\uff41bc");   // letra minuscula fullwidth ａ
    }

    @Test
    public void rejeitaSimbolosEspeciais() {
        esperarInvalido("ana@123");
        esperarInvalido("ana/bia");
        esperarInvalido("ana:1");
        esperarInvalido("ana$1");
        esperarInvalido("ana#1");
    }

    @Test
    public void rejeitaQuebrasDeLinhaInclusiveNoFinal() {
        esperarInvalido("ana\n");
        esperarInvalido("ana\r\n");
        esperarInvalido("ana\r");
        esperarInvalido("\nana");
        esperarInvalido("ana\nbia");
    }

    @Test
    public void rejeitaTentativasDeSqlInjection() {
        esperarInvalido("' OR '1'='1");
        esperarInvalido("ana'; DROP TABLE pedido;--");
        esperarInvalido("ana'--");
        esperarInvalido("1 OR 1=1");
    }

    @Test
    public void mensagemDeExcecaoNaoContemValorRejeitado() {
        String[] entradasSensiveis = {
            "SEGREDO_123!",
            "' OR '1'='1",
            "ana\nLOG_INJECTION"
        };

        for (String entrada : entradasSensiveis) {
            EntradaInvalidaException ex = esperarInvalido(entrada);
            String mensagem = ex.getMessage();
            assertNotNull(mensagem);
            assertFalse(mensagem.isBlank());
            assertFalse("Mensagem nao pode conter entrada bruta", mensagem.contains(entrada));
            assertFalse("Mensagem nao pode conter quebra de linha", mensagem.contains("\n"));
            assertFalse("Mensagem nao pode vazar trecho da entrada", mensagem.contains("SEGREDO"));
            assertFalse("Mensagem nao pode vazar trecho de ataque", mensagem.contains("LOG_INJECTION"));
            assertFalse("Mensagem nao pode vazar payload SQL", mensagem.contains("OR"));
        }
    }

    @Test
    public void ehValidoRetornaTrueParaEntradasValidasEFalseParaInvalidas() {
        assertTrue(CompradorId.ehValido("ana"));
        assertTrue(CompradorId.ehValido("0_.-9"));
        assertTrue(CompradorId.ehValido("a" + "b".repeat(29)));

        assertFalse(CompradorId.ehValido(null));
        assertFalse(CompradorId.ehValido(""));
        assertFalse(CompradorId.ehValido("ab"));
        assertFalse(CompradorId.ehValido("a".repeat(31)));
        assertFalse(CompradorId.ehValido("_ana"));
        assertFalse(CompradorId.ehValido("Ana"));
        assertFalse(CompradorId.ehValido("ana\n"));
        assertFalse(CompradorId.ehValido("ab\u0661"));
        assertFalse(CompradorId.ehValido("' OR '1'='1"));
    }
}
