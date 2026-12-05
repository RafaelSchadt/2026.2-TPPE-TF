package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class ListaComprasTest {

    private static EntradaInvalidaException esperarInvalida(
            Map<String, Integer> itens,
            LogSeguro.MotivoRejeicao motivoEsperado) {
        List<LogSeguro.MotivoRejeicao> motivos = new ArrayList<>();
        try {
            ListaCompras.de(itens, motivos::add);
            fail("Esperava EntradaInvalidaException");
            return null;
        } catch (EntradaInvalidaException esperado) {
            assertEquals(List.of(motivoEsperado), motivos);
            return esperado;
        }
    }

    @Test
    public void aceitaListaValidaComUmItemEQuantidadesNosLimites() {
        ListaCompras min = ListaCompras.de(Map.of("AAA-0000", 1));
        ListaCompras max = ListaCompras.de(Map.of("ZZZ-9999", 999));

        assertEquals(Map.of("AAA-0000", 1), min.itens());
        assertEquals(Map.of("ZZZ-9999", 999), max.itens());
    }

    @Test
    public void aceitaListaComVinteItensNoLimiteMaximo() {
        Map<String, Integer> vinteItens = new LinkedHashMap<>();
        for (int i = 1; i <= 20; i++) {
            vinteItens.put(String.format("SKU-%04d", i), i);
        }

        ListaCompras lista = ListaCompras.de(vinteItens);

        assertEquals(20, lista.itens().size());
        assertEquals(Integer.valueOf(1), lista.itens().get("SKU-0001"));
        assertEquals(Integer.valueOf(20), lista.itens().get("SKU-0020"));
    }

    @Test
    public void rejeitaMapaNulo() {
        esperarInvalida(null, LogSeguro.MotivoRejeicao.LISTA_NULA);
    }

    @Test
    public void rejeitaListaVazia() {
        esperarInvalida(Map.of(), LogSeguro.MotivoRejeicao.LISTA_FORA_DO_TAMANHO);
    }

    @Test
    public void rejeitaListaComMaisDeVinteItens() {
        Map<String, Integer> vinteEUm = new LinkedHashMap<>();
        for (int i = 1; i <= 21; i++) {
            vinteEUm.put(String.format("SKU-%04d", i), 1);
        }

        esperarInvalida(vinteEUm, LogSeguro.MotivoRejeicao.LISTA_FORA_DO_TAMANHO);
    }

    @Test
    public void rejeitaChaveSkuNula() {
        Map<String, Integer> itens = new HashMap<>();
        itens.put(null, 1);

        esperarInvalida(itens, LogSeguro.MotivoRejeicao.SKU_INVALIDO);
    }

    @Test
    public void rejeitaSkuForaDoFormatoAscii() {
        String[] skusInvalidos = {
            "",
            "lei-0001",
            "Lei-0001",
            "LE-0001",
            "LEIT-0001",
            "LEI-001",
            "LEI-00001",
            "LEI0001",
            "123-0001",
            "LEI-ABCD",
            "L\u00c9I-0001",
            "LEI-000\u0661",
            "\uff2cEI-0001",
            " LEI-0001",
            "LEI-0001 ",
            "LEI-0001\n",
            "LEI-0001\r\n",
            "' OR '1'='1"
        };

        for (String sku : skusInvalidos) {
            esperarInvalida(Map.of(sku, 1), LogSeguro.MotivoRejeicao.SKU_INVALIDO);
        }
    }

    @Test
    public void rejeitaQuantidadeNulaOuForaDoIntervalo() {
        Map<String, Integer> comValorNulo = new HashMap<>();
        comValorNulo.put("LEI-0001", null);

        esperarInvalida(comValorNulo, LogSeguro.MotivoRejeicao.QUANTIDADE_INVALIDA);
        esperarInvalida(Map.of("LEI-0001", 0), LogSeguro.MotivoRejeicao.QUANTIDADE_INVALIDA);
        esperarInvalida(Map.of("LEI-0001", -5), LogSeguro.MotivoRejeicao.QUANTIDADE_INVALIDA);
        esperarInvalida(Map.of("LEI-0001", 1000), LogSeguro.MotivoRejeicao.QUANTIDADE_INVALIDA);
    }

    @Test
    public void mensagemDeExcecaoNaoVazaSkuRejeitado() {
        String[] skusSensiveis = {
            "SEGREDO-9999!",
            "LEI-0001\nINJECAO",
            "' OR '1'='1"
        };

        for (String sku : skusSensiveis) {
            EntradaInvalidaException ex = esperarInvalida(Map.of(sku, 1), LogSeguro.MotivoRejeicao.SKU_INVALIDO);
            String mensagem = ex.getMessage();
            assertNotNull(mensagem);
            assertFalse(mensagem.isBlank());
            assertFalse("Mensagem nao pode conter o SKU bruto", mensagem.contains(sku));
            assertFalse("Mensagem nao pode conter quebra de linha", mensagem.contains("\n"));
            assertFalse("Mensagem nao pode vazar trecho do SKU", mensagem.contains("SEGREDO"));
            assertFalse("Mensagem nao pode vazar texto injetado", mensagem.contains("INJECAO"));
        }
    }

    @Test
    public void alterarMapaOriginalDepoisDaCriacaoNaoAlteraListaGuardada() {
        Map<String, Integer> original = new HashMap<>();
        original.put("LEI-0001", 2);

        ListaCompras lista = ListaCompras.de(original);
        original.put("LEI-0001", 999);
        original.put("invalido", -1);
        original.clear();

        assertEquals(Map.of("LEI-0001", 2), lista.itens());
    }

    @Test
    public void mapaDevolvidoPorItensEhImutavel() {
        Map<String, Integer> original = new HashMap<>();
        original.put("LEI-0001", 2);
        ListaCompras lista = ListaCompras.de(original);

        try {
            lista.itens().put("ARR-0002", 1);
            fail("Esperava UnsupportedOperationException ao alterar itens()");
        } catch (UnsupportedOperationException esperado) {
            // esperado
        }

        try {
            lista.itens().clear();
            fail("Esperava UnsupportedOperationException ao limpar itens()");
        } catch (UnsupportedOperationException esperado) {
            // esperado
        }
    }

    @Test
    public void rejeitaMapaMaliciosoQueMenteNoSizeComMaisDeVinteEntradas() {
        Map<String, Integer> mapaMentiroso = new AbstractMap<>() {
            @Override
            public int size() {
                return 1;
            }

            @Override
            public Set<Entry<String, Integer>> entrySet() {
                Set<Entry<String, Integer>> entradas = new LinkedHashSet<>();
                for (int i = 1; i <= 21; i++) {
                    entradas.add(new SimpleImmutableEntry<>(String.format("SKU-%04d", i), 1));
                }
                return entradas;
            }
        };

        esperarInvalida(mapaMentiroso, LogSeguro.MotivoRejeicao.LISTA_FORA_DO_TAMANHO);
    }

    @Test
    public void rejeitaMapaMaliciosoQueMenteNoSizeQuandoEstaVazio() {
        Map<String, Integer> mapaMentirosoVazio = new AbstractMap<>() {
            @Override
            public int size() {
                return 1;
            }

            @Override
            public Set<Entry<String, Integer>> entrySet() {
                return Collections.emptySet();
            }
        };

        esperarInvalida(mapaMentirosoVazio, LogSeguro.MotivoRejeicao.LISTA_FORA_DO_TAMANHO);
    }

    @Test
    public void mapaMaliciosoQueMudaValorNaSegundaLeituraNaoBurlaValidacao() {
        Map<String, Integer> mapaToctou = new AbstractMap<>() {
            private int leituras;

            @Override
            public Set<Entry<String, Integer>> entrySet() {
                Entry<String, Integer> entradaHostil = new Entry<>() {
                    @Override
                    public String getKey() {
                        return "LEI-0001";
                    }

                    @Override
                    public Integer getValue() {
                        leituras++;
                        return leituras == 1 ? 2 : -999;
                    }

                    @Override
                    public Integer setValue(Integer value) {
                        throw new UnsupportedOperationException();
                    }
                };
                return Collections.singleton(entradaHostil);
            }
        };

        ListaCompras lista = ListaCompras.de(mapaToctou);

        assertEquals(Map.of("LEI-0001", 2), lista.itens());
        assertEquals(Integer.valueOf(2), lista.itens().get("LEI-0001"));
    }

    @Test
    public void rejeitaMapaMaliciosoComEntradaNulaNoEntrySet() {
        Map<String, Integer> mapaComEntradaNula = new AbstractMap<>() {
            @Override
            public int size() {
                return 1;
            }

            @Override
            public Set<Entry<String, Integer>> entrySet() {
                return Collections.singleton(null);
            }
        };

        esperarInvalida(mapaComEntradaNula, LogSeguro.MotivoRejeicao.SKU_INVALIDO);
    }
}
