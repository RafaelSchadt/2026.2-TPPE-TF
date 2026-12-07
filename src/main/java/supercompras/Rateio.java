package supercompras;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// RN-07. BigInteger porque centavos x peso passa do limite de long com preço alto.
final class Rateio {

    private Rateio() {
    }

    static Map<String, BigInteger> repartir(BigInteger centavos, Map<String, BigInteger> pesos) {
        Map<String, BigInteger> partes = new TreeMap<>();
        if (pesos.isEmpty()) {
            return partes;
        }
        BigInteger somaDosPesos = BigInteger.ZERO;
        for (BigInteger peso : pesos.values()) {
            somaDosPesos = somaDosPesos.add(peso);
        }
        Map<String, BigInteger> restos = new HashMap<>();
        BigInteger distribuido = BigInteger.ZERO;
        for (Map.Entry<String, BigInteger> peso : pesos.entrySet()) {
            BigInteger[] divisao = centavos.multiply(peso.getValue()).divideAndRemainder(somaDosPesos);
            partes.put(peso.getKey(), divisao[0]);
            restos.put(peso.getKey(), divisao[1]);
            distribuido = distribuido.add(divisao[0]);
        }

        List<String> ordemDeDesempate = new ArrayList<>(pesos.keySet());
        ordemDeDesempate.sort(Comparator.comparing((String id) -> restos.get(id)).reversed()
                .thenComparing(Comparator.naturalOrder()));
        int sobra = centavos.subtract(distribuido).intValueExact();
        for (int i = 0; i < sobra; i++) {
            partes.merge(ordemDeDesempate.get(i), BigInteger.ONE, BigInteger::add);
        }

        assert partes.values().stream().reduce(BigInteger.ZERO, BigInteger::add).equals(centavos)
                : "rateio criou ou perdeu centavos";
        return partes;
    }
}
