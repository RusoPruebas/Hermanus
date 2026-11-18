package es.hermanus.censo.importacion;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import es.hermanus.censo.importacion.NormalizadorFila.Incidencia;

/** JSON mínimo para las columnas jsonb del staging (objetos planos de texto). */
final class Json {

    private Json() {
    }

    static String objeto(Map<String, String> valores) {
        return valores.entrySet().stream()
                .map(e -> texto(e.getKey()) + ":" + texto(e.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
    }

    static String incidencias(List<Incidencia> incidencias) {
        return incidencias.stream()
                .map(i -> objeto(Map.of("campo", i.campo(), "nivel", i.nivel().name(), "mensaje", i.mensaje())))
                .collect(Collectors.joining(",", "[", "]"));
    }

    static String texto(String s) {
        StringBuilder r = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> r.append("\\\"");
                case '\\' -> r.append("\\\\");
                case '\n' -> r.append("\\n");
                case '\r' -> r.append("\\r");
                case '\t' -> r.append("\\t");
                default -> {
                    if (c < 0x20) r.append(String.format("\\u%04x", (int) c));
                    else r.append(c);
                }
            }
        }
        return r.append('"').toString();
    }
}
