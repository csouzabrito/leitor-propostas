package br.com.itsingular.propostas;

import java.util.Map;

/** Gera JSON a partir de Map, Iterable, números, booleanos e textos. */
final class Json {
    static String de(Object o) {
        StringBuilder sb = new StringBuilder();
        escrever(o, sb);
        return sb.toString();
    }

    private static void escrever(Object o, StringBuilder sb) {
        if (o == null || o instanceof Boolean || o instanceof Integer) sb.append(o);
        else if (o instanceof java.math.BigDecimal) sb.append(((java.math.BigDecimal) o).toPlainString());
        else if (o instanceof Map) {
            sb.append('{');
            String sep = "";
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                sb.append(sep);
                escrever(e.getKey().toString(), sb);
                sb.append(':');
                escrever(e.getValue(), sb);
                sep = ",";
            }
            sb.append('}');
        } else if (o instanceof Iterable) {
            sb.append('[');
            String sep = "";
            for (Object i : (Iterable<?>) o) { sb.append(sep); escrever(i, sb); sep = ","; }
            sb.append(']');
        } else {
            sb.append('"');
            for (char c : o.toString().toCharArray()) {
                if (c == '"' || c == '\\') sb.append('\\').append(c);
                else if (c < 32) sb.append(String.format("\\u%04x", (int) c));
                else sb.append(c);
            }
            sb.append('"');
        }
    }
}
