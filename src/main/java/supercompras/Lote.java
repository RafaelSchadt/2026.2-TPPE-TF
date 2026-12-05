package supercompras;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

// RN-03. O mapa devolvido vai direto para mercados externos, por causa disso é imutável.
final class Lote {

    private Lote() {
    }

    static Map<String, Integer> consolidar(Collection<Map<String, Integer>> listas) {
        Map<String, Integer> lote = new TreeMap<>();
        for (Map<String, Integer> lista : listas) {
            for (Map.Entry<String, Integer> item : lista.entrySet()) {
                lote.merge(item.getKey(), item.getValue(), Integer::sum);
            }
        }
        return Collections.unmodifiableMap(lote);
    }
}
