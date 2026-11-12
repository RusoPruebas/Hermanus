package es.hermanus.censo.dominio;

import java.util.Locale;
import java.util.regex.Pattern;

import es.hermanus.comun.error.ReglaNegocioException;

/** Validación y normalización de DNI y NIE españoles (letra de control incluida). */
public final class Dni {

    private static final String LETRAS = "TRWAGMYFPDXBNJZSQVHLCKE";
    private static final Pattern FORMATO = Pattern.compile("^[XYZ]?\\d{7,8}[A-Z]$");

    private Dni() {
    }

    /** Devuelve el DNI/NIE en mayúsculas y sin espacios, puntos ni guiones; null si viene vacío. */
    public static String normalizar(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String limpio = valor.replaceAll("[\\s.\\-]", "").toUpperCase(Locale.ROOT);
        if (!FORMATO.matcher(limpio).matches() || !letraCorrecta(limpio)) {
            throw new ReglaNegocioException("El DNI o NIE no es válido. Revise los números y la letra.");
        }
        return limpio;
    }

    /** "12345678Z" → "••••••78Z": suficiente para reconocerlo, insuficiente para usarlo. */
    public static String enmascarar(String dni) {
        if (dni == null) {
            return null;
        }
        int visibles = Math.min(3, dni.length());
        return "•".repeat(dni.length() - visibles) + dni.substring(dni.length() - visibles);
    }

    private static boolean letraCorrecta(String dni) {
        String numero = dni.substring(0, dni.length() - 1)
                .replace('X', '0').replace('Y', '1').replace('Z', '2');
        char esperada = LETRAS.charAt((int) (Long.parseLong(numero) % 23));
        return dni.charAt(dni.length() - 1) == esperada;
    }
}
