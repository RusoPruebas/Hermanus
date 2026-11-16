package es.hermanus.cuotas.dominio;

import java.util.regex.Pattern;

/** Cada periodicidad admite un formato de periodo distinto. */
public enum Periodicidad {
    ANUAL("^\\d{4}$", "2026"),
    SEMESTRAL("^\\d{4}-S[12]$", "2026-S1"),
    TRIMESTRAL("^\\d{4}-T[1-4]$", "2026-T3"),
    MENSUAL("^\\d{4}-(0[1-9]|1[0-2])$", "2026-03");

    private final Pattern formato;
    private final String ejemplo;

    Periodicidad(String formato, String ejemplo) {
        this.formato = Pattern.compile(formato);
        this.ejemplo = ejemplo;
    }

    public boolean admite(String periodo) {
        return periodo != null && formato.matcher(periodo).matches();
    }

    public String ejemplo() {
        return ejemplo;
    }
}
