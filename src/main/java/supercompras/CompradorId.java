package supercompras;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Identificador validado de comprador (RN-01).
 * Atua como barricada de fronteira e tipo forte imutável para compradorId.
 */
final class CompradorId implements Comparable<CompradorId> {

    private static final Pattern PADRAO = Pattern.compile("[a-z0-9][a-z0-9_.-]{2,29}");
    private static final String MENSAGEM_INVALIDO = "Identificador de comprador invalido";

    private final String valor;

    private CompradorId(String valor) {
        assert ehValido(valor) : "Invariante violada: compradorId ja deveria estar validado";
        this.valor = valor;
    }

    static CompradorId de(String valor) {
        if (!ehValido(valor)) {
            throw new EntradaInvalidaException(MENSAGEM_INVALIDO);
        }
        return new CompradorId(valor);
    }

    static boolean ehValido(String valor) {
        return valor != null && PADRAO.matcher(valor).matches();
    }

    String valor() {
        return valor;
    }

    @Override
    public int compareTo(CompradorId outro) {
        Objects.requireNonNull(outro, "outro");
        return valor.compareTo(outro.valor);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof CompradorId outro)) {
            return false;
        }
        return valor.equals(outro.valor);
    }

    @Override
    public int hashCode() {
        return valor.hashCode();
    }

    @Override
    public String toString() {
        return valor;
    }
}
