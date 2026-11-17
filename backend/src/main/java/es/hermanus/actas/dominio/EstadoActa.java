package es.hermanus.actas.dominio;

/**
 * <pre>
 *   BORRADOR ──cerrar──▶ PENDIENTE_FIRMA ──(firma, parte 3)──▶ FIRMADA
 *      ▲                      │
 *      └────── reabrir ───────┘
 *   HISTORICA: importada de Word (parte 2).
 * </pre>
 */
public enum EstadoActa {
    BORRADOR,
    PENDIENTE_FIRMA,
    FIRMADA,
    HISTORICA;

    /** Firmadas e históricas son las que puede consultar cualquier miembro de la junta. */
    public boolean esDefinitiva() {
        return this == FIRMADA || this == HISTORICA;
    }
}
